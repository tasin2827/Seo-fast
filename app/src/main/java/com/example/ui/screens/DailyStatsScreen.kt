package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DailyStatsSnapshot
import com.example.ui.components.SapphireCard
import com.example.ui.components.ShimmerSmallButton
import com.example.ui.theme.CardBorderSapphire
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.IceBlueText
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SapphireInputBg
import com.example.ui.theme.WarmGold
import java.util.Locale

@Composable
fun DailyStatsScreen(
    stats: DailyStatsSnapshot,
    consoleLogs: List<String>,
    onClearLogs: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Daily Stats (${stats.dateKey})",
            color = CrispWhite,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SapphireCard(modifier = Modifier.weight(1f)) {
                Text("YT COMPLETED", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${stats.ytCompleted}",
                    color = ElectricBlue,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
            SapphireCard(modifier = Modifier.weight(1f)) {
                Text("TODAY EARNINGS", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = String.format(Locale.US, "%.2f ₽", stats.earningsRub),
                    color = WarmGold,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SapphireCard(modifier = Modifier.weight(1f)) {
                Text("LIVE BALANCE", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stats.lastBalance,
                    color = CrispWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
            SapphireCard(modifier = Modifier.weight(1f)) {
                Text("CAPTCHA HITS", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${stats.captchaHits}",
                    color = WarmGold,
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
            SapphireCard(modifier = Modifier.weight(1f)) {
                Text("ACTIVE TIME", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = formatDuration(stats.activeSeconds),
                    color = CrispWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
            SapphireCard(modifier = Modifier.weight(1f)) {
                Text("SURF DONE", color = IceBlueText, fontSize = 11.sp, fontFamily = MonoFontFamily)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${stats.surfCompleted} (Soon)",
                    color = IceBlueText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MonoFontFamily
                )
            }
        }

        SapphireCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Engine Console History",
                    color = CrispWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                ShimmerSmallButton(
                    text = "Clear",
                    onClick = onClearLogs,
                    testTag = "clear_logs_button"
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                color = SapphireInputBg,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CardBorderSapphire),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (consoleLogs.isEmpty()) {
                        Text(
                            text = "No logs recorded yet.",
                            color = IceBlueText,
                            fontFamily = MonoFontFamily,
                            fontSize = 12.sp
                        )
                    } else {
                        consoleLogs.takeLast(40).forEach { line ->
                            Text(
                                text = line,
                                color = if (line.contains("Error", true) || line.contains("CAPTCHA", true)) WarmGold else IceBlueText,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return "%02dh %02dm %02ds".format(h, m, s)
}
