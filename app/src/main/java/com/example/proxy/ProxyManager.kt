package com.example.proxy

import android.content.Context
import android.os.SystemClock
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.example.data.sfDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class ProxyTestResult(
    val success: Boolean,
    val verifiedIp: String? = null,
    val latencyMs: Long = 0L,
    val message: String = ""
)

class ProxyManager(private val context: Context) {

    private val bridge = LocalProxyBridge()

    private val _config = MutableStateFlow(ProxyConfigModel())
    val config: StateFlow<ProxyConfigModel> = _config.asStateFlow()

    private val _bridgeActive = MutableStateFlow(false)
    val bridgeActive: StateFlow<Boolean> = _bridgeActive.asStateFlow()

    private val _verifiedIp = MutableStateFlow<String?>(null)
    val verifiedIp: StateFlow<String?> = _verifiedIp.asStateFlow()

    companion object {
        private val KEY_ENABLED = booleanPreferencesKey("proxy_enabled")
        private val KEY_PROTOCOL = stringPreferencesKey("proxy_protocol")
        private val KEY_HOST = stringPreferencesKey("proxy_host")
        private val KEY_PORT = intPreferencesKey("proxy_port")
        private val KEY_USER = stringPreferencesKey("proxy_user")
        private val KEY_PASS = stringPreferencesKey("proxy_pass")
    }

    suspend fun loadSavedConfig(): ProxyConfigModel {
        val prefs = context.sfDataStore.data.first()
        val proto = ProxyProtocol.entries.firstOrNull {
            it.name == prefs[KEY_PROTOCOL]
        } ?: ProxyProtocol.HTTP
        val loaded = ProxyConfigModel(
            enabled = prefs[KEY_ENABLED] ?: false,
            protocol = proto,
            host = prefs[KEY_HOST].orEmpty(),
            port = prefs[KEY_PORT] ?: 0,
            username = prefs[KEY_USER].orEmpty(),
            password = prefs[KEY_PASS].orEmpty()
        )
        _config.value = loaded
        return loaded
    }

    suspend fun saveAndApply(newConfig: ProxyConfigModel): Result<String> {
        _config.value = newConfig
        context.sfDataStore.edit { prefs ->
            prefs[KEY_ENABLED] = newConfig.enabled
            prefs[KEY_PROTOCOL] = newConfig.protocol.name
            prefs[KEY_HOST] = newConfig.host.trim()
            prefs[KEY_PORT] = newConfig.port
            prefs[KEY_USER] = newConfig.username.trim()
            prefs[KEY_PASS] = newConfig.password
        }

        return applyBridgeAndWebViewProxy(newConfig)
    }

    suspend fun ensureAppliedForEngine(): Result<String> {
        val cfg = loadSavedConfig()
        return applyBridgeAndWebViewProxy(cfg)
    }

    private suspend fun applyBridgeAndWebViewProxy(cfg: ProxyConfigModel): Result<String> {
        if (!cfg.enabled) {
            bridge.stop()
            _bridgeActive.value = false
            _verifiedIp.value = null
            clearWebViewProxyOverride()
            return Result.success("Direct connection (Proxy disabled)")
        }

        if (!cfg.isValid) {
            // No IP leak fail-safe: keep proxy fail-closed if enabled with invalid host/port
            _bridgeActive.value = false
            return Result.failure(IllegalArgumentException("Invalid proxy host or port. Direct traffic blocked."))
        }

        return try {
            val port = withContext(Dispatchers.IO) {
                bridge.start(cfg)
            }
            _bridgeActive.value = true
            setWebViewProxyOverride(port)
            Result.success("LocalProxyBridge active on 127.0.0.1:$port (${cfg.protocol.label})")
        } catch (t: Throwable) {
            _bridgeActive.value = false
            Result.failure(t)
        }
    }

