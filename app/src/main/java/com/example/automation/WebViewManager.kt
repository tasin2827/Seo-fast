package com.example.automation

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.example.core.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

enum class WebTab(val label: String) {
    YT_MAIN("YT Main"),
    YT_VIEWER("YT Viewer"),
    SURF_MAIN("Surf Main"),
    SURF_VIEWER("Surf Viewer")
}

class WebViewManager(appContext: Context) {

    companion object {
        private const val TAG = "WebViewManager"
    }

    private val mutableContext = MutableContextWrapper(appContext.applicationContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastViewportWidthPx: Int = 1080
    @Volatile
    private var lastViewportHeightPx: Int = 1920
    @Volatile
    var allowContainerTouches: Boolean = true

    val containerFrame: FrameLayout = object : FrameLayout(mutableContext) {
        override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean {
            return !allowContainerTouches
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent?): Boolean {
            return false
        }
    }.apply {
        setBackgroundColor(Color.parseColor("#050E0D"))
    }

    private val _selectedTab = MutableStateFlow(WebTab.YT_MAIN)
    val selectedTab: StateFlow<WebTab> = _selectedTab.asStateFlow()

    private val _currentUrl = MutableStateFlow(AppConfig.SEO_FAST_YOUTUBE_URL)
    val currentUrl: StateFlow<String> = _currentUrl.asStateFlow()

    private val _ytViewerOpenedSeq = MutableStateFlow(0L)
    val ytViewerOpenedSeq: StateFlow<Long> = _ytViewerOpenedSeq.asStateFlow()

    private val _ytViewerLoading = MutableStateFlow(false)
    val ytViewerLoading: StateFlow<Boolean> = _ytViewerLoading.asStateFlow()

    private val _ytMainLoading = MutableStateFlow(false)
    val ytMainLoading: StateFlow<Boolean> = _ytMainLoading.asStateFlow()

    private val lastPageFinishSeq = AtomicLong(0L)

    @Volatile
    private var ytMainWebView: WebView
    @Volatile
    private var ytViewerWebView: WebView
    @Volatile
    private var surfMainWebView: WebView
    @Volatile
    private var surfViewerWebView: WebView

    private var overlayAttached = false
    private var overlayView: FrameLayout? = null
    private var windowManager: WindowManager? = null
    private var lastActivityHost: ViewGroup? = null

    private var onRenderCrashCallback: ((WebTab) -> Unit)? = null

    init {
        CookieManager.getInstance().setAcceptCookie(true)
        ytMainWebView = createYtMainWebView()
        ytViewerWebView = createYtViewerWebView()
        surfMainWebView = createSurfMainWebView()
        surfViewerWebView = createSurfViewerWebView()

        mountAllInContainer()
        applyTabVisibility(WebTab.YT_MAIN)

        ytMainWebView.loadUrl(AppConfig.SEO_FAST_YOUTUBE_URL)
        surfMainWebView.loadUrl(AppConfig.SEO_FAST_SURF_URL)
    }

    fun setOnRenderCrashListener(listener: (WebTab) -> Unit) {
        onRenderCrashCallback = listener
    }

    private fun mountAllInContainer() {
        containerFrame.removeAllViews()
        val lp = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        containerFrame.addView(surfViewerWebView, lp)
        containerFrame.addView(surfMainWebView, lp)
        containerFrame.addView(ytViewerWebView, lp)
        containerFrame.addView(ytMainWebView, lp)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureCommonSettings(wv: WebView, multiWindow: Boolean) {
        wv.setBackgroundColor(Color.parseColor("#050E0D"))
        val settings = wv.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        @Suppress("DEPRECATION")
        settings.databaseEnabled = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        settings.mediaPlaybackRequiresUserGesture = false
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.allowFileAccess = false
        settings.allowContentAccess = true
        settings.setSupportMultipleWindows(multiWindow)
        settings.javaScriptCanOpenWindowsAutomatically = multiWindow

        // Strip '; wv' marker so YouTube & seo-fast treat it as standard Chrome Mobile
        val defaultUa = settings.userAgentString.orEmpty()
        settings.userAgentString = defaultUa.replace("; wv", "").replace("wv)", ")")

        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
    }

    private fun createYtMainWebView(): WebView {
        val wv = WebView(mutableContext)
        configureCommonSettings(wv, multiWindow = true)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                _ytMainLoading.value = true
                if (_selectedTab.value == WebTab.YT_MAIN && !url.isNullOrBlank()) {
                    _currentUrl.value = url
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                _ytMainLoading.value = false
                if (_selectedTab.value == WebTab.YT_MAIN && !url.isNullOrBlank()) {
                    _currentUrl.value = url
                }
                lastPageFinishSeq.incrementAndGet()
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return handleCustomSchemeRedirect(view, url)
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                Log.e(TAG, "YT Main render process gone! Recreating...")
                mainHandler.post {
                    recreateWebView(WebTab.YT_MAIN)
                    onRenderCrashCallback?.invoke(WebTab.YT_MAIN)
                }
                return true
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val freshViewer = createYtViewerWebView()
                val oldViewer = ytViewerWebView
                ytViewerWebView = freshViewer

                val lp = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                containerFrame.addView(freshViewer, lp)
                // Remove old viewer cleanly (preserving window lifecycle cleanly)
                containerFrame.removeView(oldViewer)
                oldViewer.post {
                    runCatching {
                        oldViewer.stopLoading()
                        oldViewer.loadUrl("about:blank")
                        oldViewer.destroy()
                    }
                }

                _ytViewerLoading.value = true
                _ytViewerOpenedSeq.value = _ytViewerOpenedSeq.value + 1L
                applyTabVisibility(_selectedTab.value)

                transport.webView = freshViewer
                resultMsg.sendToTarget()
                return true
            }
        }
        return wv
    }

    private fun createYtViewerWebView(): WebView {
        val wv = WebView(mutableContext)
        configureCommonSettings(wv, multiWindow = false)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                _ytViewerLoading.value = true
                if (_selectedTab.value == WebTab.YT_VIEWER && !url.isNullOrBlank()) {
                    _currentUrl.value = url
                }
                view?.evaluateJavascript(SeoFastJsScripts.PAGE_VISIBILITY_SPOOF_JS, null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                _ytViewerLoading.value = false
                if (_selectedTab.value == WebTab.YT_VIEWER && !url.isNullOrBlank()) {
                    _currentUrl.value = url
                }
                view?.evaluateJavascript(SeoFastJsScripts.PAGE_VISIBILITY_SPOOF_JS, null)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return handleCustomSchemeRedirect(view, url)
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                Log.e(TAG, "YT Viewer render process gone! Recreating...")
                mainHandler.post {
                    recreateWebView(WebTab.YT_VIEWER)
                    onRenderCrashCallback?.invoke(WebTab.YT_VIEWER)
                }
                return true
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                Log.d(TAG, "YT Viewer window closed by page script.")
            }
        }
        return wv
    }

