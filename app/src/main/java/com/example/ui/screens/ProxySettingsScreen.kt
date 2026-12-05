package com.example.ui.screens

import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.proxy.ProxyConfigModel
import com.example.proxy.ProxyProtocol
import com.example.proxy.ProxyTestResult
import com.example.ui.components.SapphireCard
import com.example.ui.components.SapphireTextField
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.ShimmerSmallButton
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DangerBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.IceBlueText
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SapphireInputBg
import com.example.ui.theme.WarmGold
import kotlin.math.roundToInt

@Composable
fun ProxySettingsScreen(
    proxyConfig: ProxyConfigModel,
    bridgeActive: Boolean,
    verifiedIp: String?,
    proxyTesting: Boolean,
    proxyTestResult: ProxyTestResult?,
    alarmVolume: Float,
    watchBufferSeconds: Int,
    hardwareDeviceId: String,
    userEmail: String,
    onParseQuickPaste: (String, ProxyProtocol) -> ProxyConfigModel?,
    onSaveProxy: (ProxyConfigModel) -> Unit,
    onTestProxy: (ProxyConfigModel) -> Unit,
    onApplyNordPreset: (String, String, String) -> Unit,
    onLaunchExternalVpnSplitTunnel: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onTestSound: () -> Unit,
    onMuteSound: () -> Unit,
    onBufferSecondsChange: (Int) -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current

    var enabled by remember(proxyConfig) { mutableStateOf(proxyConfig.enabled) }
    var protocol by remember(proxyConfig) { mutableStateOf(proxyConfig.protocol) }
    var host by remember(proxyConfig) { mutableStateOf(proxyConfig.host) }
    var portText by remember(proxyConfig) { mutableStateOf(if (proxyConfig.port > 0) proxyConfig.port.toString() else "") }
    var username by remember(proxyConfig) { mutableStateOf(proxyConfig.username) }
    var password by remember(proxyConfig) { mutableStateOf(proxyConfig.password) }
    var quickPaste by remember { mutableStateOf("") }

    var nordHost by remember {
        mutableStateOf(
            if (proxyConfig.host.endsWith("socks.nordhold.net", ignoreCase = true)) proxyConfig.host
            else "nl.socks.nordhold.net"
        )
    }
    var nordUser by remember { mutableStateOf(proxyConfig.username) }
    var nordPass by remember { mutableStateOf(proxyConfig.password) }

    LaunchedEffect(proxyConfig) {
        enabled = proxyConfig.enabled
        protocol = proxyConfig.protocol
        host = proxyConfig.host
        portText = if (proxyConfig.port > 0) proxyConfig.port.toString() else ""
        username = proxyConfig.username
        password = proxyConfig.password
        if (proxyConfig.host.endsWith("socks.nordhold.net", ignoreCase = true)) {
            nordHost = proxyConfig.host
            nordUser = proxyConfig.username
            nordPass = proxyConfig.password
        }
    }

    val currentDraft = ProxyConfigModel(
        enabled = enabled,
        protocol = protocol,
        host = host.trim(),
        port = portText.trim().toIntOrNull() ?: 0,
        username = username.trim(),
        password = password
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    val pm = context.getSystemService(PowerManager::class.java)
    var batteryUnrestricted by remember {
        mutableStateOf(pm?.isIgnoringBatteryOptimizations(context.packageName) == true)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayGranted = Settings.canDrawOverlays(context)
                batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Enterprise LocalProxyBridge Card
        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.VpnKey, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "LocalProxyBridge",
                            color = CrispWhite,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (bridgeActive) "Tunnel Active (127.0.0.1)" else if (enabled) "Fail-Safe Blocked" else "Direct Connection",
                            color = if (bridgeActive) ElectricBlue else if (enabled) WarmGold else IceBlueText,
                            fontSize = 12.sp,
                            fontFamily = MonoFontFamily
                        )
                    }
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = CrispWhite,
                        checkedTrackColor = RoyalBluePrimary,
                        uncheckedThumbColor = IceBlueText,
                        uncheckedTrackColor = SapphireInputBg
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProxyProtocol.entries.forEach { proto ->
                    ShimmerSmallButton(
                        text = proto.label,
                        onClick = { protocol = proto },
                        selected = protocol == proto,
                        modifier = Modifier.weight(1f),
                        testTag = "proxy_proto_${proto.name.lowercase()}"
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SapphireTextField(
                    value = quickPaste,
                    onValueChange = { quickPaste = it },
                    label = "Quick Paste",
                    placeholder = "ip:port:user:pass or socks5://...",
                    modifier = Modifier.weight(1f),
                    testTag = "proxy_quick_paste_input"
                )
                ShimmerSmallButton(
                    text = "Parse",
                    onClick = {
                        onParseQuickPaste(quickPaste, protocol)?.let { parsed ->
                            enabled = true
                            protocol = parsed.protocol
                            host = parsed.host
                            portText = parsed.port.toString()
                            username = parsed.username
                            password = parsed.password
                        }
                    },
                    testTag = "proxy_parse_button"
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SapphireTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = "Host / IP",
                    placeholder = "1.2.3.4",
                    modifier = Modifier.weight(2f),
                    testTag = "proxy_host_input"
                )
                SapphireTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                    label = "Port",
                    placeholder = "1080",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    testTag = "proxy_port_input"
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SapphireTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = "Username (Opt)",
                    modifier = Modifier.weight(1f),
                    testTag = "proxy_user_input"
                )
                SapphireTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = "Password (Opt)",
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.weight(1f),
                    testTag = "proxy_pass_input"
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShimmerGradientButton(
                    onClick = { onTestProxy(currentDraft) },
                    isLoading = proxyTesting,
                    enabled = !proxyTesting,
                    testTag = "test_proxy_button",
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = CrispWhite, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test Proxy", color = CrispWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                ShimmerGradientButton(
                    onClick = { onSaveProxy(currentDraft) },
                    testTag = "save_proxy_button",
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save Proxy", color = CrispWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            if (proxyTestResult != null || verifiedIp != null) {
                Spacer(modifier = Modifier.height(10.dp))
                val isOk = proxyTestResult?.success ?: true
                Surface(
                    color = if (isOk) SapphireInputBg else DangerBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (isOk) ElectricBlue else DangerRed),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = proxyTestResult?.message ?: "Verified IP: $verifiedIp",
                        color = if (isOk) WarmGold else CrispWhite,
                        fontFamily = MonoFontFamily,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        // NordVPN App-Only SOCKS5 (*.socks.nordhold.net:1080) Card
        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Public, contentDescription = null, tint = WarmGold, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "NordVPN App-Only SOCKS5",
                        color = CrispWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Routes only SF AutoPro WebView via *.socks.nordhold.net:1080",
                        color = IceBlueText,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val presets = listOf(
                "NL" to "nl.socks.nordhold.net",
                "US" to "us.socks.nordhold.net",
                "DE" to "de.socks.nordhold.net",
                "SE" to "se.socks.nordhold.net"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (code, server) ->
                    ShimmerSmallButton(
                        text = code,
                        onClick = { nordHost = server },
                        selected = nordHost.equals(server, ignoreCase = true),
                        modifier = Modifier.weight(1f),
                        testTag = "nord_preset_${code.lowercase()}"
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            SapphireTextField(
                value = nordHost,
                onValueChange = { nordHost = it },
                label = "NordVPN SOCKS5 Endpoint",
                placeholder = "nl.socks.nordhold.net",
                testTag = "nord_host_input"
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SapphireTextField(
                    value = nordUser,
                    onValueChange = { nordUser = it },
                    label = "Service Username",
                    modifier = Modifier.weight(1f),
                    testTag = "nord_user_input"
                )
                SapphireTextField(
                    value = nordPass,
                    onValueChange = { nordPass = it },
                    label = "Service Password",
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.weight(1f),
                    testTag = "nord_pass_input"
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            ShimmerGradientButton(
                onClick = {
                    enabled = true
                    protocol = ProxyProtocol.SOCKS5
                    host = nordHost.trim()
                    portText = "1080"
                    username = nordUser.trim()
                    password = nordPass
                    onApplyNordPreset(nordHost, nordUser, nordPass)
                },
                testTag = "connect_nordvpn_button",
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.VpnLock, contentDescription = null, tint = CrispWhite, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Connect NordVPN", color = CrispWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }

        // External VPN Split-Tunnel Launcher Card
        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "External VPN Split-Tunnel Launcher",
                color = CrispWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Route only SF AutoPro through NordVPN, WireGuard, or Android VPN Split-Tunneling without affecting other apps.",
                color = IceBlueText,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            ShimmerGradientButton(
                onClick = onLaunchExternalVpnSplitTunnel,
                testTag = "launch_vpn_split_tunnel_button",
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = CrispWhite, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Launch VPN / Split-Tunnel", color = CrispWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }

        // Captcha Alert Volume Slider Card
        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = WarmGold, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Captcha Alert Volume (${(alarmVolume * 100).roundToInt()}%)",
                    color = CrispWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Slider(
                value = alarmVolume,
                onValueChange = onVolumeChange,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = WarmGold,
                    activeTrackColor = ElectricBlue,
                    inactiveTrackColor = SapphireInputBg
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShimmerSmallButton(
                    text = "Test Sound",
                    onClick = onTestSound,
                    modifier = Modifier.weight(1f),
                    testTag = "test_sound_button"
                )
                ShimmerSmallButton(
                    text = "Mute",
                    onClick = onMuteSound,
                    modifier = Modifier.weight(1f),
                    testTag = "mute_sound_button"
                )
            }
        }

        // Watch Buffer & 24/7 Screen-Off Permissions Card
        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Engine & 24/7 Screen-Off Survival",
                color = CrispWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Watch Timer Buffer: +${watchBufferSeconds}s per video",
                color = IceBlueText,
                fontSize = 12.sp,
                fontFamily = MonoFontFamily
            )
            Slider(
                value = watchBufferSeconds.toFloat(),
                onValueChange = { onBufferSecondsChange(it.roundToInt()) },
                valueRange = 1f..15f,
                steps = 13,
                colors = SliderDefaults.colors(
                    thumbColor = WarmGold,
                    activeTrackColor = ElectricBlue,
                    inactiveTrackColor = SapphireInputBg
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = if (overlayGranted) ElectricBlue else WarmGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("1px Overlay Host", color = CrispWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (overlayGranted) "Granted (Screen-Off Safe)" else "Required for Screen-Off WebView",
                            color = if (overlayGranted) ElectricBlue else WarmGold,
                            fontSize = 11.sp
                        )
                    }
                }
                ShimmerSmallButton(
                    text = if (overlayGranted) "Settings" else "Grant",
                    onClick = onOpenOverlaySettings,
                    testTag = "grant_overlay_button"
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = if (batteryUnrestricted) ElectricBlue else WarmGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("Battery Optimization", color = CrispWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (batteryUnrestricted) "Unrestricted" else "Set Unrestricted for 24/7 Run",
                            color = if (batteryUnrestricted) ElectricBlue else IceBlueText,
                            fontSize = 11.sp
                        )
                    }
                }
                ShimmerSmallButton(
                    text = "Configure",
                    onClick = onOpenBatterySettings,
                    testTag = "battery_settings_button"
                )
            }
        }

        // Account & Hardware Lock Info Card
        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = WarmGold, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Account & Device Lock", color = CrispWhite, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text("Email: $userEmail", color = IceBlueText, fontSize = 12.sp)
            Text(
                text = "Hardware ID: ${hardwareDeviceId.take(18)}...",
                color = IceBlueText,
                fontSize = 11.sp,
                fontFamily = MonoFontFamily
            )
            Spacer(modifier = Modifier.height(12.dp))
            ShimmerGradientButton(
                onClick = onSignOut,
                testTag = "settings_logout_button",
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = CrispWhite, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out", color = CrispWhite, fontWeight = FontWeight.Bold)
            }
        }
    }
}
