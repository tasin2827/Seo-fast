package com.example.ui.screens

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AppViewModel
import com.example.ui.BottomNavTab
import com.example.ui.components.SapphireCard
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.ShimmerSmallButton
import com.example.ui.theme.CardBorderSapphire
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DangerBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepSpaceNavyBg
import com.example.ui.theme.DimSlateText
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.FloatingNavNavy
import com.example.ui.theme.IceBlueText
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SapphireInputBg
import com.example.ui.theme.WarmGold
import com.example.ui.theme.WarmGoldSoft

@Composable
fun MainShellScreen(
    viewModel: AppViewModel,
    onOpenPlans: () -> Unit
) {
    val selectedTab by viewModel.selectedBottomTab.collectAsStateWithLifecycle()
    val isFullscreen by viewModel.isFullscreenWeb.collectAsStateWithLifecycle()
    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val subState by viewModel.subscriptionState.collectAsStateWithLifecycle()
    val dailyStats by viewModel.dailyStats.collectAsStateWithLifecycle()
    val consoleLogs by viewModel.consoleLogs.collectAsStateWithLifecycle()
    val proxyConfig by viewModel.proxyConfig.collectAsStateWithLifecycle()
    val bridgeActive by viewModel.bridgeActive.collectAsStateWithLifecycle()
    val verifiedIp by viewModel.verifiedIp.collectAsStateWithLifecycle()
    val proxyTesting by viewModel.proxyTesting.collectAsStateWithLifecycle()
    val proxyTestResult by viewModel.proxyTestResult.collectAsStateWithLifecycle()
    val alarmVolume by viewModel.alarmVolume.collectAsStateWithLifecycle()
    val watchBufferSeconds by viewModel.watchBufferSeconds.collectAsStateWithLifecycle()
    val selectedWebTab by viewModel.selectedWebTab.collectAsStateWithLifecycle()
    val currentWebUrl by viewModel.currentWebUrl.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()

    var webViewportOffset by remember { mutableStateOf(IntOffset.Zero) }
    var webViewportSize by remember { mutableStateOf(IntSize.Zero) }
    var pauseModalDismissed by remember(
        engineState.isPausedForCaptcha,
        engineState.isPausedForLogin
    ) { mutableStateOf(false) }
    val density = LocalDensity.current

    BackHandler(enabled = isFullscreen || selectedTab != BottomNavTab.DASHBOARD) {
        if (isFullscreen) {
            viewModel.toggleFullscreenWeb(false)
        } else {
            viewModel.selectBottomTab(BottomNavTab.DASHBOARD)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepSpaceNavyBg)
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = DeepSpaceNavyBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!isFullscreen) {
                    FloatingSapphireNavBar(
                        selectedTab = selectedTab,
                        onSelectTab = viewModel::selectBottomTab
                    )
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(if (!isFullscreen) Modifier.statusBarsPadding() else Modifier)
            ) {
                if (!isFullscreen && (engineState.isPausedForCaptcha || engineState.isPausedForLogin) && pauseModalDismissed) {
                    SapphireCard(
                        borderColor = WarmGold,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = WarmGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (engineState.isPausedForCaptcha) "Solve captcha & tap Resume"
                                else "Log in to seo-fast.ru & tap Resume",
                                color = CrispWhite,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (engineState.isPausedForCaptcha) {
                                ShimmerSmallButton(
                                    text = "Mute",
                                    onClick = viewModel::muteCaptchaAlarm,
                                    testTag = "banner_mute_button"
                                )
                            }
                            ShimmerSmallButton(
                                text = "Resume",
                                onClick = viewModel::resumeAfterCaptcha,
                                testTag = "banner_resume_button"
                            )
                        }
                    }
                }

                if (!isFullscreen && (!actionMessage.isNullOrBlank() || !actionError.isNullOrBlank())) {
                    val isErr = !actionError.isNullOrBlank()
                    Surface(
                        color = if (isErr) DangerBg else SapphireInputBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isErr) DangerRed else ElectricBlue
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = (actionError ?: actionMessage).orEmpty(),
                                color = CrispWhite,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            ShimmerSmallButton(
                                text = "OK",
                                onClick = { viewModel.clearActionMessages() }
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "bottom_nav_content",
                    modifier = Modifier.fillMaxSize()
                ) { tab ->
                    when (tab) {
                        BottomNavTab.DASHBOARD -> DashboardScreen(
                            engineState = engineState,
                            subState = subState,
                            dailyStats = dailyStats,
                            consoleLogs = consoleLogs,
                            bridgeActive = bridgeActive,
                            proxyEnabled = proxyConfig.enabled,
                            verifiedIp = verifiedIp,
                            trueServerNowMs = { viewModel.trueServerNowMs() },
                            onSelectHours = viewModel::setSelectedHours,
                            onStartAutomation = viewModel::startAutomation,
                            onStopAutomation = viewModel::stopAutomation,
                            onToggleSurfingReady = viewModel::setSurfingReadyToggle,
                            onOpenPlans = onOpenPlans
                        )
                        BottomNavTab.AUTOMATION -> AutomationScreen(
                            selectedWebTab = selectedWebTab,
                            currentUrl = currentWebUrl,
                            engineState = engineState,
                            onSelectWebTab = { viewModel.webViewManager.selectTab(it) },
                            onLoadUrl = { webTab, url -> viewModel.webViewManager.loadUrl(webTab, url) },
                            onBack = { webTab -> viewModel.webViewManager.goBack(webTab) },
                            onRefresh = { webTab -> viewModel.webViewManager.reload(webTab) },
                            onEnterFullscreen = { viewModel.toggleFullscreenWeb(true) },
                            onViewportPositioned = { offset, size ->
                                webViewportOffset = offset
                                webViewportSize = size
                            }
                        )
                        BottomNavTab.STATS -> DailyStatsScreen(
                            stats = dailyStats,
                            consoleLogs = consoleLogs,
                            onClearLogs = viewModel::clearLogs
                        )
                        BottomNavTab.SETTINGS -> ProxySettingsScreen(
                            proxyConfig = proxyConfig,
                            bridgeActive = bridgeActive,
                            verifiedIp = verifiedIp,
                            proxyTesting = proxyTesting,
                            proxyTestResult = proxyTestResult,
                            alarmVolume = alarmVolume,
                            watchBufferSeconds = watchBufferSeconds,
                            hardwareDeviceId = viewModel.hardwareDeviceId,
                            userEmail = subState.email,
                            onParseQuickPaste = viewModel::parseQuickPaste,
                            onSaveProxy = viewModel::saveAndApplyProxy,
                            onTestProxy = viewModel::testProxy,
                            onApplyNordPreset = viewModel::connectNordVpnSocksPreset,
                            onLaunchExternalVpnSplitTunnel = viewModel::openExternalVpnApp,
                            onVolumeChange = viewModel::setAlarmVolume,
                            onTestSound = viewModel::testAlarmSound,
                            onMuteSound = viewModel::muteCaptchaAlarm,
                            onBufferSecondsChange = viewModel::setWatchBufferSeconds,
                            onOpenOverlaySettings = viewModel::openOverlaySettings,
                            onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                            onSignOut = viewModel::signOut
                        )
                    }
                }
            }
        }

        // Permanently mounted WebView container — NEVER detached across bottom tab switches!
        val showWebView = isFullscreen || (selectedTab == BottomNavTab.AUTOMATION && webViewportSize.width > 0)
        viewModel.webViewManager.allowContainerTouches = showWebView
        if (webViewportSize.width > 200 && webViewportSize.height > 200) {
            viewModel.webViewManager.updateViewportSize(webViewportSize.width, webViewportSize.height)
        }

        val webViewModifier = if (isFullscreen) {
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .zIndex(2f)
        } else if (selectedTab == BottomNavTab.AUTOMATION && webViewportSize.width > 0) {
            val wDp = with(density) { webViewportSize.width.toDp() }
            val hDp = with(density) { webViewportSize.height.toDp() }
            Modifier
                .offset { webViewportOffset }
                .size(width = wDp, height = hDp)
                .zIndex(2f)
        } else {
            // Keep full mobile dimensions behind opaque Scaffold so WebView layout & nativeTap remain valid
            Modifier
                .fillMaxSize()
                .alpha(0f)
                .zIndex(-1f)
        }

        AndroidView(
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    viewModel.webViewManager.attachToActivityHost(this)
                }
            },
            update = { host ->
                host.alpha = if (showWebView) 1f else 0f
                if (showWebView || host.childCount == 0) {
                    viewModel.webViewManager.attachToActivityHost(host)
                }
            },
            modifier = webViewModifier
        )

        if (isFullscreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .zIndex(10f)
            ) {
                ShimmerSmallButton(
                    text = "Exit Fullscreen",
                    onClick = { viewModel.toggleFullscreenWeb(false) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.FullscreenExit,
                            contentDescription = "Exit Fullscreen",
                            tint = CrispWhite,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    testTag = "exit_fullscreen_button"
                )
            }
        }
    }

    // Universal Captcha Detected Modal
    if (engineState.isPausedForCaptcha && !pauseModalDismissed) {
        Dialog(onDismissRequest = { pauseModalDismissed = true }) {
            SapphireCard(
                borderColor = WarmGold,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = "Captcha Alert",
                        tint = WarmGold,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Captcha Detected",
                        color = CrispWhite,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Engine paused on ${engineState.captchaTab?.label ?: "Live Web"} (${engineState.captchaKind}). Solve it in Live Web and tap Resume.",
                    color = IceBlueText,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(14.dp))
                ShimmerGradientButton(
                    onClick = {
                        pauseModalDismissed = true
                        viewModel.goToCaptchaTab()
                    },
                    testTag = "go_to_captcha_tab_button",
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Go to Captcha Tab", color = CrispWhite, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ShimmerSmallButton(
                        text = "Mute",
                        onClick = viewModel::muteCaptchaAlarm,
                        modifier = Modifier.weight(1f),
                        testTag = "modal_mute_button"
                    )
                    ShimmerSmallButton(
                        text = "Resume",
                        onClick = viewModel::resumeAfterCaptcha,
                        modifier = Modifier.weight(1f),
                        testTag = "modal_resume_button"
                    )
                }
            }
        }
    } else if (engineState.isPausedForLogin && !pauseModalDismissed) {
        Dialog(onDismissRequest = { pauseModalDismissed = true }) {
            SapphireCard(
                borderColor = WarmGold,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = "Login Required",
                        tint = WarmGold,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "seo-fast.ru Login Required",
                        color = CrispWhite,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Please sign in to your seo-fast.ru account inside YT Main, then tap Resume.",
                    color = IceBlueText,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(14.dp))
                ShimmerGradientButton(
                    onClick = {
                        pauseModalDismissed = true
                        viewModel.goToLoginTab()
                    },
                    testTag = "go_to_login_tab_button",
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open YT Main", color = CrispWhite, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                ShimmerSmallButton(
                    text = "Resume Automation",
                    onClick = viewModel::resumeAfterCaptcha,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "login_modal_resume_button"
                )
            }
        }
    }
}

