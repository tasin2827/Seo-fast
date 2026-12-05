package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.automation.EngineUiState
import com.example.automation.WebTab
import com.example.ui.components.ShimmerSmallButton
import com.example.ui.theme.CardBorderEmerald
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.EmeraldInputBg
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianTealBg
import com.example.ui.theme.SoftMint
import kotlin.math.roundToInt

@Composable
fun AutomationScreen(
    selectedWebTab: WebTab,
    currentUrl: String,
    engineState: EngineUiState,
    onSelectWebTab: (WebTab) -> Unit,
    onLoadUrl: (WebTab, String) -> Unit,
    onBack: (WebTab) -> Unit,
    onRefresh: (WebTab) -> Unit,
    onEnterFullscreen: () -> Unit,
    onViewportPositioned: (IntOffset, IntSize) -> Unit
) {
    var urlInput by remember(currentUrl) { mutableStateOf(currentUrl) }

    LaunchedEffect(currentUrl) {
        urlInput = currentUrl
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianTealBg)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        // Compact 1-row 4 WebView tab pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WebTab.entries.forEach { tab ->
                ShimmerSmallButton(
                    text = tab.label,
                    onClick = { onSelectWebTab(tab) },
                    selected = selectedWebTab == tab,
                    modifier = Modifier.weight(1f),
                    testTag = "web_tab_${tab.name.lowercase()}"
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Slim URL + action controls bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ShimmerSmallButton(
                text = "",
                onClick = { onBack(selectedWebTab) },
                leadingIcon = {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = CrispWhite,
                        modifier = Modifier.size(16.dp)
                    )
                },
                testTag = "web_back_button"
            )

            Surface(
                color = EmeraldInputBg,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CardBorderEmerald),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.padding(horizontal = 10.dp)
                ) {
                    BasicTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        cursorBrush = SolidColor(EmeraldPrimary),
                        textStyle = TextStyle(
                            color = SoftMint,
                            fontSize = 12.sp,
                            fontFamily = MonoFontFamily
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = { onLoadUrl(selectedWebTab, urlInput) }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            ShimmerSmallButton(
                text = "Go",
                onClick = { onLoadUrl(selectedWebTab, urlInput) },
                testTag = "web_go_button"
            )

            ShimmerSmallButton(
                text = "",
                onClick = { onRefresh(selectedWebTab) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "Refresh",
                        tint = CrispWhite,
                        modifier = Modifier.size(16.dp)
                    )
                },
                testTag = "web_refresh_button"
            )

            ShimmerSmallButton(
                text = "",
                onClick = onEnterFullscreen,
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Fullscreen,
                        contentDescription = "Fullscreen",
                        tint = CrispWhite,
                        modifier = Modifier.size(18.dp)
                    )
                },
                testTag = "web_fullscreen_button"
            )
        }

        if (engineState.isRunning) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "LIVE: ${engineState.phaseLabel}",
                    color = EmeraldPrimary,
                    fontSize = 11.sp,
                    fontFamily = MonoFontFamily
                )
                if (engineState.watchTargetSeconds > 0) {
                    Text(
                        text = "WATCH ${engineState.watchElapsedSeconds}/${engineState.watchTargetSeconds}s",
                        color = SoftMint,
                        fontSize = 11.sp,
                        fontFamily = MonoFontFamily
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Measured Live Web Viewport Placeholder (75%-85%+ screen height)
        Surface(
            color = EmeraldInputBg,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, CardBorderEmerald),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onGloballyPositioned { coords: LayoutCoordinates ->
                    val pos = coords.positionInRoot()
                    onViewportPositioned(
                        IntOffset(pos.x.roundToInt(), pos.y.roundToInt()),
                        coords.size
                    )
                }
        ) {
            // Persistent WebViewManager.containerFrame overlays this exact measured rect
            Spacer(modifier = Modifier.fillMaxSize())
        }
    }
}
