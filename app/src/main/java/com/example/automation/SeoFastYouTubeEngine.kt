package com.example.automation

import com.example.audio.CaptchaAlarmManager
import com.example.core.AppConfig
import com.example.data.StatsRepository
import com.example.data.SubscriptionRepository
import com.example.proxy.ProxyManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

data class EngineUiState(
    val isRunning: Boolean = false,
    val isPausedForCaptcha: Boolean = false,
    val isPausedForLogin: Boolean = false,
    val captchaTab: WebTab? = null,
    val captchaKind: String = "",
    val phaseLabel: String = "IDLE",
    val currentTaskTitle: String = "",
    val watchElapsedSeconds: Int = 0,
    val watchTargetSeconds: Int = 0,
    val selectedHours: Int = 2, // -1 means Non-Stop
    val remainingSeconds: Long = 0L, // -1L when Non-Stop
    val totalRunSeconds: Long = 0L,
    val surfingReadyEnabled: Boolean = false
)

class SeoFastYouTubeEngine(
    private val webViewManager: WebViewManager,
    private val statsRepository: StatsRepository,
    private val captchaAlarmManager: CaptchaAlarmManager,
    private val proxyManager: ProxyManager,
    private val subscriptionRepository: SubscriptionRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(EngineUiState())
    val state: StateFlow<EngineUiState> = _state.asStateFlow()

    private var mainLoopJob: Job? = null
    private var timerJob: Job? = null
    private var captchaMonitorJob: Job? = null
    private var activeTaskJob: Job? = null

    @Volatile
    private var stopRequested = false

    init {
        webViewManager.setOnRenderCrashListener { tab ->
            statsRepository.appendLog("[Recovery] ${tab.label} renderer crashed & recreated.")
        }
    }

    fun setSelectedHours(hours: Int) {
        if (_state.value.isRunning) return
        _state.update { it.copy(selectedHours = hours) }
    }

    fun setSurfingReadyToggle(enabled: Boolean) {
        _state.update { it.copy(surfingReadyEnabled = enabled) }
        statsRepository.appendLog(
            if (enabled) "[Surf] Surfing tab pre-mounted (Coming Soon mode enabled)."
            else "[Surf] Surfing toggle disabled (YouTube engine active)."
        )
    }

    fun start(hours: Int, onAutoStopped: () -> Unit) {
        if (_state.value.isRunning) return
        stopRequested = false

        val isNonStop = hours <= 0
        val totalSecs = if (isNonStop) -1L else hours.toLong() * 3600L

        _state.update {
            it.copy(
                isRunning = true,
                isPausedForCaptcha = false,
                isPausedForLogin = false,
                captchaTab = null,
                captchaKind = "",
                phaseLabel = "STARTING",
                currentTaskTitle = "",
                watchElapsedSeconds = 0,
                watchTargetSeconds = 0,
                selectedHours = hours,
                remainingSeconds = totalSecs,
                totalRunSeconds = totalSecs
            )
        }

        statsRepository.appendLog(
            if (isNonStop) "[Engine] Started 24/7 Non-Stop YouTube automation."
            else "[Engine] Started YouTube automation for ${hours}H timer."
        )

        startCountdownAndKeepAlive(onAutoStopped)
        startCaptchaMonitor()
        startAutomationLoop(onAutoStopped)
    }

    fun stop(reason: String = "Stopped by user") {
        stopRequested = true
        mainLoopJob?.cancel()
        mainLoopJob = null
        activeTaskJob?.cancel()
        activeTaskJob = null
        timerJob?.cancel()
        timerJob = null
        captchaMonitorJob?.cancel()
        captchaMonitorJob = null
        captchaAlarmManager.stopAlarm()
        webViewManager.clearYtViewer()
        _state.update {
            it.copy(
                isRunning = false,
                isPausedForCaptcha = false,
                isPausedForLogin = false,
                captchaTab = null,
                phaseLabel = "IDLE",
                watchElapsedSeconds = 0,
                watchTargetSeconds = 0,
                remainingSeconds = 0L
            )
        }
        statsRepository.appendLog("[Engine] $reason")
    }

    fun muteCaptchaAlarm() {
        captchaAlarmManager.stopAlarm()
        statsRepository.appendLog("[Captcha] Alarm muted by user.")
    }

    fun resumeAfterCaptchaOrLogin() {
        captchaAlarmManager.stopAlarm()
        _state.update {
            it.copy(
                isPausedForCaptcha = false,
                isPausedForLogin = false,
                captchaTab = null,
                captchaKind = "",
                phaseLabel = "RESUMING"
            )
        }
        statsRepository.appendLog("[Engine] Resumed after user verification.")
    }

    private fun shouldKeepRunning(): Boolean {
        if (stopRequested || !_state.value.isRunning) return false
        val sub = subscriptionRepository.subscriptionState.value
        if (!sub.isActive) return false
        val rem = _state.value.remainingSeconds
        if (rem == 0L && _state.value.totalRunSeconds > 0L) return false
        return true
    }

    private fun startCountdownAndKeepAlive(onAutoStopped: () -> Unit) {
        timerJob?.cancel()
        timerJob = scope.launch {
            var tick = 0
            while (isActive && _state.value.isRunning && !stopRequested) {
                delay(1_000L)
                tick++

                // Keep Chromium timers & video alive every 2 seconds
                if (tick % 2 == 0) {
                    webViewManager.keepAliveTick()
                }

                // Enforce active subscription server-time check
                subscriptionRepository.recomputeSubscriptionState()
                if (!subscriptionRepository.subscriptionState.value.isActive) {
                    stop("Subscription expired during run.")
                    onAutoStopped()
                    break
                }

                val cur = _state.value
                if (!cur.isPausedForCaptcha && !cur.isPausedForLogin) {
                    statsRepository.incrementActiveSecond()
                    if (cur.remainingSeconds > 0L) {
                        var hitZero = false
                        _state.update { state ->
                            if (state.remainingSeconds > 0L) {
                                val nextRem = state.remainingSeconds - 1L
                                if (nextRem <= 0L) hitZero = true
                                state.copy(remainingSeconds = nextRem)
                            } else state
                        }
                        if (hitZero) {
                            stop("Scheduled timer reached 00:00:00.")
                            onAutoStopped()
                            break
                        }
                    }
                }
            }
        }
    }

    private fun startCaptchaMonitor() {
        captchaMonitorJob?.cancel()
        captchaMonitorJob = scope.launch {
            while (isActive && _state.value.isRunning && !stopRequested) {
                delay(1_700L)
                val cur = _state.value
                if (cur.isPausedForCaptcha) continue

                val tabsToCheck = listOf(WebTab.YT_VIEWER, WebTab.YT_MAIN)
                for (tab in tabsToCheck) {
                    val raw = runCatching {
                        webViewManager.evalJs(tab, SeoFastJsScripts.UNIVERSAL_CAPTCHA_DETECTOR_JS)
                    }.getOrNull().orEmpty()
                    if (raw.isEmpty()) continue
                    val json = runCatching { JSONObject(raw) }.getOrNull() ?: continue
                    if (json.optBoolean("detected", false)) {
                        val kind = json.optString("kind", "challenge")
                        _state.update {
                            it.copy(
                                isPausedForCaptcha = true,
                                captchaTab = tab,
                                captchaKind = kind,
                                phaseLabel = "CAPTCHA PAUSED"
                            )
                        }
                        statsRepository.recordCaptchaHit()
                        statsRepository.appendLog("[CAPTCHA] Detected ($kind) on ${tab.label}! Engine paused.")
                        captchaAlarmManager.startLoopingAlarm()
                        break
                    }
                }
            }
        }
    }

    private fun startAutomationLoop(onAutoStopped: () -> Unit) {
        mainLoopJob?.cancel()
        mainLoopJob = scope.launch {
            val proxyRes = proxyManager.ensureAppliedForEngine()
            proxyRes.onSuccess { msg ->
                statsRepository.appendLog("[Proxy] $msg")
            }.onFailure { err ->
                statsRepository.appendLog("[Proxy] Warning: ${err.message}")
            }

            while (isActive && shouldKeepRunning()) {
                try {
                    waitWhilePaused()
                    if (!shouldKeepRunning()) break

                    // Ensure we respect proxy fail-safe if proxy is enabled but bridge failed
                    val proxyCfg = proxyManager.config.value
                    if (proxyCfg.enabled && !proxyManager.bridgeActive.value) {
                        statsRepository.appendLog("[Proxy] Fail-safe active: retrying LocalProxyBridge...")
                        val retry = proxyManager.ensureAppliedForEngine()
                        if (retry.isFailure) {
                            delay(5_000L)
                            continue
                        }
                    }

                    // Run one cycle with a freeze-aware Watchdog (covers 45s cooldown + page loads + 12s confirmation)
                    val watchdogBudgetMs = ((_state.value.watchTargetSeconds.coerceAtLeast(24) + 75) * 1000L)
                    var activeTaskElapsedMs = 0L
                    var watchdogTriggered = false

                    val job = launch {
                        runSingleYouTubeCycle()
                    }
                    activeTaskJob = job

                    while (job.isActive && shouldKeepRunning()) {
                        delay(500L)
                        val cur = _state.value
                        if (!cur.isPausedForCaptcha && !cur.isPausedForLogin) {
                            activeTaskElapsedMs += 500L
                            val dynamicLimit = ((cur.watchTargetSeconds.coerceAtLeast(24) + 75) * 1000L)
                                .coerceAtLeast(watchdogBudgetMs)
                            if (activeTaskElapsedMs >= dynamicLimit) {
                                watchdogTriggered = true
                                job.cancel()
                                break
                            }
                        }
                    }

                    if (watchdogTriggered) {
                        statsRepository.appendLog("[Watchdog] Task exceeded limit — resetting YT Viewer & reloading...")
                        webViewManager.clearYtViewer()
                        webViewManager.selectTab(WebTab.YT_MAIN)
                        webViewManager.loadUrl(WebTab.YT_MAIN, AppConfig.SEO_FAST_YOUTUBE_URL)
                        delay(2_500L)
                    }
                } catch (c: CancellationException) {
                    if (stopRequested || !isActive) throw c
                    // Individual task cancelled by watchdog; continue loop cleanly
                } catch (t: Throwable) {
                    statsRepository.appendLog("[Engine] Recovered from error: ${t.message}")
                    webViewManager.clearYtViewer()
                    webViewManager.selectTab(WebTab.YT_MAIN)
                    delay(3_000L)
                }
            }

            if (_state.value.isRunning && !stopRequested) {
                stop("Subscription or timer ended.")
                onAutoStopped()
            }
        }
    }

    private suspend fun waitWhilePaused() {
        while ((_state.value.isPausedForCaptcha || _state.value.isPausedForLogin) && shouldKeepRunning()) {
            delay(500L)
        }
    }

    private suspend fun runSingleYouTubeCycle() {
        // STATE 1: Load https://seo-fast.ru/work_youtube on YT Main
        _state.update {
            it.copy(
                phaseLabel = "LOADING YT LIST",
                currentTaskTitle = "",
                watchElapsedSeconds = 0,
                watchTargetSeconds = 0
            )
        }
        webViewManager.selectTab(WebTab.YT_MAIN)
        val currentMainUrl = webViewManager.getTabUrl(WebTab.YT_MAIN)
        if (!currentMainUrl.contains("work_youtube", ignoreCase = true)) {
            webViewManager.loadUrl(WebTab.YT_MAIN, AppConfig.SEO_FAST_YOUTUBE_URL)
            delay(800L)
        }

        // Poll DOM every 500ms up to 7s (1..14) until document.readyState === 'complete' & task rows render
        var clickResult = JSONObject()
        for (attempt in 1..14) {
            waitWhilePaused()
            if (!shouldKeepRunning()) return
            val raw = webViewManager.evalJs(WebTab.YT_MAIN, SeoFastJsScripts.FIND_AND_CLICK_FIRST_YT_TASK_JS)
            val json = runCatching { JSONObject(raw) }.getOrNull()
            if (json != null) {
                clickResult = json
                val st = json.optString("status")
                if (st == "clicked" || (st == "login" && attempt >= 3)) break
            }
            delay(500L)
        }

        val rowCount = clickResult.optInt("rowCount", 0)
        statsRepository.appendLog("[SF DOM] Found $rowCount video rows")

        val balance = clickResult.optString("balance", "")
        if (balance.isNotBlank()) {
            statsRepository.updateScrapedBalance(balance)
        }

        when (clickResult.optString("status")) {
            "login" -> {
                _state.update {
                    it.copy(
                        isPausedForLogin = true,
                        phaseLabel = "LOGIN REQUIRED"
                    )
                }
                statsRepository.appendLog("[YT] Login required! Sign in via Live Web -> YT Main and tap Resume.")
                waitWhilePaused()
                return
            }
            "empty", "loading", "error", "" -> {
                val dbgUrl = clickResult.optString("debugUrl", currentMainUrl)
                val dbgText = clickResult.optString("debugText", "")
                statsRepository.appendLog("[SF DEBUG] url=$dbgUrl | text=\"$dbgText\"")
                _state.update { it.copy(phaseLabel = "COOLDOWN 45s") }
                statsRepository.appendLog("[YT] 0 tasks available, waiting 45s...")
                for (i in 1..45) {
                    waitWhilePaused()
                    if (!shouldKeepRunning()) return
                    delay(1_000L)
                }
                webViewManager.reload(WebTab.YT_MAIN, clearCacheFirst = true)
                delay(2_500L)
                return
            }
        }

        // STATE 2 succeeded: task link clicked once
        val taskSeconds = clickResult.optInt("seconds", 20).coerceIn(5, 300)
        val bufferSeconds = statsRepository.getWatchBufferSeconds()
        val targetWatchSeconds = taskSeconds + bufferSeconds
        val title = clickResult.optString("title", "YouTube Task")
        val titleClickX = clickResult.optDouble("x", 0.0).toFloat()
        val titleClickY = clickResult.optDouble("y", 0.0).toFloat()

        _state.update {
            it.copy(
                phaseLabel = "CLICKING CIRCLE",
                currentTaskTitle = title,
                watchElapsedSeconds = 0,
                watchTargetSeconds = targetWatchSeconds
            )
        }
        statsRepository.appendLog("[YT] Selected '$title' (${taskSeconds}s + ${bufferSeconds}s = ${targetWatchSeconds}s)")

        // Wait 500ms and check if 'кружоч' / 'circle' verification box appeared; if not, fire ONE native MotionEvent tap
        val seqBefore = webViewManager.ytViewerOpenedSeq.value
        delay(500L)
        if (!shouldKeepRunning()) return
        if (webViewManager.ytViewerOpenedSeq.value == seqBefore && titleClickX > 0f && titleClickY > 0f) {
            val boxCheckRaw = webViewManager.evalJs(WebTab.YT_MAIN, SeoFastJsScripts.CHECK_CIRCLE_BOX_APPEARED_JS)
            val boxAppeared = runCatching { JSONObject(boxCheckRaw).optBoolean("appeared", false) }.getOrDefault(false)
            if (!boxAppeared) {
                statsRepository.appendLog("[YT] Circle box not shown after JS click; firing native tap at ($titleClickX, $titleClickY)")
                webViewManager.nativeTap(WebTab.YT_MAIN, titleClickX, titleClickY)
                delay(300L)
            }
        }

        // STATE 3: Rapid 120ms polling for moving purple circle ('Кликните по кружочку...') up to 6s
        var circleDetected = false
        for (poll in 1..50) {
            waitWhilePaused()
            if (!shouldKeepRunning()) return
            if (webViewManager.ytViewerOpenedSeq.value > seqBefore) {
                circleDetected = true
                break
            }
            val cRaw = webViewManager.evalJs(
                WebTab.YT_MAIN,
                "${SeoFastJsScripts.DETECT_AND_CLICK_CIRCLE_JS}(true)"
            )
            val cJson = runCatching { JSONObject(cRaw) }.getOrNull()
            if (cJson?.optBoolean("found", false) == true) {
                circleDetected = true
                statsRepository.appendLog("[YT] Purple circle clicked synchronously!")
                // Wait 250ms for Tab 2 window to open before native MotionEvent tap fallback
                var opened = false
                for (w in 1..3) {
                    delay(85L)
                    if (webViewManager.ytViewerOpenedSeq.value > seqBefore) {
                        opened = true
                        break
                    }
                }
                if (!opened) {
                    // Up to 5 native MotionEvent tap retries tracking the moving circle
                    for (tapAttempt in 1..5) {
                        if (!shouldKeepRunning() || webViewManager.ytViewerOpenedSeq.value > seqBefore) break
                        val freshRaw = webViewManager.evalJs(
                            WebTab.YT_MAIN,
                            "${SeoFastJsScripts.DETECT_AND_CLICK_CIRCLE_JS}(false)"
                        )
                        val freshJson = runCatching { JSONObject(freshRaw) }.getOrNull()
                        if (freshJson?.optBoolean("found", false) == true) {
                            val cx = freshJson.optDouble("cx", 0.0).toFloat()
                            val cy = freshJson.optDouble("cy", 0.0).toFloat()
                            if (cx > 0f && cy > 0f) {
                                statsRepository.appendLog("[YT] Native tap #$tapAttempt on circle ($cx, $cy)")
                                webViewManager.nativeTap(WebTab.YT_MAIN, cx, cy)
                            }
                        }
                        for (w in 1..4) {
                            delay(85L)
                            if (webViewManager.ytViewerOpenedSeq.value > seqBefore) break
                        }
                    }
                }
                break
            }
            delay(120L)
        }

        // Wait up to 2s for Tab 2 window creation if still opening
        if (circleDetected && webViewManager.ytViewerOpenedSeq.value == seqBefore) {
            for (w in 1..8) {
                delay(250L)
                if (webViewManager.ytViewerOpenedSeq.value > seqBefore) break
            }
        }

        if (webViewManager.ytViewerOpenedSeq.value == seqBefore) {
            statsRepository.appendLog("[YT] Circle/Tab 2 did not open; reloading YT Main.")
            webViewManager.loadUrl(WebTab.YT_MAIN, AppConfig.SEO_FAST_YOUTUBE_URL)
            delay(2_000L)
            return
        }

        // STATE 4 & STATE 5 wrapped in try/finally so Tab 1 is ALWAYS restored cleanly
        var confirmed = false
        var requestError = false
        try {
            _state.update { it.copy(phaseLabel = "PLAYING VIDEO") }
            webViewManager.selectTab(WebTab.YT_VIEWER)

            for (w in 1..20) {
                if (!webViewManager.ytViewerLoading.value) break
                delay(250L)
            }
            delay(1_200L)

            suspend fun tryTapPlayInViewer(): Boolean {
                val playRaw = webViewManager.evalJs(WebTab.YT_VIEWER, SeoFastJsScripts.PLAY_VIDEO_OR_LOCATE_IFRAME_JS)
                val playJson = runCatching { JSONObject(playRaw) }.getOrNull()
                val pStatus = playJson?.optString("status").orEmpty()
                if (pStatus == "playing" || pStatus == "played_video") {
                    statsRepository.appendLog("[Viewer] Video playback active ($pStatus).")
                    return true
                } else if (pStatus == "tap_iframe") {
                    val cx = (playJson?.optDouble("cx", 0.0) ?: 0.0).toFloat()
                    val cy = (playJson?.optDouble("cy", 0.0) ?: 0.0).toFloat()
                    if (cx > 0f && cy > 0f) {
                        webViewManager.nativeTap(WebTab.YT_VIEWER, cx, cy)
                        statsRepository.appendLog("[Viewer] Native tapped YouTube player ($cx, $cy).")
                        return true
                    }
                }
                return false
            }

            for (attempt in 1..3) {
                waitWhilePaused()
                if (!shouldKeepRunning()) return
                if (tryTapPlayInViewer()) break
                delay(800L)
            }

            // 1-second Kotlin Coroutine ticker + 1s Ad Skipper + verify top bar countdown actually started
            var elapsed = 0
            var playRetryCount = 0
            var topNextReady = false
            while (elapsed < targetWatchSeconds && shouldKeepRunning()) {
                waitWhilePaused()
                if (!shouldKeepRunning()) return
                delay(1_000L)
                if (_state.value.isPausedForCaptcha || _state.value.isPausedForLogin) continue
                elapsed++
                _state.update { it.copy(watchElapsedSeconds = elapsed) }

                // 1s Ad Skipper + Page Visibility spoof
                webViewManager.evalJs(WebTab.YT_VIEWER, SeoFastJsScripts.PAGE_VISIBILITY_SPOOF_JS)
                val skipRaw = webViewManager.evalJs(WebTab.YT_VIEWER, SeoFastJsScripts.AD_SKIPPER_JS)
                val skipJson = runCatching { JSONObject(skipRaw) }.getOrNull()
                if (skipJson?.optBoolean("skipped", false) == true) {
                    val sx = skipJson.optDouble("cx", 0.0).toFloat()
                    val sy = skipJson.optDouble("cy", 0.0).toFloat()
                    if (sx > 0f && sy > 0f) {
                        webViewManager.nativeTap(WebTab.YT_VIEWER, sx, sy)
                    }
                    statsRepository.appendLog("[Viewer] Skipped YouTube ad!")
                }

                // Every 3s check Tab 2 top bar ('Запустите видео' vs countdown vs 'Смотреть следующее видео' vs 'Ошибка запроса')
                if (elapsed % 3 == 0) {
                    val topRaw = webViewManager.evalJs(WebTab.YT_VIEWER, SeoFastJsScripts.CHECK_VIEWER_TOP_BAR_STATUS_JS)
                    val topJson = runCatching { JSONObject(topRaw) }.getOrNull()
                    if (topJson != null) {
                        if (topJson.optBoolean("errorShown", false)) {
                            requestError = true
                            statsRepository.appendLog("[Viewer] Top bar showed 'Ошибка запроса'; returning cleanly.")
                            break
                        }
                        if (topJson.optBoolean("nextVideoReady", false)) {
                            topNextReady = true
                            break
                        }
                        if (topJson.optBoolean("needsPlay", false) && playRetryCount < 3) {
                            playRetryCount++
                            statsRepository.appendLog("[Viewer] Still shows 'Запустите видео'; re-tapping play (#$playRetryCount)")
                            tryTapPlayInViewer()
                        }
                    }
                }
            }

            if (!shouldKeepRunning()) return

            // If top-left countdown is still > 0, wait up to 15s for it to finish before State 5
            if (!requestError && !topNextReady) {
                for (extra in 1..30) {
                    waitWhilePaused()
                    if (!shouldKeepRunning()) return
                    val topRaw = webViewManager.evalJs(WebTab.YT_VIEWER, SeoFastJsScripts.CHECK_VIEWER_TOP_BAR_STATUS_JS)
                    val topJson = runCatching { JSONObject(topRaw) }.getOrNull()
                    if (topJson?.optBoolean("errorShown", false) == true) {
                        requestError = true
                        statsRepository.appendLog("[Viewer] Top bar showed 'Ошибка запроса'; returning cleanly.")
                        break
                    }
                    if (topJson?.optBoolean("nextVideoReady", false) == true) {
                        break
                    }
                    val rem = topJson?.optInt("remainingSec", -1) ?: -1
                    if (rem <= 0) break
                    delay(500L)
                }
            }

            if (!requestError) {
                // STATE 5: Click Top Verification Bar ('Смотреть следующее видео') ONCE ONLY
                _state.update { it.copy(phaseLabel = "CONFIRMING") }
                for (waitStep in 1..20) {
                    waitWhilePaused()
                    if (!shouldKeepRunning()) return
                    val confRaw = webViewManager.evalJs(WebTab.YT_VIEWER, SeoFastJsScripts.CLICK_TOP_NEXT_VIDEO_BAR_JS)
                    val confJson = runCatching { JSONObject(confRaw) }.getOrNull()
                    if (confJson?.optBoolean("errorShown", false) == true) {
                        requestError = true
                        statsRepository.appendLog("[Viewer] Top bar showed 'Ошибка запроса'; returning cleanly.")
                        break
                    }
                    if (confJson?.optBoolean("clicked", false) == true) {
                        confirmed = true
                        statsRepository.appendLog("[Viewer] Clicked 'Смотреть следующее видео' ONCE.")
                        break
                    }
                    delay(500L)
                }

                if (confirmed) {
                    delay(1_800L)
                    val postRaw = webViewManager.evalJs(WebTab.YT_VIEWER, SeoFastJsScripts.CHECK_VIEWER_TOP_BAR_STATUS_JS)
                    val postErr = runCatching { JSONObject(postRaw).optBoolean("errorShown", false) }.getOrDefault(false)
                    if (postErr) {
                        requestError = true
                        statsRepository.appendLog("[Viewer] 'Ошибка запроса' appeared after confirmation; skipping credit.")
                    }
                }
            }
        } finally {
            webViewManager.selectTab(WebTab.YT_MAIN)
            webViewManager.clearYtViewer()
        }

        if (!shouldKeepRunning()) return

        val afterRaw = webViewManager.evalJs(WebTab.YT_MAIN, SeoFastJsScripts.SCRAPE_BALANCE_JS)
        if (confirmed && !requestError) {
            statsRepository.recordYoutubeCompleted(afterRaw.ifBlank { null })
            statsRepository.appendLog("[YT] Task credited! Refreshing seo-fast.ru/work_youtube...")
        } else {
            statsRepository.updateScrapedBalance(afterRaw.ifBlank { null })
            statsRepository.appendLog("[YT] Returning & refreshing seo-fast.ru/work_youtube...")
        }

        webViewManager.reload(WebTab.YT_MAIN, clearCacheFirst = false)
        for (r in 1..20) {
            if (!webViewManager.ytMainLoading.value) break
            delay(250L)
        }
        delay(1_500L)
    }
}