@Composable
private fun FloatingSapphireNavBar(
    selectedTab: BottomNavTab,
    onSelectTab: (BottomNavTab) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Surface(
            color = FloatingNavNavy,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, CardBorderSapphire),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val selected = selectedTab == tab
                    val icon = when (tab) {
                        BottomNavTab.DASHBOARD -> Icons.Rounded.Dashboard
                        BottomNavTab.AUTOMATION -> Icons.Rounded.PlayCircle
                        BottomNavTab.STATS -> Icons.Rounded.BarChart
                        BottomNavTab.SETTINGS -> Icons.Rounded.Tune
                    }
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) RoyalBluePrimary.copy(alpha = 0.24f) else Color.Transparent,
                        animationSpec = spring(stiffness = 500f),
                        label = "nav_pill"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) WarmGoldSoft else DimSlateText,
                        animationSpec = spring(stiffness = 500f),
                        label = "nav_content"
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("nav_${tab.name.lowercase()}")
                            .clip(RoundedCornerShape(16.dp))
                            .background(pillColor)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = ripple(color = IceBlueText),
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) }
                            )
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = tab.label,
                                tint = contentColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = when (tab) {
                                    BottomNavTab.DASHBOARD -> "Dashboard"
                                    BottomNavTab.AUTOMATION -> "Live Web"
                                    BottomNavTab.STATS -> "Stats"
                                    BottomNavTab.SETTINGS -> "Settings"
                                },
                                color = contentColor,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