    private suspend fun setWebViewProxyOverride(localPort: Int) = withContext(Dispatchers.Main) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            val proxyConfig = ProxyConfig.Builder()
                .addProxyRule("127.0.0.1:$localPort")
                .build()
            suspendCancellableCoroutine<Unit> { cont ->
                val directExecutor = Executor { runnable -> runnable.run() }
                ProxyController.getInstance().setProxyOverride(proxyConfig, directExecutor) {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    private suspend fun clearWebViewProxyOverride() = withContext(Dispatchers.Main) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            suspendCancellableCoroutine<Unit> { cont ->
                val directExecutor = Executor { runnable -> runnable.run() }
                ProxyController.getInstance().clearProxyOverride(directExecutor) {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    suspend fun testProxyAndVerifyIp(candidate: ProxyConfigModel): ProxyTestResult =
        withContext(Dispatchers.IO) {
            if (!candidate.isValid) {
                return@withContext ProxyTestResult(
                    success = false,
                    message = "Enter a valid proxy IP/host and port (1-65535)."
                )
            }
            val tempBridge = LocalProxyBridge()
            try {
                val testConfig = candidate.copy(enabled = true)
                val port = tempBridge.start(testConfig)
                val client = OkHttpClient.Builder()
                    .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", port)))
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(20, TimeUnit.SECONDS)
                    .build()

                val start = SystemClock.elapsedRealtime()
                val req = Request.Builder()
                    .url("https://api.ipify.org?format=json")
                    .get()
                    .build()

                client.newCall(req).execute().use { resp ->
                    val latency = SystemClock.elapsedRealtime() - start
                    if (!resp.isSuccessful) {
                        return@withContext ProxyTestResult(
                            success = false,
                            latencyMs = latency,
                            message = "Proxy check failed: HTTP ${resp.code}"
                        )
                    }
                    val body = resp.body?.string().orEmpty()
                    val ip = runCatching { JSONObject(body).getString("ip") }.getOrNull()
                    if (ip.isNullOrBlank()) {
                        return@withContext ProxyTestResult(
                            success = false,
                            latencyMs = latency,
                            message = "Unexpected response from IP check endpoint."
                        )
                    }
                    _verifiedIp.value = ip
                    ProxyTestResult(
                        success = true,
                        verifiedIp = ip,
                        latencyMs = latency,
                        message = "Verified IP: $ip (${latency}ms)"
                    )
                }
            } catch (t: Throwable) {
                ProxyTestResult(
                    success = false,
                    message = t.message ?: "Proxy connection failed."
                )
            } finally {
                tempBridge.stop()
            }
        }

    fun parseQuickPaste(raw: String, fallbackProtocol: ProxyProtocol): ProxyConfigModel? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        // Format 1: scheme://user:pass@host:port or scheme://host:port
        if (text.contains("://")) {
            val schemePart = text.substringBefore("://").lowercase()
            val protocol = when (schemePart) {
                "socks5", "socks" -> ProxyProtocol.SOCKS5
                "https" -> ProxyProtocol.HTTPS
                "http" -> ProxyProtocol.HTTP
                else -> fallbackProtocol
            }
            val rest = text.substringAfter("://").substringBefore("/")
            return if (rest.contains("@")) {
                val creds = rest.substringBefore("@")
                val hostPort = rest.substringAfter("@")
                val user = creds.substringBefore(":")
                val pass = creds.substringAfter(":", "")
                val host = hostPort.substringBefore(":")
                val port = hostPort.substringAfter(":", "").toIntOrNull() ?: return null
                ProxyConfigModel(true, protocol, host, port, user, pass)
            } else {
                val host = rest.substringBefore(":")
                val port = rest.substringAfter(":", "").toIntOrNull() ?: return null
                ProxyConfigModel(true, protocol, host, port, "", "")
            }
        }

        // Format 2: host:port:user:pass or host:port
        val parts = text.split(":")
        return when (parts.size) {
            2 -> {
                val port = parts[1].trim().toIntOrNull() ?: return null
                ProxyConfigModel(true, fallbackProtocol, parts[0].trim(), port, "", "")
            }
            4 -> {
                val port = parts[1].trim().toIntOrNull() ?: return null
                ProxyConfigModel(
                    enabled = true,
                    protocol = fallbackProtocol,
                    host = parts[0].trim(),
                    port = port,
                    username = parts[2].trim(),
                    password = parts[3].trim()
                )
            }
            else -> null
        }
    }

    fun shutdown() {
        bridge.stop()
        _bridgeActive.value = false
    }
}