    private fun createSurfMainWebView(): WebView {
        val wv = WebView(mutableContext)
        configureCommonSettings(wv, multiWindow = true)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                if (_selectedTab.value == WebTab.SURF_MAIN && !url.isNullOrBlank()) {
                    _currentUrl.value = url
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return handleCustomSchemeRedirect(view, url)
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                mainHandler.post { recreateWebView(WebTab.SURF_MAIN) }
                return true
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val freshSurfViewer = createSurfViewerWebView()
                val old = surfViewerWebView
                surfViewerWebView = freshSurfViewer
                containerFrame.addView(
                    freshSurfViewer,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                containerFrame.removeView(old)
                old.post { runCatching { old.destroy() } }
                applyTabVisibility(_selectedTab.value)
                transport.webView = freshSurfViewer
                resultMsg.sendToTarget()
                return true
            }
        }
        return wv
    }

    private fun createSurfViewerWebView(): WebView {
        val wv = WebView(mutableContext)
        configureCommonSettings(wv, multiWindow = false)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                if (_selectedTab.value == WebTab.SURF_VIEWER && !url.isNullOrBlank()) {
                    _currentUrl.value = url
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return handleCustomSchemeRedirect(view, url)
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                mainHandler.post { recreateWebView(WebTab.SURF_VIEWER) }
                return true
            }
        }
        return wv
    }

    private fun handleCustomSchemeRedirect(view: WebView?, rawUrl: String): Boolean {
        val lower = rawUrl.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower == "about:blank") {
            return false
        }
        if (lower.startsWith("intent://")) {
            val fallbackMarker = "S.browser_fallback_url="
            val idx = rawUrl.indexOf(fallbackMarker)
            if (idx >= 0) {
                val encoded = rawUrl.substring(idx + fallbackMarker.length).substringBefore(";")
                val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
                if (!decoded.isNullOrBlank() && (decoded.startsWith("http://") || decoded.startsWith("https://"))) {
                    view?.loadUrl(decoded)
                    return true
                }
            }
            val uri = runCatching { Uri.parse(rawUrl) }.getOrNull()
            val path = uri?.path
            if (rawUrl.contains("youtube", ignoreCase = true) && !path.isNullOrBlank()) {
                view?.loadUrl("https://www.youtube.com$path")
                return true
            }
            return true
        }
        if (lower.startsWith("vnd.youtube:")) {
            val videoId = rawUrl.removePrefix("vnd.youtube:").substringBefore("?").trim('/')
            if (videoId.isNotBlank()) {
                view?.loadUrl("https://www.youtube.com/watch?v=$videoId")
            }
            return true
        }
        return true
    }

    private fun recreateWebView(tab: WebTab) {
        val lp = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        when (tab) {
            WebTab.YT_MAIN -> {
                val old = ytMainWebView
                val fresh = createYtMainWebView()
                ytMainWebView = fresh
                containerFrame.addView(fresh, lp)
                containerFrame.removeView(old)
                runCatching { old.destroy() }
                fresh.loadUrl(AppConfig.SEO_FAST_YOUTUBE_URL)
            }
            WebTab.YT_VIEWER -> {
                val old = ytViewerWebView
                val fresh = createYtViewerWebView()
                ytViewerWebView = fresh
                containerFrame.addView(fresh, lp)
                containerFrame.removeView(old)
                runCatching { old.destroy() }
            }
            WebTab.SURF_MAIN -> {
                val old = surfMainWebView
                val fresh = createSurfMainWebView()
                surfMainWebView = fresh
                containerFrame.addView(fresh, lp)
                containerFrame.removeView(old)
                runCatching { old.destroy() }
                fresh.loadUrl(AppConfig.SEO_FAST_SURF_URL)
            }
            WebTab.SURF_VIEWER -> {
                val old = surfViewerWebView
                val fresh = createSurfViewerWebView()
                surfViewerWebView = fresh
                containerFrame.addView(fresh, lp)
                containerFrame.removeView(old)
                runCatching { old.destroy() }
            }
        }
        applyTabVisibility(_selectedTab.value)
    }

    fun getWebView(tab: WebTab): WebView {
        return when (tab) {
            WebTab.YT_MAIN -> ytMainWebView
            WebTab.YT_VIEWER -> ytViewerWebView
            WebTab.SURF_MAIN -> surfMainWebView
            WebTab.SURF_VIEWER -> surfViewerWebView
        }
    }

    suspend fun getTabUrl(tab: WebTab): String = withContext(Dispatchers.Main) {
        getWebView(tab).url.orEmpty()
    }

    fun selectTab(tab: WebTab) {
        mainHandler.post {
            _selectedTab.value = tab
            applyTabVisibility(tab)
            _currentUrl.value = getWebView(tab).url ?: when (tab) {
                WebTab.YT_MAIN -> AppConfig.SEO_FAST_YOUTUBE_URL
                WebTab.SURF_MAIN -> AppConfig.SEO_FAST_SURF_URL
                else -> "about:blank"
            }
        }
    }

    private fun applyTabVisibility(activeTab: WebTab) {
        val activeWv = getWebView(activeTab)
        WebTab.entries.forEach { tab ->
            val wv = getWebView(tab)
            val isSel = tab == activeTab
            wv.alpha = if (isSel) 1f else 0.001f
            wv.isFocusable = isSel
            wv.isFocusableInTouchMode = isSel
        }
        containerFrame.bringChildToFront(activeWv)
        containerFrame.requestLayout()
    }

    fun loadUrl(tab: WebTab, url: String) {
        mainHandler.post {
            val normalized = if (!url.startsWith("http://") && !url.startsWith("https://") && url != "about:blank") {
                "https://$url"
            } else {
                url
            }
            getWebView(tab).loadUrl(normalized)
        }
    }

    fun reload(tab: WebTab, clearCacheFirst: Boolean = false) {
        mainHandler.post {
            val wv = getWebView(tab)
            if (clearCacheFirst) {
                wv.clearCache(false)
            }
            wv.reload()
        }
    }

    fun goBack(tab: WebTab) {
        mainHandler.post {
            val wv = getWebView(tab)
            if (wv.canGoBack()) wv.goBack()
        }
    }

    fun clearYtViewer() {
        mainHandler.post {
            runCatching {
                ytViewerWebView.stopLoading()
                ytViewerWebView.loadUrl("about:blank")
                _ytViewerLoading.value = false
            }
        }
    }

    fun keepAliveTick() {
        mainHandler.post {
            runCatching {
                ytMainWebView.onResume()
                ytMainWebView.resumeTimers()
                ytViewerWebView.onResume()
                ytViewerWebView.resumeTimers()
            }
        }
    }

    suspend fun evalJs(tab: WebTab, script: String): String = withContext(Dispatchers.Main) {
        withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine { cont ->
                val wv = getWebView(tab)
                wv.evaluateJavascript(script) { raw ->
                    val cleaned = decodeJsJsonResult(raw)
                    if (cont.isActive) cont.resume(cleaned)
                }
            }
        }.orEmpty()
    }

    private fun decodeJsJsonResult(raw: String?): String {
        if (raw == null || raw == "null") return ""
        return if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length >= 2) {
            runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull()
                ?: raw.substring(1, raw.length - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
                    .replace("\\n", "\n")
                    .replace("\\r", "\r")
                    .replace("\\t", "\t")
        } else {
            raw
        }
    }

    suspend fun nativeTap(tab: WebTab, cssX: Float, cssY: Float) = withContext(Dispatchers.Main) {
        val wv = getWebView(tab)
        if (wv.width <= 1 || wv.height <= 1) return@withContext
        @Suppress("DEPRECATION")
        val scale = wv.scale.takeIf { it > 0.1f } ?: wv.resources.displayMetrics.density
        val pxX = (cssX * scale).coerceIn(1f, (wv.width - 1).coerceAtLeast(2).toFloat())
        val pxY = (cssY * scale).coerceIn(1f, (wv.height - 1).coerceAtLeast(2).toFloat())

        val downTime = SystemClock.uptimeMillis()
        val downEvent = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, pxX, pxY, 0)
        wv.dispatchTouchEvent(downEvent)
        downEvent.recycle()

        delay(40L)
        val upTime = SystemClock.uptimeMillis()
        val upEvent = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, pxX, pxY, 0)
        wv.dispatchTouchEvent(upEvent)
        upEvent.recycle()
    }

    fun updateContextForActivity(activityContext: Context) {
        mainHandler.post {
            mutableContext.baseContext = activityContext
        }
    }

    fun resetContextToApplication(appContext: Context) {
        mainHandler.post {
            mutableContext.baseContext = appContext.applicationContext
        }
    }

    fun updateViewportSize(widthPx: Int, heightPx: Int) {
        if (widthPx > 200 && heightPx > 200) {
            lastViewportWidthPx = widthPx
            lastViewportHeightPx = heightPx
        }
    }

    fun attachToActivityHost(hostParent: ViewGroup) {
        mainHandler.post {
            lastActivityHost = hostParent
            detachOverlayIfPresent(reattachToHost = false)
            val currentParent = containerFrame.parent as? ViewGroup
            if (currentParent != hostParent) {
                currentParent?.removeView(containerFrame)
                hostParent.addView(
                    containerFrame,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
        }
    }

    fun attachTo1pxOverlay(appContext: Context) {
        if (!Settings.canDrawOverlays(appContext)) return
        mainHandler.post {
            if (overlayAttached) return@post
            try {
                val dm = appContext.resources.displayMetrics
                val targetW = lastViewportWidthPx.coerceAtLeast(dm.widthPixels.coerceAtLeast(720))
                val targetH = lastViewportHeightPx.coerceAtLeast((dm.heightPixels * 0.78f).toInt().coerceAtLeast(1080))
                allowContainerTouches = false

                val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                windowManager = wm
                val host = FrameLayout(appContext.applicationContext).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    clipChildren = true
                }
                (containerFrame.parent as? ViewGroup)?.removeView(containerFrame)
                host.addView(
                    containerFrame,
                    ViewGroup.LayoutParams(targetW, targetH)
                )

                val params = WindowManager.LayoutParams(
                    1,
                    1,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 0
                    y = 0
                }
                wm.addView(host, params)
                overlayView = host
                overlayAttached = true
                keepAliveTick()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to attach 1px overlay: ${t.message}")
            }
        }
    }

    fun detachOverlayIfPresent(reattachToHost: Boolean = true) {
        mainHandler.post {
            if (overlayAttached) {
                try {
                    overlayView?.let { ov ->
                        ov.removeView(containerFrame)
                        windowManager?.removeViewImmediate(ov)
                    }
                } catch (_: Throwable) {
                } finally {
                    overlayView = null
                    overlayAttached = false
                }
            }
            if (reattachToHost) {
                val host = lastActivityHost
                if (host != null && host.isAttachedToWindow && containerFrame.parent !== host) {
                    (containerFrame.parent as? ViewGroup)?.removeView(containerFrame)
                    host.addView(
                        containerFrame,
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            }
        }
    }

    fun destroyAll() {
        mainHandler.post {
            detachOverlayIfPresent()
            (containerFrame.parent as? ViewGroup)?.removeView(containerFrame)
            containerFrame.removeAllViews()
            runCatching { ytMainWebView.destroy() }
            runCatching { ytViewerWebView.destroy() }
            runCatching { surfMainWebView.destroy() }
            runCatching { surfViewerWebView.destroy() }
        }
    }
}
