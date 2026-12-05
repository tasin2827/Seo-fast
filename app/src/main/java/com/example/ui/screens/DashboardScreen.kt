package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.EngineUiState
import com.example.data.DailyStatsSnapshot
import com.example.data.UserSubscriptionState
import com.example.ui.components.HoldToStopShimmerButton
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.SapphireCard
import com.example.ui.components.SapphireProgressBar
import com.example.ui.components.SapphireTextField
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.ShimmerSmallButton
import com.example.ui.theme.CardBorderSapphire
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.IceBlueText
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedSteelText
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SapphireInputBg
import com.example.ui.theme.WarmGold
import com.example.ui.theme.WarmGoldSoft
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    engineState: EngineUiState,
    subState: UserSubscriptionState,
    dailyStats: DailyStatsSnapshot,
    consoleLogs: List<String>,
    bridgeActive: Boolean,
    proxyEnabled: Boolean,
    verifiedIp: String?,
    trueServerNowMs: () -> Long,
    onSelectHours: (Int) -> Unit,
    onStartAutomation: (Int) -> Unit,
    onStopAutomation: () -> Unit,
    onToggleSurfingReady: (Boolean) -> Unit,
    onOpenPlans: () -> Unit
) {
    var customHoursText by remember { mutableStateOf("") }
    val presetHours = listOf(1, 2, 4, 8, 12, 24, -1)

    val watchProgressRaw = if (engineState.watchTargetSeconds > 0) {
        (engineState.watchElapsedSeconds.toFloat() / engineState.watchTargetSeconds.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val watchProgress by animateFloatAsState(targetValue = watchProgressRaw, label = "watch_progress")

    val subRemainingText = remember(subState.expiresAtMillis, engineState.remainingSeconds / 60L) {
        val exp = subState.expiresAtMillis
        if (exp == null) "None"
        else {
            val diffSec = ((exp - trueServerNowMs()) / 1000L).coerceAtLeast(0L)
            val days = diffSec / 86400L
            val hrs = (diffSec % 86400L) / 3600L
            val mins = (diffSec % 3600L) / 60L
            if (days > 0) "${days}d ${hrs}h" else "${hrs}h ${mins}m"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Bento Status Bar: Engine Beacon + Proxy Badge + Plan Validity Chip
        SapphireCard(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    PulsingStatusDot(
                        active = engineState.isRunning && !engineState.isPausedForCaptcha && !engineState.isPausedForLogin,
                        activeColor = ElectricBlue,
                        idleColor = if (engineState.isPausedForCaptcha || engineState.isPausedForLogin) WarmGold else MutedSteelText
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (engineState.isRunning) engineState.phaseLabel else "ENGINE READY",
                            color = CrispWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            fontFamily = MonoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Plan: ${subState.planType} • Left: $subRemainingText",
                            color = IceBlueText,
                            fontSize = 12.sp,
                            fontFamily = MonoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                ShimmerSmallButton(
                    text = "Plans",
                    onClick = onOpenPlans,
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Subscriptions,
                            contentDescription = "Plans",
                            tint = CrispWhite,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    testTag = "open_plans_button"
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Proxy Badge + Plan Validity Chip Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = SapphireInputBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (bridgeActive) ElectricBlue.copy(alpha = 0.6f)
                        else if (proxyEnabled) WarmGold.copy(alpha = 0.6f)
                        else CardBorderSapphire
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.VpnLock,
                            contentDescription = null,
                            tint = if (bridgeActive) ElectricBlue else if (proxyEnabled) WarmGold else IceBlueText,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                bridgeActive && !verifiedIp.isNullOrBlank() -> "PROXY: $verifiedIp"
                                bridgeActive -> "PROXY: BRIDGE ON"
                                proxyEnabled -> "PROXY: FAIL-SAFE"
                                else -> "NET: DIRECT / VPN"
                            },
                            color = if (bridgeActive) IceBlueText else if (proxyEnabled) WarmGold else IceBlueText,
                            fontSize = 11.sp,
                            fontFamily = MonoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    color = SapphireInputBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, WarmGold.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = subState.planType.uppercase(),
                        color = WarmGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MonoFontFamily,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Sapphire-to-Gold Live WATCH Progress Card (always sleek when running)
        if (engineState.isRunning) {
            SapphireCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = WarmGold.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (engineState.watchTargetSeconds > 0) {
                            "WATCH ${engineState.watchElapsedSeconds}s / ${engineState.watchTargetSeconds}s"
                        } else {
                            "WATCH: Locating task..."
                        },
                        color = WarmGoldSoft,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (engineState.remainingSeconds < 0L) "∞ NON-STOP"
                        else formatHms(engineState.remainingSeconds),
                        color = IceBlueText,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                SapphireProgressBar(progress = watchProgress, height = 9.dp)
                if (engineState.currentTaskTitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = engineState.currentTaskTitle,
                        color = IceBlueText,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 2-Column Bento Stats Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SapphireCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = WarmGold, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("BALANCE", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = dailyStats.lastBalance,
                    color = WarmGold,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            SapphireCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.TrendingUp, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("TODAY EARNED", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = String.format(Locale.US, "%.2f ₽", dailyStats.earningsRub),
                    color = CrispWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SapphireCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("YT COMPLETED", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${dailyStats.ytCompleted}",
                    color = CrispWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
            SapphireCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = WarmGold, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ACTIVE TIME", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = formatHms(dailyStats.activeSeconds),
                    color = IceBlueText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
        }

        // Compact Hour Selector & Engine Control Card
        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = WarmGold, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (engineState.isRunning) "Timer Locked While Running" else "Run Timer Selection",
                    color = CrispWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                presetHours.forEach { hrs ->
                    val label = if (hrs == -1) "Non-Stop ∞" else "${hrs}H"
                    ShimmerSmallButton(
                        text = label,
                        onClick = {
                            customHoursText = ""
                            onSelectHours(hrs)
                        },
                        enabled = !engineState.isRunning,
                        selected = engineState.selectedHours == hrs,
                        testTag = "hour_chip_${if (hrs == -1) "nonstop" else hrs}"
                    )
                }
            }

            if (!engineState.isRunning) {
                Spacer(modifier = Modifier.height(10.dp))
                SapphireTextField(
                    value = customHoursText,
                    onValueChange = { raw ->
                        val filtered = raw.filter { it.isDigit() }.take(3)
                        customHoursText = filtered
                        filtered.toIntOrNull()?.takeIf { it > 0 }?.let { onSelectHours(it) }
                    },
                    label = "Custom Hours",
                    placeholder = "e.g., 6",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    testTag = "custom_hours_input"
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (engineState.isRunning) {
                HoldToStopShimmerButton(
                    onStopConfirmed = onStopAutomation,
                    testTag = "hold_to_stop_button"
                )
            } else {
                ShimmerGradientButton(
                    onClick = { onStartAutomation(engineState.selectedHours) },
                    testTag = "start_automation_button",
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (engineState.selectedHours <= 0) {
                        Icon(Icons.Rounded.AllInclusive, contentDescription = null, tint = CrispWhite, modifier = Modifier.size(20.dp))
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = CrispWhite, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (engineState.selectedHours <= 0) "Start Automation (24/7 Non-Stop)"
                        else "Start Automation (${engineState.selectedHours}H)",
                        color = CrispWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }

        // Surfing Ready (Coming Soon) non-interfering switch
        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Surfing Ready (Coming Soon)",
                        color = CrispWhite,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Pre-mounts Surf Main & Viewer tabs without touching YouTube loop.",
                        color = IceBlueText,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = engineState.surfingReadyEnabled,
                    onCheckedChange = onToggleSurfingReady,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = CrispWhite,
                        checkedTrackColor = RoyalBluePrimary,
                        uncheckedThumbColor = IceBlueText,
                        uncheckedTrackColor = SapphireInputBg
                    )
                )
            }
        }

        // Live Console Logs Preview
        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Terminal, contentDescription = null, tint = WarmGold, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Live Engine Console",
                    color = CrispWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = SapphireInputBg,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CardBorderSapphire),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val recent = consoleLogs.takeLast(8)
                    if (recent.isEmpty()) {
                        Text(
                            text = "[Idle] Waiting to start seo-fast.ru/work_youtube...",
                            color = IceBlueText,
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp
                        )
                    } else {
                        recent.forEach { line ->
                            Text(
                                text = line,
                                color = if (line.contains("Error", true) || line.contains("CAPTCHA", true)) WarmGold else IceBlueText,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

private fun formatHms(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return "%02d:%02d:%02d".format(h, m, sec)
}
