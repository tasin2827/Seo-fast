package com.example.proxy

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

enum class ProxyProtocol(val label: String) {
    HTTP("HTTP"),
    HTTPS("HTTPS"),
    SOCKS5("SOCKS5")
}

data class ProxyConfigModel(
    val enabled: Boolean = false,
    val protocol: ProxyProtocol = ProxyProtocol.HTTP,
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = ""
) {
    val isValid: Boolean
        get() = host.isNotBlank() && port in 1..65535
}

/**
 * Raw-byte local HTTP proxy bridge bound strictly to IPv4 127.0.0.1:<freePort>.
 * Supports upstream HTTP, HTTPS, and SOCKS5 (No-Auth 0x00 and RFC 1929 User/Pass 0x02)
 * without wrapping client streams in BufferedReader (zero leftover byte corruption).
 */
class LocalProxyBridge {

    companion object {
        private const val TAG = "LocalProxyBridge"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val SO_TIMEOUT_MS = 120_000
        private const val MAX_HEADER_BYTES = 65_536
    }

    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private val running = AtomicBoolean(false)

    @Volatile
    private var currentConfig: ProxyConfigModel = ProxyConfigModel()

    @Volatile
    var boundPort: Int = 0
        private set

    fun start(config: ProxyConfigModel): Int {
        stop()
        if (!config.isValid) {
            throw IllegalArgumentException("Invalid upstream proxy host or port.")
        }
        currentConfig = config
        val ipv4Loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        val server = ServerSocket(0, 64, ipv4Loopback)
        serverSocket = server
        boundPort = server.localPort
        running.set(true)

        val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = bridgeScope
        acceptJob = bridgeScope.launch {
            while (isActive && running.get()) {
                try {
                    val client = server.accept()
                    launch { handleClient(client) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (running.get()) {
                        Log.w(TAG, "Accept error: ${e.message}")
                    }
                }
            }
        }
        return boundPort
    }

    fun updateConfig(config: ProxyConfigModel) {
        currentConfig = config
    }

    fun stop() {
        running.set(false)
        boundPort = 0
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
    }

    private fun handleClient(client: Socket) {
        var upstream: Socket? = null
        try {
            client.tcpNoDelay = true
            client.soTimeout = SO_TIMEOUT_MS

            val clientIn = client.getInputStream()
            val clientOut = client.getOutputStream()

            val headerResult = readRawHttpHeaderBlock(clientIn) ?: return
            val headerBytes = headerResult.headerBytes
            val leftoverBytes = headerResult.leftoverBytes

            val headerText = String(headerBytes, Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            if (lines.isEmpty()) return

            val requestLine = lines[0]
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val target = parts[1]

            val cfg = currentConfig
            if (!cfg.enabled || !cfg.isValid) {
                // Fail-closed: never leak direct traffic when proxy is expected
                sendBadGateway(clientOut, "Proxy disabled or unconfigured")
                return
            }

            if (method == "CONNECT") {
                val (destHost, destPort) = parseHostPort(target, 443)
                if (destHost.isBlank()) {
                    sendBadGateway(clientOut, "Invalid CONNECT target")
                    return
                }
                upstream = connectViaUpstream(cfg, destHost, destPort, isConnectMethod = true, originalHeaders = headerBytes)
                clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                clientOut.flush()
                if (leftoverBytes.isNotEmpty()) {
                    upstream.getOutputStream().write(leftoverBytes)
                    upstream.getOutputStream().flush()
                }
                spliceBidirectional(client, upstream)
            } else {
                val hostHeader = lines.drop(1)
                    .firstOrNull { it.startsWith("Host:", ignoreCase = true) }
                    ?.substringAfter(":")?.trim()
                val (destHost, destPort, rewrittenHeaderBytes) = extractHttpTargetAndRewrite(
                    requestLine = requestLine,
                    lines = lines,
                    hostHeader = hostHeader,
                    protocol = cfg.protocol,
                    cfg = cfg
                )
                if (destHost.isBlank()) {
                    sendBadGateway(clientOut, "Missing target host")
                    return
                }
                upstream = connectViaUpstream(cfg, destHost, destPort, isConnectMethod = false, originalHeaders = null)
                val upOut = upstream.getOutputStream()
                upOut.write(rewrittenHeaderBytes)
                if (leftoverBytes.isNotEmpty()) {
                    upOut.write(leftoverBytes)
                }
                upOut.flush()
                spliceBidirectional(client, upstream)
            }
        } catch (e: Throwable) {
            Log.d(TAG, "Tunnel closed: ${e.message}")
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
        }
    }

    private data class RawHeaderBlock(
        val headerBytes: ByteArray,
        val leftoverBytes: ByteArray
    )

    private fun readRawHttpHeaderBlock(input: InputStream): RawHeaderBlock? {
        val baos = ByteArrayOutputStream(1024)
        val buf = ByteArray(2048)
        while (baos.size() < MAX_HEADER_BYTES) {
            val read = input.read(buf)
            if (read == -1) return null
            baos.write(buf, 0, read)
            val all = baos.toByteArray()
            val endIdx = findHeaderTerminator(all)
            if (endIdx >= 0) {
                val headerSlice = all.copyOfRange(0, endIdx)
                val leftover = if (endIdx < all.size) all.copyOfRange(endIdx, all.size) else ByteArray(0)
                return RawHeaderBlock(headerSlice, leftover)
            }
        }
        return null
    }

    private fun findHeaderTerminator(bytes: ByteArray): Int {
        for (i in 0..bytes.size - 4) {
            if (bytes[i] == '\r'.code.toByte() &&
                bytes[i + 1] == '\n'.code.toByte() &&
                bytes[i + 2] == '\r'.code.toByte() &&
                bytes[i + 3] == '\n'.code.toByte()
            ) {
                return i + 4
            }
        }
        return -1
    }

    private fun connectViaUpstream(
        cfg: ProxyConfigModel,
        destHost: String,
        destPort: Int,
        isConnectMethod: Boolean,
        originalHeaders: ByteArray?
    ): Socket {
        val socket = openUpstreamSocket(cfg)
        try {
            when (cfg.protocol) {
                ProxyProtocol.SOCKS5 -> {
                    performSocks5Handshake(socket, cfg, destHost, destPort)
                }
                ProxyProtocol.HTTP, ProxyProtocol.HTTPS -> {
                    if (isConnectMethod) {
                        val upOut = socket.getOutputStream()
                        val upIn = socket.getInputStream()
                        val sb = StringBuilder()
                        sb.append("CONNECT ").append(destHost).append(":").append(destPort).append(" HTTP/1.1\r\n")
                        sb.append("Host: ").append(destHost).append(":").append(destPort).append("\r\n")
                        buildBasicAuthHeader(cfg)?.let { auth ->
                            sb.append("Proxy-Authorization: ").append(auth).append("\r\n")
                        }
                        sb.append("Proxy-Connection: keep-alive\r\n\r\n")
                        upOut.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                        upOut.flush()

                        val resp = readRawHttpHeaderBlock(upIn)
                            ?: throw EOFException("Upstream HTTP proxy closed during CONNECT")
                        val statusLine = String(resp.headerBytes, Charsets.ISO_8859_1)
                            .substringBefore("\r\n")
                        if (!statusLine.contains(" 200")) {
                            throw IllegalStateException("Upstream proxy rejected CONNECT: $statusLine")
                        }
                    }
                }
            }
            return socket
        } catch (t: Throwable) {
            runCatching { socket.close() }
            throw t
        }
    }

    private fun openUpstreamSocket(cfg: ProxyConfigModel): Socket {
        val rawSocket = Socket()
        rawSocket.tcpNoDelay = true
        rawSocket.connect(InetSocketAddress(cfg.host, cfg.port), CONNECT_TIMEOUT_MS)
        rawSocket.soTimeout = SO_TIMEOUT_MS
        return if (cfg.protocol == ProxyProtocol.HTTPS) {
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val sslSocket = sslFactory.createSocket(rawSocket, cfg.host, cfg.port, true) as SSLSocket
            sslSocket.soTimeout = SO_TIMEOUT_MS
            sslSocket.startHandshake()
            sslSocket
        } else {
            rawSocket
        }
    }

    private fun performSocks5Handshake(
        socket: Socket,
        cfg: ProxyConfigModel,
        destHost: String,
        destPort: Int
    ) {
        val out = socket.getOutputStream()
        val inp = socket.getInputStream()

        val hasAuth = cfg.username.isNotEmpty()
        if (hasAuth) {
            out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            out.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        out.flush()

        val greetingResp = readExactBytes(inp, 2)
        if (greetingResp[0] != 0x05.toByte()) {
            throw IllegalStateException("Invalid SOCKS5 version byte")
        }
        when (greetingResp[1].toInt() and 0xFF) {
            0x00 -> Unit // No-Auth
            0x02 -> {
                val uBytes = cfg.username.toByteArray(Charsets.UTF_8)
                val pBytes = cfg.password.toByteArray(Charsets.UTF_8)
                if (uBytes.size > 255 || pBytes.size > 255) {
                    throw IllegalArgumentException("SOCKS5 credentials exceed 255 bytes")
                }
                val authReq = ByteArray(3 + uBytes.size + pBytes.size)
                authReq[0] = 0x01
                authReq[1] = uBytes.size.toByte()
                System.arraycopy(uBytes, 0, authReq, 2, uBytes.size)
                authReq[2 + uBytes.size] = pBytes.size.toByte()
                System.arraycopy(pBytes, 0, authReq, 3 + uBytes.size, pBytes.size)
                out.write(authReq)
                out.flush()

                val authResp = readExactBytes(inp, 2)
                if (authResp[1] != 0x00.toByte()) {
                    throw IllegalStateException("SOCKS5 username/password authentication failed")
                }
            }
            else -> throw IllegalStateException("SOCKS5 server rejected authentication methods")
        }

        // Send CONNECT using remote domain resolution ATYP = 0x03
        val domainBytes = destHost.toByteArray(Charsets.UTF_8)
        if (domainBytes.size > 255) {
            throw IllegalArgumentException("Domain name too long for SOCKS5")
        }
        val connectReq = ByteArray(7 + domainBytes.size)
        connectReq[0] = 0x05 // VER
        connectReq[1] = 0x01 // CMD CONNECT
        connectReq[2] = 0x00 // RSV
        connectReq[3] = 0x03 // ATYP DOMAINNAME
        connectReq[4] = domainBytes.size.toByte()
        System.arraycopy(domainBytes, 0, connectReq, 5, domainBytes.size)
        connectReq[5 + domainBytes.size] = ((destPort shr 8) and 0xFF).toByte()
        connectReq[6 + domainBytes.size] = (destPort and 0xFF).toByte()
        out.write(connectReq)
        out.flush()

        val head = readExactBytes(inp, 4)
        if (head[1] != 0x00.toByte()) {
            throw IllegalStateException("SOCKS5 CONNECT failed with reply code ${head[1].toInt() and 0xFF}")
        }
        // Drain variable-length BND.ADDR + 2B BND.PORT cleanly
        when (head[3].toInt() and 0xFF) {
            0x01 -> readExactBytes(inp, 4 + 2)
            0x03 -> {
                val len = readExactBytes(inp, 1)[0].toInt() and 0xFF
                readExactBytes(inp, len + 2)
            }
            0x04 -> readExactBytes(inp, 16 + 2)
            else -> throw IllegalStateException("Unknown SOCKS5 ATYP: ${head[3].toInt() and 0xFF}")
        }
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buf, offset, count - offset)
            if (read == -1) throw EOFException("Unexpected EOF while reading $count bytes")
            offset += read
        }
        return buf
    }

    private data class HttpRewriteResult(
        val host: String,
        val port: Int,
        val rewrittenBytes: ByteArray
    )

    private fun extractHttpTargetAndRewrite(
        requestLine: String,
        lines: List<String>,
        hostHeader: String?,
        protocol: ProxyProtocol,
        cfg: ProxyConfigModel
    ): HttpRewriteResult {
        val parts = requestLine.split(" ")
        val method = parts[0]
        val rawUrl = parts[1]
        val version = parts.getOrNull(2) ?: "HTTP/1.1"

        var targetHost = ""
        var targetPort = 80
        var relativePath = rawUrl

        if (rawUrl.startsWith("http://", ignoreCase = true)) {
            val withoutScheme = rawUrl.substring(7)
            val slashIdx = withoutScheme.indexOf('/')
            val authority = if (slashIdx >= 0) withoutScheme.substring(0, slashIdx) else withoutScheme
            relativePath = if (slashIdx >= 0) withoutScheme.substring(slashIdx) else "/"
            val parsed = parseHostPort(authority, 80)
            targetHost = parsed.first
            targetPort = parsed.second
        } else if (!hostHeader.isNullOrBlank()) {
            val parsed = parseHostPort(hostHeader, 80)
            targetHost = parsed.first
            targetPort = parsed.second
        }

        val sb = StringBuilder()
        if (protocol == ProxyProtocol.SOCKS5) {
            sb.append(method).append(" ").append(relativePath).append(" ").append(version).append("\r\n")
        } else {
            sb.append(requestLine).append("\r\n")
        }

        val authHeader = if (protocol != ProxyProtocol.SOCKS5) buildBasicAuthHeader(cfg) else null
        var addedProxyAuth = false

        for (line in lines.drop(1)) {
            if (line.isEmpty()) continue
            if (line.startsWith("Proxy-Connection:", ignoreCase = true)) {
                if (protocol == ProxyProtocol.SOCKS5) continue
            }
            if (line.startsWith("Proxy-Authorization:", ignoreCase = true)) {
                if (authHeader != null) {
                    sb.append("Proxy-Authorization: ").append(authHeader).append("\r\n")
                    addedProxyAuth = true
                }
                continue
            }
            sb.append(line).append("\r\n")
        }
        if (authHeader != null && !addedProxyAuth) {
            sb.append("Proxy-Authorization: ").append(authHeader).append("\r\n")
        }
        sb.append("\r\n")
        return HttpRewriteResult(targetHost, targetPort, sb.toString().toByteArray(Charsets.ISO_8859_1))
    }

    private fun buildBasicAuthHeader(cfg: ProxyConfigModel): String? {
        if (cfg.username.isEmpty()) return null
        val creds = "${cfg.username}:${cfg.password}".toByteArray(Charsets.UTF_8)
        return "Basic ${Base64.encodeToString(creds, Base64.NO_WRAP)}"
    }

    private fun parseHostPort(authority: String, defaultPort: Int): Pair<String, Int> {
        val clean = authority.trim()
        if (clean.startsWith("[")) {
            val endBracket = clean.indexOf(']')
            if (endBracket > 0) {
                val host = clean.substring(1, endBracket)
                val port = clean.substring(endBracket + 1).removePrefix(":").toIntOrNull() ?: defaultPort
                return host to port
            }
        }
        val colonIdx = clean.lastIndexOf(':')
        return if (colonIdx > 0) {
            val host = clean.substring(0, colonIdx)
            val port = clean.substring(colonIdx + 1).toIntOrNull() ?: defaultPort
            host to port
        } else {
            clean to defaultPort
        }
    }

    private fun spliceBidirectional(a: Socket, b: Socket) {
        val bridgeScope = scope ?: return
        val job1 = bridgeScope.launch { copyRawStream(a, b) }
        val job2 = bridgeScope.launch { copyRawStream(b, a) }
        while ((!job1.isCompleted || !job2.isCompleted) && running.get()) {
            Thread.sleep(50)
        }
        job1.cancel()
        job2.cancel()
    }

    private fun copyRawStream(src: Socket, dst: Socket) {
        val buffer = ByteArray(16_384)
        try {
            val inp = src.getInputStream()
            val out = dst.getOutputStream()
            while (running.get()) {
                val read = inp.read(buffer)
                if (read == -1) break
                out.write(buffer, 0, read)
                out.flush()
            }
            if (dst !is SSLSocket) {
                runCatching { dst.shutdownOutput() }
            }
        } catch (_: Throwable) {
        }
    }

    private fun sendBadGateway(out: OutputStream, message: String) {
        runCatching {
            val body = message.toByteArray(Charsets.UTF_8)
            val header = "HTTP/1.1 502 Bad Gateway\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                .toByteArray(Charsets.ISO_8859_1)
            out.write(header)
            out.write(body)
            out.flush()
        }
    }
}
