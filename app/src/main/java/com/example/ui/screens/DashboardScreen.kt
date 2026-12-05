package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.EngineUiState
import com.example.data.DailyStatsSnapshot
import com.example.data.UserSubscriptionState
import com.example.ui.components.EmeraldCard
import com.example.ui.components.EmeraldTextField
import com.example.ui.components.HoldToStopShimmerButton
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.ShimmerSmallButton
import com.example.ui.theme.BrightCyan
import com.example.ui.theme.CardBorderEmerald
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.EmeraldInputBg
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SoftMint
import com.example.ui.theme.WarningAmber
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    engineState: EngineUiState,
    subState: UserSubscriptionState,
    dailyStats: DailyStatsSnapshot,
    consoleLogs: List<String>,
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
        // Status Header Card
        EmeraldCard(modifier = Modifier.fillMaxWidth().animateContentSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulsingStatusDot(
                        active = engineState.isRunning && !engineState.isPausedForCaptcha,
                        activeColor = EmeraldPrimary,
                        idleColor = if (engineState.isPausedForCaptcha) WarningAmber else SoftMint.copy(alpha = 0.4f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (engineState.isRunning) engineState.phaseLabel else "ENGINE READY",
                            color = CrispWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            fontFamily = MonoFontFamily
                        )
                        Text(
                            text = "Plan: ${subState.planType} • Left: $subRemainingText",
                            color = SoftMint,
                            fontSize = 12.sp,
                            fontFamily = MonoFontFamily
                        )
                    }
                }
                ShimmerSmallButton(
                    text = "Plans",
                    onClick = onOpenPlans,
                    leadingIcon = {
                        Icon(Icons.Rounded.Subscriptions, contentDescription = null, tint = CrispWhite, modifier = Modifier.size(14.dp))
                    },
                    testTag = "open_plans_button"
                )
            }

            if (engineState.isRunning) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (engineState.watchTargetSeconds > 0) {
                            "WATCH: ${engineState.watchElapsedSeconds}s / ${engineState.watchTargetSeconds}s"
                        } else {
                            "WATCH: Waiting for video..."
                        },
                        color = EmeraldPrimary,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = if (engineState.remainingSeconds < 0L) "∞ NON-STOP"
                        else formatHms(engineState.remainingSeconds),
                        color = BrightCyan,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { watchProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = EmeraldPrimary,
                    trackColor = EmeraldInputBg
                )
                if (engineState.currentTaskTitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = engineState.currentTaskTitle,
                        color = SoftMint,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Hour Selector & Timer Lock Card
        EmeraldCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (engineState.isRunning) "Timer Locked While Running" else "Select Run Duration",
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EmeraldTextField(
                        value = customHoursText,
                        onValueChange = { raw ->
                            val filtered = raw.filter { it.isDigit() }.take(3)
                            customHoursText = filtered
                            filtered.toIntOrNull()?.takeIf { it > 0 }?.let { onSelectHours(it) }
                        },
                        label = "Custom Hours",
                        placeholder = "e.g., 6",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        testTag = "custom_hours_input"
                    )
                }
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

        // Surfing Ready (Coming Soon) non-interfering toggle
        EmeraldCard(modifier = Modifier.fillMaxWidth()) {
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
                        text = "Keeps Surf Main & Surf Viewer tabs mounted without interfering with YouTube loop.",
                        color = SoftMint,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = engineState.surfingReadyEnabled,
                    onCheckedChange = onToggleSurfingReady,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = CrispWhite,
                        checkedTrackColor = EmeraldPrimary,
                        uncheckedThumbColor = SoftMint,
                        uncheckedTrackColor = EmeraldInputBg
                    )
                )
            }
        }

        // Today's Snapshot Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            EmeraldCard(modifier = Modifier.weight(1f)) {
                Text("BALANCE", color = SoftMint, fontSize = 11.sp, fontFamily = MonoFontFamily)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = dailyStats.lastBalance,
                    color = EmeraldPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
            EmeraldCard(modifier = Modifier.weight(1f)) {
                Text("YT DONE", color = SoftMint, fontSize = 11.sp, fontFamily = MonoFontFamily)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${dailyStats.ytCompleted}",
                    color = CrispWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
            EmeraldCard(modifier = Modifier.weight(1f)) {
                Text("TODAY", color = SoftMint, fontSize = 11.sp, fontFamily = MonoFontFamily)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = String.format(Locale.US, "%.2f ₽", dailyStats.earningsRub),
                    color = BrightCyan,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
        }

        // Live Console Logs Preview
        EmeraldCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Live Engine Console",
                color = CrispWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = EmeraldInputBg,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CardBorderEmerald),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    val recent = consoleLogs.takeLast(8)
                    if (recent.isEmpty()) {
                        Text(
                            text = "[Idle] Waiting to start seo-fast.ru/work_youtube...",
                            color = SoftMint,
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp
                        )
                    } else {
                        recent.forEach { line ->
                            Text(
                                text = line,
                                color = SoftMint,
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
    }
}

private fun formatHms(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return "%02d:%02d:%02d".format(h, m, sec)
}
