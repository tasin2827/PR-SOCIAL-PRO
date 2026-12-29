package com.example.automation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.io.ByteArrayInputStream
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.example.config.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

class WebViewManager(
    private val context: Context,
    private val autoLoadInitialUrl: Boolean = true,
    private val customUserAgentProvider: (() -> String)? = null,
    private val keepAwakeProvider: (() -> Boolean)? = null,
    private val onLogCallback: ((String, Boolean) -> Unit)? = null
) {

    companion object {
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private const val VISIBILITY_KEEP_ALIVE_JS = """
            (function() {
                try {
                    if (!window.__prStealthPatched) {
                        window.__prStealthPatched = true;
                        try {
                            Object.defineProperty(navigator, 'webdriver', { configurable: true, get: function() { return undefined; } });
                        } catch (e) {}
                        try {
                            Object.defineProperty(navigator, 'maxTouchPoints', { configurable: true, get: function() { return 5; } });
                        } catch (e) {}
                        try {
                            Object.defineProperty(navigator, 'languages', { configurable: true, get: function() { return ['en-US', 'en']; } });
                        } catch (e) {}
                        try {
                            if (!window.chrome) {
                                window.chrome = { runtime: {}, app: { isInstalled: false }, webstore: {} };
                            } else {
                                window.chrome.runtime = window.chrome.runtime || {};
                                window.chrome.app = window.chrome.app || { isInstalled: false };
                                window.chrome.webstore = window.chrome.webstore || {};
                            }
                        } catch (e) {}
                        try {
                            if (!navigator.hardwareConcurrency || navigator.hardwareConcurrency < 4) {
                                Object.defineProperty(navigator, 'hardwareConcurrency', { configurable: true, get: function() { return 8; } });
                            }
                        } catch (e) {}
                        try {
                            if (!navigator.deviceMemory || navigator.deviceMemory < 4) {
                                Object.defineProperty(navigator, 'deviceMemory', { configurable: true, get: function() { return 4; } });
                            }
                        } catch (e) {}
                        try {
                            if (navigator.permissions && typeof navigator.permissions.query === 'function') {
                                var origQuery = navigator.permissions.query.bind(navigator.permissions);
                                navigator.permissions.query = function(desc) {
                                    if (desc && desc.name === 'notifications') {
                                        var perm = (typeof Notification !== 'undefined' && Notification.permission) ? Notification.permission : 'prompt';
                                        return Promise.resolve({ state: perm, onchange: null });
                                    }
                                    return origQuery(desc);
                                };
                            }
                        } catch (e) {}
                    }
                    if (!window.__prVisibilityPatched) {
                        window.__prVisibilityPatched = true;
                        Object.defineProperty(document, 'hidden', { configurable: true, get: function() { return false; } });
                        Object.defineProperty(document, 'webkitHidden', { configurable: true, get: function() { return false; } });
                        Object.defineProperty(document, 'visibilityState', { configurable: true, get: function() { return 'visible'; } });
                        document.hasFocus = function() { return true; };
                        document.addEventListener('visibilitychange', function(e) {
                            e.stopImmediatePropagation();
                        }, true);
                        document.addEventListener('webkitvisibilitychange', function(e) {
                            e.stopImmediatePropagation();
                        }, true);
                        window.addEventListener('pagehide', function(e) {
                            e.stopImmediatePropagation();
                        }, true);
                    }
                } catch (e) {}
            })();
        """

        private const val VIEWPORT_RESYNC_JS = """
            (function() {
                try {
                    window.dispatchEvent(new Event('resize'));
                    if (window.visualViewport && typeof window.visualViewport.dispatchEvent === 'function') {
                        window.visualViewport.dispatchEvent(new Event('resize'));
                    }
                    var sx = window.scrollX || window.pageXOffset || 0;
                    var sy = window.scrollY || window.pageYOffset || 0;
                    window.scrollTo(sx, sy);
                    var docEl = document.documentElement;
                    if (docEl && docEl.style) {
                        var prevTransform = docEl.style.transform;
                        docEl.style.transform = 'translateZ(0)';
                        void docEl.offsetHeight;
                        docEl.style.transform = prevTransform;
                    }
                } catch (e) {}
            })();
        """

        private fun isMetaOrInstagramUrl(url: String?): Boolean {
            val u = url?.lowercase() ?: return false
            return u.contains("instagram.com") ||
                u.contains("instagr.am") ||
                u.contains("facebook.com") ||
                u.contains("fb.com") ||
                u.contains("meta.com") ||
                u.contains("cdninstagram.com") ||
                u.contains("fbcdn.net") ||
                u.contains("accountscenter") ||
                u.contains("/accounts/login") ||
                u.contains("/accounts/emailsignup") ||
                u.contains("/accounts/onetap") ||
                u.contains("/accounts/password") ||
                u.contains("/challenge") ||
                u.contains("/two_factor") ||
                u.contains("/consent")
        }

        private fun resolveMatchedChromeUserAgent(context: Context): String {
            return try {
                val rawUa = WebSettings.getDefaultUserAgent(context)
                if (rawUa.isBlank()) {
                    MOBILE_UA
                } else {
                    val pkg = context.packageName.orEmpty()
                    val cleaned = rawUa
                        .replace("; wv)", ")")
                        .replace("; wv;", ";")
                        .replace("; wv", "")
                        .replace(Regex("""Version/\d+\.\d+(?:\.\d+)*\s+"""), "")
                        .let { if (pkg.isNotBlank()) it.replace(pkg, "") else it }
                        .replace(Regex("""\s{2,}"""), " ")
                        .trim()
                    if (cleaned.contains("; wv", ignoreCase = true) || cleaned.contains("Version/4.0")) {
                        MOBILE_UA
                    } else {
                        cleaned
                    }
                }
            } catch (_: Exception) {
                MOBILE_UA
            }
        }
    }

    val activeLiveWebTab = MutableStateFlow(0) // 0 = PR Social Main, 1 = IG Viewer

    private val _isIgViewerOpen = MutableStateFlow(false)
    val isIgViewerOpen: StateFlow<Boolean> = _isIgViewerOpen.asStateFlow()

    private val _viewerVersion = MutableStateFlow(0)
    val viewerVersion: StateFlow<Int> = _viewerVersion.asStateFlow()

    private val _mainPageUrl = MutableStateFlow(AppConfig.TARGET_URL)
    val mainPageUrl: StateFlow<String> = _mainPageUrl.asStateFlow()

    private val _viewerPageUrl = MutableStateFlow("about:blank")
    val viewerPageUrl: StateFlow<String> = _viewerPageUrl.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastTapX: Float = -1f
    @Volatile
    private var lastTapY: Float = -1f
    @Volatile
    private var isLowMemoryAutomationMode: Boolean = false
    @Volatile
    private var isMainInBackground: Boolean = false
    @Volatile
    private var isManualIgLoginActive: Boolean = false
    @Volatile
    private var lastGcAtMs: Long = 0L
    @Volatile
    private var isViewerFreshUnnavigated: Boolean = true

    var mainWebView: WebView = createConfiguredWebView(isMainTab = true)
        private set
    var viewerWebView: WebView = createConfiguredWebView(isMainTab = false)
        private set

    private fun resolvedUserAgent(): String =
        customUserAgentProvider?.invoke()?.takeIf { it.isNotBlank() }
            ?: resolveMatchedChromeUserAgent(context)

    private fun shouldKeepAwake(): Boolean =
        keepAwakeProvider?.invoke()
            ?: (com.example.service.AutomationForegroundService.isServiceRunning ||
                com.example.service.AutomationForegroundService.isPersistedRunning(context))

    private fun emitLog(message: String, isError: Boolean = false) {
        if (onLogCallback != null) {
            onLogCallback.invoke(message, isError)
        } else {
            runCatching {
                com.example.stats.StatsRepository.getInstance(context).appendLog(message, isError = isError)
            }
        }
    }

    fun applyUserAgent(userAgent: String) {
        val clean = userAgent.trim().ifBlank { resolveMatchedChromeUserAgent(context) }
        runOnMain {
            runCatching { mainWebView.settings.userAgentString = clean }
            runCatching { viewerWebView.settings.userAgentString = clean }
        }
    }

    fun loadInitialTargetIfBlank() {
        runOnMain {
            val current = mainWebView.url.orEmpty()
            if (current.isBlank() || current == "about:blank") {
                mainWebView.loadUrl(AppConfig.TARGET_URL)
            }
        }
    }

    init {
        if (autoLoadInitialUrl) {
            mainWebView.loadUrl(AppConfig.TARGET_URL)
        } else {
            mainWebView.loadUrl("about:blank")
        }
        // Keep viewerWebView strictly un-navigated until a task or manual IG login loads it
        isViewerFreshUnnavigated = true
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    private inner class KeepAliveWebView(ctx: Context) : WebView(ctx) {
        private var resizeSyncRunnable: Runnable? = null

        override fun onWindowVisibilityChanged(visibility: Int) {
            val keepAwake = shouldKeepAwake()
            super.onWindowVisibilityChanged(if (keepAwake) View.VISIBLE else visibility)
        }

        override fun onVisibilityChanged(changedView: View, visibility: Int) {
            val keepAwake = shouldKeepAwake()
            if (keepAwake && changedView === this) {
                super.onVisibilityChanged(changedView, View.VISIBLE)
            } else {
                super.onVisibilityChanged(changedView, visibility)
            }
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0 && (w != oldw || h != oldh)) {
                resizeSyncRunnable?.let { mainHandler.removeCallbacks(it) }
                val r = Runnable {
                    runCatching {
                        if (alpha >= 0.99f && visibility == View.VISIBLE) {
                            val currentUrl = url
                            if (!currentUrl.isNullOrBlank() && currentUrl != "about:blank" && !isMetaOrInstagramUrl(currentUrl)) {
                                evaluateJavascript(VIEWPORT_RESYNC_JS, null)
                            }
                            invalidate()
                            postInvalidateOnAnimation()
                        }
                    }
                }
                resizeSyncRunnable = r
                mainHandler.postDelayed(r, 120L)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(isMainTab: Boolean): WebView {
        return KeepAliveWebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.WHITE)
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = true

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                // Match exact device Chromium version so User-Agent aligns with Sec-CH-UA client hints
                userAgentString = resolvedUserAgent()
                useWideViewPort = true
                loadWithOverviewMode = true
                val blockViewerMediaFromStart = !isMainTab && isLowMemoryAutomationMode && !isManualIgLoginActive
                cacheMode = if (blockViewerMediaFromStart) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                loadsImagesAutomatically = !blockViewerMediaFromStart
                blockNetworkImage = blockViewerMediaFromStart
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                mediaPlaybackRequiresUserGesture = false

                if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                    WebSettingsCompat.setRequestedWithHeaderOriginAllowList(this, emptySet())
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    isAlgorithmicDarkeningAllowed = false
                } else if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                    WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, false)
                }
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT in Build.VERSION_CODES.Q until Build.VERSION_CODES.TIRAMISU) {
                    forceDark = WebSettings.FORCE_DARK_OFF
                }
            }

            setLayerType(View.LAYER_TYPE_NONE, null)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (isMainTab) {
                    setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                } else {
                    setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
                }
            }

            val wv = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(wv, true)
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    if (!isMainTab && isLowMemoryAutomationMode && !isManualIgLoginActive) {
                        val rawUrl = request?.url?.toString()
                        if (!rawUrl.isNullOrBlank() && isBlockedHeavyMediaRequest(rawUrl)) {
                            return WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                ByteArrayInputStream(ByteArray(0))
                            )
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val rawUrl = request?.url?.toString() ?: return false
                    return handleUrlIntercept(view, rawUrl, isMainTab)
                }

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    val rawUrl = url ?: return false
                    return handleUrlIntercept(view, rawUrl, isMainTab)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (isMainTab) _mainPageUrl.value = url.orEmpty()
                    else {
                        isViewerFreshUnnavigated = false
                        if (!url.isNullOrBlank()) _viewerPageUrl.value = url
                    }
                    if (isMainTab && !url.isNullOrBlank() && url != "about:blank" && !isMetaOrInstagramUrl(url)) {
                        view?.evaluateJavascript(VISIBILITY_KEEP_ALIVE_JS, null)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (isMainTab) _mainPageUrl.value = url.orEmpty()
                    else {
                        _viewerPageUrl.value = url.orEmpty()
                        if (url == "about:blank") {
                            runCatching { view?.clearHistory() }
                        }
                    }
                    if (isMainTab && !url.isNullOrBlank() && url != "about:blank" && !isMetaOrInstagramUrl(url)) {
                        view?.evaluateJavascript(VISIBILITY_KEEP_ALIVE_JS, null)
                    }
                    CookieManager.getInstance().flush()
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (!isMainTab && !url.isNullOrBlank() && url != "about:blank") {
                        _viewerPageUrl.value = url
                        CookieManager.getInstance().flush()
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    val tabName = if (isMainTab) "PR Social" else "Instagram"
                    Log.w("WebViewManager", "Chromium render process died in background. tab=$tabName didCrash=${detail?.didCrash()}")
                    com.example.service.StopDiagnostics.recordEvent(context, "RENDER_GONE", "tab=$tabName didCrash=${detail?.didCrash()}")
                    emitLog("$tabName WebView renderer died in background — recreating & resuming loop", isError = true)
                    // CRITICAL: MUST RETURN TRUE to prevent Android OS from killing the host app!
                    val savedParent = view?.parent as? ViewGroup
                    val savedLp = view?.layoutParams
                    try {
                        savedParent?.removeView(view)
                        view?.destroy()
                    } catch (_: Exception) {
                    }
                    recreateAndRecoverWebViews(
                        crashedIsMain = isMainTab,
                        fallbackParent = savedParent,
                        fallbackLp = savedLp
                    )
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    if (resultMsg == null) return false
                    if (!isMainTab) {
                        // Bridge Instagram/Facebook OAuth or 2FA popups directly into viewerWebView
                        // Always use a brand-new, never-navigated WebView for WebViewTransport
                        val popupWebView = WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.userAgentString = resolvedUserAgent()
                            if (isLowMemoryAutomationMode && !isManualIgLoginActive) {
                                settings.loadsImagesAutomatically = false
                                settings.blockNetworkImage = true
                                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                setLayerType(View.LAYER_TYPE_NONE, null)
                            }
                            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                            }
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    popupView: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    if (isLowMemoryAutomationMode && !isManualIgLoginActive) {
                                        val rawUrl = request?.url?.toString()
                                        if (!rawUrl.isNullOrBlank() && isBlockedHeavyMediaRequest(rawUrl)) {
                                            return WebResourceResponse(
                                                "text/plain",
                                                "utf-8",
                                                ByteArrayInputStream(ByteArray(0))
                                            )
                                        }
                                    }
                                    return super.shouldInterceptRequest(popupView, request)
                                }

                                override fun shouldOverrideUrlLoading(
                                    popupView: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val targetUrl = request?.url?.toString()
                                    if (!targetUrl.isNullOrBlank()) {
                                        handleUrlIntercept(viewerWebView, targetUrl, isMainTab = false).let { intercepted ->
                                            if (!intercepted) {
                                                isViewerFreshUnnavigated = false
                                                viewerWebView.loadUrl(targetUrl)
                                            }
                                        }
                                    }
                                    mainHandler.post { runCatching { popupView?.destroy() } }
                                    return true
                                }
                            }
                        }
                        return try {
                            val transport = resultMsg.obj as? WebView.WebViewTransport
                                ?: run {
                                    runCatching { popupWebView.destroy() }
                                    return false
                                }
                            transport.webView = popupWebView
                            resultMsg.sendToTarget()
                            true
                        } catch (e: IllegalArgumentException) {
                            Log.e("WebViewManager", "onCreateWindow rejected popupWebView: ${e.message}")
                            runCatching { popupWebView.destroy() }
                            false
                        }
                    }

                    // CRITICAL: ALWAYS instantiate a BRAND-NEW, untouched, never-navigated WebView!
                    // Passing a previously navigated viewerWebView (even about:blank) crashes Chromium.
                    val oldViewer = viewerWebView
                    val parentContainer = oldViewer.parent as? ViewGroup
                    val preservedLp = oldViewer.layoutParams ?: FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    val freshWebView = createConfiguredWebView(isMainTab = false).apply {
                        if (isLowMemoryAutomationMode && !isManualIgLoginActive) {
                            settings.loadsImagesAutomatically = false
                            settings.blockNetworkImage = true
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            setLayerType(View.LAYER_TYPE_NONE, null)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            runCatching { setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false) }
                        }
                        runCatching { onResume() }
                        runCatching { resumeTimers() }
                    }

                    return try {
                        val transport = resultMsg.obj as? WebView.WebViewTransport
                            ?: run {
                                runCatching { freshWebView.destroy() }
                                return false
                            }
                        viewerWebView = freshWebView
                        isViewerFreshUnnavigated = false // About to be navigated by Chromium transport
                        _viewerPageUrl.value = ""
                        _isIgViewerOpen.value = true
                        if (activeLiveWebTab.value == 0) activeLiveWebTab.value = 1

                        if (parentContainer != null) {
                            runCatching { parentContainer.removeView(oldViewer) }
                            runCatching { parentContainer.addView(freshWebView, preservedLp) }
                            syncActiveTabPresentation(parentContainer)
                        } else {
                            applyLayerTypes(freshWebView)
                        }
                        _viewerVersion.value += 1

                        // Deliver strictly untouched freshWebView to WebViewTransport (NO loadUrl/reload before this!)
                        transport.webView = freshWebView
                        resultMsg.sendToTarget()

                        // Destroy previous viewer cleanly on next tick (never clearing cookies!)
                        mainHandler.post {
                            try {
                                (oldViewer.parent as? ViewGroup)?.removeView(oldViewer)
                                oldViewer.stopLoading()
                                oldViewer.clearHistory()
                                oldViewer.clearCache(false)
                                oldViewer.destroy()
                            } catch (_: Exception) {
                            }
                        }
                        true
                    } catch (e: IllegalArgumentException) {
                        Log.e("WebViewManager", "onCreateWindow rejected WebView: ${e.message}")
                        viewerWebView = oldViewer
                        isViewerFreshUnnavigated = false
                        runCatching { freshWebView.destroy() }
                        if (parentContainer != null) {
                            runCatching {
                                if (oldViewer.parent !== parentContainer) {
                                    parentContainer.addView(oldViewer, preservedLp)
                                }
                            }
                            syncActiveTabPresentation(parentContainer)
                        }
                        false
                    }
                }
            }
        }
    }

    private fun handleUrlIntercept(
        view: WebView?,
        rawUrl: String,
        isMainTab: Boolean
    ): Boolean {
        val lower = rawUrl.lowercase()

        // CRITICAL: Never allow Android to launch external Instagram app via intent:// or instagram://
        if (lower.startsWith("intent://") || lower.startsWith("instagram://")) {
            val converted = convertDeepLinkToInstagramHttps(rawUrl) ?: "https://www.instagram.com/"
            if (isMainTab) {
                loadInViewerTab(converted)
            } else {
                val targetView = view ?: viewerWebView
                targetView.setBackgroundColor(Color.WHITE)
                targetView.loadUrl(converted)
                _viewerPageUrl.value = converted
                _isIgViewerOpen.value = true
            }
            return true
        }

        // Allow all Instagram/Facebook/Meta/CDN auth, 2FA, and challenge redirects inside viewerWebView
        val host = runCatching { Uri.parse(rawUrl).host?.lowercase() }.getOrNull().orEmpty()
        if (!isMainTab && (
                host.contains("instagram.com") ||
                host.contains("facebook.com") ||
                host.contains("cdninstagram.com") ||
                host.contains("fbcdn.net") ||
                host.contains("meta.com") ||
                host.contains("accountscenter")
            )
        ) {
            return false
        }

        // If main tab tries navigating directly to instagram.com, route it to IG viewer
        if (isMainTab && (lower.contains("instagram.com") || lower.contains("instagr.am"))) {
            loadInViewerTab(rawUrl)
            return true
        }

        // Block other external app schemes (e.g. fb://, market://) so WebView never goes blank
        val isAllowedScheme = lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("about:") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("data:") ||
            lower.startsWith("blob:")
        if (!isAllowedScheme) {
            return true
        }

        return false
    }

    fun convertDeepLinkToInstagramHttps(rawUrl: String): String? {
        return try {
            val lower = rawUrl.lowercase()
            if (lower.startsWith("intent://")) {
                // Extract S.browser_fallback_url if present
                val fallbackMatch = Regex("S\\.browser_fallback_url=([^;]+)").find(rawUrl)
                if (fallbackMatch != null) {
                    val decoded = Uri.decode(fallbackMatch.groupValues[1])
                    if (decoded.startsWith("http://", true) || decoded.startsWith("https://", true)) {
                        return decoded
                    }
                }
                val pathPart = rawUrl
                    .removePrefix("intent://")
                    .substringBefore("#Intent")
                    .trimStart('/')
                return if (pathPart.contains("instagram.com", ignoreCase = true) || pathPart.contains("instagr.am", ignoreCase = true)) {
                    "https://$pathPart"
                } else if (pathPart.isNotBlank()) {
                    "https://www.instagram.com/$pathPart"
                } else {
                    "https://www.instagram.com/"
                }
            }
            if (lower.startsWith("instagram://user")) {
                val uri = Uri.parse(rawUrl)
                val username = uri.getQueryParameter("username")
                return if (!username.isNullOrBlank()) {
                    "https://www.instagram.com/$username/"
                } else {
                    "https://www.instagram.com/"
                }
            }
            if (lower.startsWith("instagram://")) {
                val path = rawUrl.removePrefix("instagram://").substringBefore("#Intent").trimStart('/')
                return if (path.contains("instagram.com", ignoreCase = true)) {
                    "https://$path"
                } else {
                    "https://www.instagram.com/$path"
                }
            }
            null
        } catch (_: Exception) {
            "https://www.instagram.com/"
        }
    }

    @Volatile
    private var isRecoveringMainRenderer: Boolean = false
    @Volatile
    private var isRecoveringViewerRenderer: Boolean = false
    @Volatile
    private var clearViewerCount: Int = 0

    private fun recreateAndRecoverWebViews(
        crashedIsMain: Boolean,
        fallbackParent: ViewGroup? = null,
        fallbackLp: ViewGroup.LayoutParams? = null
    ) {
        if (crashedIsMain) {
            if (isRecoveringMainRenderer) return
            isRecoveringMainRenderer = true
            mainHandler.postDelayed({
                try {
                    recreateMainWebViewAfterCrash(fallbackParent, fallbackLp)
                    runCatching { mainWebView.clearCache(false) }
                    ensureSizedIfDetached()
                    keepWebViewsAwake()
                } catch (t: Throwable) {
                    Log.w("WebViewManager", "Main renderer recovery caught error: ${t.message}")
                } finally {
                    isRecoveringMainRenderer = false
                }
            }, 500L)
        } else {
            if (isRecoveringViewerRenderer) return
            isRecoveringViewerRenderer = true
            // Stagger viewer recreation so simultaneous PR Social + Instagram LMK kills don't double-spike RAM
            val delayMs = if (isRecoveringMainRenderer || activeLiveWebTab.value == 0) 1_500L else 400L
            mainHandler.postDelayed({
                try {
                    val switchToMain = activeLiveWebTab.value != 1
                    recreateViewerWebView(
                        switchToMainTab = switchToMain,
                        fallbackParent = fallbackParent,
                        fallbackLp = fallbackLp
                    )
                    runCatching { viewerWebView.clearCache(false) }
                    if (switchToMain && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        runCatching { viewerWebView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true) }
                    }
                } catch (t: Throwable) {
                    Log.w("WebViewManager", "Viewer renderer recovery caught error: ${t.message}")
                } finally {
                    isRecoveringViewerRenderer = false
                }
            }, delayMs)
        }
    }

    fun recreateViewerWebView(
        switchToMainTab: Boolean = true,
        fallbackParent: ViewGroup? = null,
        fallbackLp: ViewGroup.LayoutParams? = null
    ) {
        runOnMain {
            val oldViewer = viewerWebView
            val parentContainer = (oldViewer.parent as? ViewGroup) ?: fallbackParent
            val preservedLp = oldViewer.layoutParams ?: fallbackLp ?: FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            val freshViewer = createConfiguredWebView(isMainTab = false).apply {
                setBackgroundColor(Color.WHITE)
            }
            viewerWebView = freshViewer
            isViewerFreshUnnavigated = true
            _viewerPageUrl.value = "about:blank"
            if (switchToMainTab) {
                activeLiveWebTab.value = 0
            }
            if (parentContainer != null) {
                try {
                    parentContainer.removeView(oldViewer)
                    parentContainer.addView(freshViewer, preservedLp)
                    syncActiveTabPresentation(parentContainer)
                } catch (_: Exception) {
                }
            }
            _viewerVersion.value += 1
            ensureSizedIfDetached()
            keepWebViewsAwake()
            mainHandler.post {
                try {
                    (oldViewer.parent as? ViewGroup)?.removeView(oldViewer)
                    oldViewer.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun recreateMainWebViewAfterCrash(
        fallbackParent: ViewGroup? = null,
        fallbackLp: ViewGroup.LayoutParams? = null
    ) {
        runOnMain {
            val oldMain = mainWebView
            val parentContainer = (oldMain.parent as? ViewGroup) ?: fallbackParent
            val preservedLp = oldMain.layoutParams ?: fallbackLp ?: FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            val freshMain = createConfiguredWebView(isMainTab = true).apply {
                setBackgroundColor(Color.WHITE)
            }
            mainWebView = freshMain
            _mainPageUrl.value = AppConfig.TASKS_URL
            if (parentContainer != null) {
                try {
                    parentContainer.removeView(oldMain)
                    parentContainer.addView(freshMain, preservedLp)
                    syncActiveTabPresentation(parentContainer)
                } catch (_: Exception) {
                }
            }
            _viewerVersion.value += 1
            ensureSizedIfDetached()
            keepWebViewsAwake()
            runCatching { freshMain.loadUrl(AppConfig.TASKS_URL) }
            mainHandler.post {
                try {
                    (oldMain.parent as? ViewGroup)?.removeView(oldMain)
                    oldMain.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun loadInMainTab(url: String) {
        mainHandler.post {
            mainWebView.setBackgroundColor(Color.WHITE)
            mainWebView.onResume()
            mainWebView.resumeTimers()
            mainWebView.loadUrl(url)
        }
    }

    fun reloadMainTab() {
        mainHandler.post {
            mainWebView.setBackgroundColor(Color.WHITE)
            mainWebView.onResume()
            mainWebView.resumeTimers()
            mainWebView.reload()
        }
    }

    private fun isBlockedHeavyMediaRequest(rawUrl: String): Boolean {
        val lower = rawUrl.lowercase()
        val noQuery = lower.substringBefore('#').substringBefore('?')
        if (noQuery.endsWith(".js") || noQuery.endsWith(".css") ||
            noQuery.endsWith(".html") || noQuery.endsWith(".json") ||
            lower.contains("/api/") || lower.contains("/graphql")
        ) {
            return false
        }
        if (lower.contains("videoplayback")) return true
        val blockedExts = listOf(
            ".mp4", ".m4v", ".webm", ".m3u8", ".mpd",
            ".jpg", ".jpeg", ".png", ".webp", ".heic", ".gif"
        )
        if (blockedExts.any { noQuery.endsWith(it) }) return true
        val isMetaCdn = lower.contains("cdninstagram.com") ||
            lower.contains("fbcdn.net") ||
            lower.contains("scontent.") ||
            lower.contains("scontent-")
        if ((noQuery.endsWith(".woff") || noQuery.endsWith(".woff2")) && isMetaCdn) {
            return true
        }
        if (isMetaCdn && (lower.contains("/v/t5") || lower.contains("/t51.") || lower.contains("/t50."))) {
            return true
        }
        return false
    }

    private fun maybeRunThrottledGc() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastGcAtMs >= 60_000L) {
            lastGcAtMs = now
            runCatching { System.gc() }
        }
    }

    private fun applyViewerImagePolicy() {
        runOnMain {
            val block = isLowMemoryAutomationMode && !isManualIgLoginActive
            runCatching {
                viewerWebView.settings.loadsImagesAutomatically = !block
                viewerWebView.settings.blockNetworkImage = block
                viewerWebView.settings.cacheMode = if (block) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            }
        }
    }

    private fun applyMainImagePolicy() {
        runOnMain {
            val block = isLowMemoryAutomationMode && isMainInBackground
            runCatching {
                mainWebView.settings.loadsImagesAutomatically = !block
                mainWebView.settings.blockNetworkImage = block
            }
        }
    }

    private fun applyLayerTypes(activeView: WebView? = null) {
        val resolvedActive = activeView ?: when (activeLiveWebTab.value) {
            1 -> viewerWebView
            else -> mainWebView
        }
        allWebViews().forEach { wv ->
            val targetLayer = if (!isMainInBackground && wv === resolvedActive) {
                View.LAYER_TYPE_HARDWARE
            } else {
                View.LAYER_TYPE_NONE
            }
            if (wv.layerType != targetLayer) {
                runCatching { wv.setLayerType(targetLayer, null) }
            }
        }
    }

    fun setLowMemoryAutomationMode(enabled: Boolean) {
        isLowMemoryAutomationMode = enabled
        runOnMain {
            applyViewerImagePolicy()
            applyMainImagePolicy()
            applyLayerTypes()
        }
    }

    fun setMainBackgroundMode(inBackground: Boolean) {
        isMainInBackground = inBackground
        runOnMain {
            applyMainImagePolicy()
            applyLayerTypes()
        }
    }

    fun destroyViewerWebView(switchToMainTab: Boolean = true, force: Boolean = false) {
        runOnMain {
            if (!force && isManualIgLoginActive) return@runOnMain
            if (!force && isViewerFreshUnnavigated && _viewerPageUrl.value.let { it.isBlank() || it == "about:blank" }) {
                if (switchToMainTab && activeLiveWebTab.value == 1) {
                    activeLiveWebTab.value = 0
                }
                _isIgViewerOpen.value = false
                applyLayerTypes()
                return@runOnMain
            }
            val oldViewer = viewerWebView
            val parentContainer = oldViewer.parent as? ViewGroup
            val preservedLp = oldViewer.layoutParams ?: FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            // Replace with a lightweight un-navigated WebView (NEVER call loadUrl("about:blank")!)
            val freshViewer = createConfiguredWebView(isMainTab = false).apply {
                setBackgroundColor(Color.WHITE)
                setLayerType(View.LAYER_TYPE_NONE, null)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    runCatching { setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true) }
                }
            }
            viewerWebView = freshViewer
            isViewerFreshUnnavigated = true
            _viewerPageUrl.value = "about:blank"
            _isIgViewerOpen.value = false
            if (switchToMainTab && activeLiveWebTab.value == 1) {
                activeLiveWebTab.value = 0
            }
            applyViewerImagePolicy()
            if (parentContainer != null) {
                try {
                    parentContainer.removeView(oldViewer)
                    parentContainer.addView(freshViewer, preservedLp)
                    syncActiveTabPresentation(parentContainer)
                } catch (_: Exception) {
                }
            } else {
                applyLayerTypes()
            }
            _viewerVersion.value += 1
            // Immediately destroy the navigated Instagram renderer & free JS heap (NEVER clear cookies!)
            mainHandler.post {
                try {
                    (oldViewer.parent as? ViewGroup)?.removeView(oldViewer)
                    oldViewer.stopLoading()
                    oldViewer.clearHistory()
                    oldViewer.clearCache(false)
                    oldViewer.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun recycleViewerWebView(force: Boolean = false) {
        destroyViewerWebView(switchToMainTab = true, force = force)
    }

    fun loadInViewerTab(url: String) {
        mainHandler.post {
            viewerWebView.setBackgroundColor(Color.WHITE)
            applyViewerImagePolicy()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { viewerWebView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false) }
            }
            viewerWebView.onResume()
            viewerWebView.resumeTimers()
            isViewerFreshUnnavigated = false
            viewerWebView.loadUrl(url)
            _viewerPageUrl.value = url
            val open = url.isNotBlank() && url != "about:blank"
            _isIgViewerOpen.value = open
            if (open && activeLiveWebTab.value == 0) {
                activeLiveWebTab.value = 1
            }
            applyLayerTypes()
        }
    }

    fun clearViewerTab() {
        mainHandler.post {
            isManualIgLoginActive = false
            clearViewerCount++
            if (clearViewerCount % 5 == 0) {
                maybeRunThrottledGc()
            }
            destroyViewerWebView(switchToMainTab = true, force = true)
        }
    }

    fun trimMemory(aggressive: Boolean = false) {
        runOnMain {
            val viewerIdle = activeLiveWebTab.value == 0 && !isManualIgLoginActive
            if (viewerIdle) {
                destroyViewerWebView(switchToMainTab = true, force = false)
            } else if (aggressive && !isManualIgLoginActive) {
                runCatching { viewerWebView.clearCache(false) }
                runCatching { viewerWebView.clearHistory() }
            }
            runCatching { mainWebView.clearCache(false) }
            runCatching { mainWebView.clearHistory() }
            if (isMainInBackground) {
                runCatching { mainWebView.setLayerType(View.LAYER_TYPE_NONE, null) }
            }
            applyLayerTypes()
            if (aggressive) {
                maybeRunThrottledGc()
            }
        }
    }

    private fun resetUnauthenticatedInstagramCookiesIfNeeded() {
        try {
            val cm = CookieManager.getInstance()
            val igCookies = cm.getCookie("https://www.instagram.com").orEmpty()
            if (igCookies.contains("sessionid=")) return
            val flaggedNames = listOf("ig_did", "mid", "datr", "rur", "ig_nrcb", "csrftoken")
            val origins = listOf("https://www.instagram.com", "https://instagram.com")
            for (origin in origins) {
                for (name in flaggedNames) {
                    cm.setCookie(origin, "$name=; Domain=.instagram.com; Path=/; Max-Age=0; Secure")
                }
            }
            cm.flush()
        } catch (_: Exception) {
        }
    }

    fun openLoginTab(@Suppress("UNUSED_PARAMETER") platform: String = "IG") {
        runOnMain {
            isManualIgLoginActive = true
            applyViewerImagePolicy()
            resetUnauthenticatedInstagramCookiesIfNeeded()
            loadInViewerTab(AppConfig.INSTAGRAM_LOGIN_URL)
            activeLiveWebTab.value = 1
            applyLayerTypes()
        }
    }

    fun closeViewerTab(@Suppress("UNUSED_PARAMETER") platform: String = "IG") {
        clearViewerTab()
    }

    suspend fun getViewerCurrentUrl(): String = withContext(Dispatchers.Main) {
        viewerWebView.url ?: _viewerPageUrl.value
    }

    suspend fun evaluateJs(webView: WebView, script: String): String? =
        withTimeoutOrNull(7_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    try {
                        if (shouldKeepAwake()) {
                            if (webView.width <= 0 || webView.height <= 0) {
                                ensureSizedIfDetached()
                            }
                            runCatching { webView.resumeTimers() }
                            runCatching { webView.onResume() }
                        }
                        webView.evaluateJavascript(script) { raw ->
                            if (!cont.isActive) return@evaluateJavascript
                            cont.resume(decodeJsResult(raw))
                        }
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        } ?: run {
            Log.w("WebViewManager", "JS evaluation timed out (screen off throttle). Waking WebViews...")
            withContext(Dispatchers.Main) {
                runCatching { webView.resumeTimers() }
                runCatching { webView.onResume() }
            }
            null
        }

    private fun obtainTouchMotionEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float,
        pressure: Float
    ): MotionEvent {
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            x,
            y,
            pressure.coerceIn(0.45f, 0.85f),
            0.28f,
            0,
            1f,
            1f,
            0,
            0
        )
    }

    suspend fun performHumanSwipe(webView: WebView, deltaY: Float) {
        val events = mutableListOf<MotionEvent>()
        try {
            val basePressure = 0.48f + kotlin.random.Random.nextFloat() * 0.32f
            val geom = withContext(Dispatchers.Main) {
                if (webView.width <= 0 || webView.height <= 0) {
                    ensureSizedIfDetached()
                }
                val w = webView.width.toFloat()
                val h = webView.height.toFloat()
                if (w < 20f || h < 20f) return@withContext null
                val startX = w * (0.42f + kotlin.random.Random.nextFloat() * 0.20f)
                val scrollDown = deltaY >= 0f
                val absDelta = kotlin.math.abs(deltaY).coerceIn(60f, h * 0.55f)
                val startY = if (scrollDown) {
                    h * (0.64f + kotlin.random.Random.nextFloat() * 0.14f)
                } else {
                    h * (0.28f + kotlin.random.Random.nextFloat() * 0.12f)
                }
                val endY = if (scrollDown) {
                    (startY - absDelta).coerceAtLeast(h * 0.12f)
                } else {
                    (startY + absDelta).coerceAtMost(h * 0.88f)
                }
                val arcDir = if (kotlin.random.Random.nextBoolean()) 1f else -1f
                val arcAmp = arcDir * (3.5f + kotlin.random.Random.nextFloat() * 5.5f)
                val downTime = SystemClock.uptimeMillis()
                val downEvt = obtainTouchMotionEvent(downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, basePressure)
                events.add(downEvt)
                webView.dispatchTouchEvent(downEvt)
                listOf(startX, startY, endY, arcAmp, w, h, downTime.toFloat())
            } ?: return

            val startX = geom[0]
            val startY = geom[1]
            val endY = geom[2]
            val arcAmp = geom[3]
            val maxW = (geom[4] - 2f).coerceAtLeast(1f)
            val maxH = (geom[5] - 2f).coerceAtLeast(1f)
            val downTime = events.firstOrNull()?.downTime ?: SystemClock.uptimeMillis()

            val steps = kotlin.random.Random.nextInt(6, 10) // 6 to 9 eased arc steps
            val totalDurationMs = kotlin.random.Random.nextLong(150L, 231L) // 150ms–230ms smooth curved swipe
            val stepDelay = (totalDurationMs / steps).coerceAtLeast(14L)

            var curX = startX
            var curY = startY
            for (step in 1..steps) {
                kotlinx.coroutines.delay(stepDelay)
                val t = step.toFloat() / steps.toFloat()
                val eased = t * t * (3f - 2f * t)
                val arcOffset = arcAmp * kotlin.math.sin(Math.PI * t).toFloat()
                curX = (startX + arcOffset).coerceIn(1f, maxW)
                curY = (startY + (endY - startY) * eased).coerceIn(1f, maxH)
                val stepPressure = (basePressure + (kotlin.random.Random.nextFloat() - 0.5f) * 0.12f).coerceIn(0.45f, 0.85f)
                withContext(Dispatchers.Main) {
                    val eventTime = SystemClock.uptimeMillis().coerceAtLeast(downTime + step * stepDelay)
                    val moveEvt = obtainTouchMotionEvent(downTime, eventTime, MotionEvent.ACTION_MOVE, curX, curY, stepPressure)
                    events.add(moveEvt)
                    webView.dispatchTouchEvent(moveEvt)
                }
            }

            kotlinx.coroutines.delay(kotlin.random.Random.nextLong(12L, 26L))
            withContext(Dispatchers.Main) {
                val eventTime = SystemClock.uptimeMillis().coerceAtLeast(downTime + totalDurationMs)
                val upEvt = obtainTouchMotionEvent(downTime, eventTime, MotionEvent.ACTION_UP, curX, curY, basePressure)
                events.add(upEvt)
                webView.dispatchTouchEvent(upEvt)
            }
        } catch (_: Exception) {
        } finally {
            events.forEach { evt ->
                try { evt.recycle() } catch (_: Exception) {}
            }
        }
    }

    suspend fun dispatchNativeTap(
        webView: WebView,
        cssX: Float,
        cssY: Float,
        innerWidth: Float = 0f,
        innerHeight: Float = 0f,
        elementWidth: Float = 0f,
        elementHeight: Float = 0f
    ) {
        val humanTouch = AutomationPreferences.getInstance(context).settings.value.humanTouchEnabled
        val events = mutableListOf<MotionEvent>()
        try {
            val basePressure = if (humanTouch) {
                0.45f + kotlin.random.Random.nextFloat() * 0.40f // 0.45f–0.85f
            } else {
                0.70f
            }
            val tapGeom = withContext(Dispatchers.Main) {
                if (webView.width <= 0 || webView.height <= 0) {
                    ensureSizedIfDetached()
                }
                if (webView.width <= 0 || webView.height <= 0) {
                    try {
                        val safeX = if (cssX.isFinite()) cssX else 0f
                        val safeY = if (cssY.isFinite()) cssY else 0f
                        val jsClickFallback = """
                            (function() {
                                try {
                                    var el = document.elementFromPoint($safeX, $safeY);
                                    if (el) {
                                        el.click();
                                        return 'clicked';
                                    }
                                } catch (e) {}
                                return 'none';
                            })();
                        """.trimIndent()
                        webView.evaluateJavascript(jsClickFallback, null)
                    } catch (_: Exception) {
                    }
                    return@withContext null
                }

                val mw = (webView.width - 2).coerceAtLeast(1).toFloat()
                val mh = (webView.height - 2).coerceAtLeast(1).toFloat()
                val densityScale = webView.scale.takeIf { it > 0f } ?: context.resources.displayMetrics.density
                val rawX = if (innerWidth > 0f && webView.width > 0) {
                    (cssX / innerWidth) * webView.width.toFloat()
                } else {
                    cssX * densityScale
                }
                val rawY = if (innerHeight > 0f && webView.height > 0) {
                    (cssY / innerHeight) * webView.height.toFloat()
                } else {
                    cssY * densityScale
                }

                val (tapX, tapY) = if (humanTouch) {
                    val elWpx = if (elementWidth > 0f && innerWidth > 0f && webView.width > 0) {
                        (elementWidth / innerWidth) * webView.width.toFloat()
                    } else if (elementWidth > 0f) {
                        elementWidth * densityScale
                    } else {
                        52f * densityScale
                    }
                    val elHpx = if (elementHeight > 0f && innerHeight > 0f && webView.height > 0) {
                        (elementHeight / innerHeight) * webView.height.toFloat()
                    } else if (elementHeight > 0f) {
                        elementHeight * densityScale
                    } else {
                        44f * densityScale
                    }
                    // Center-biased +-7% variance within button width & height; never repeat exact (x, y)
                    val bellX = kotlin.random.Random.nextFloat() + kotlin.random.Random.nextFloat() - 1f
                    val bellY = kotlin.random.Random.nextFloat() + kotlin.random.Random.nextFloat() - 1f
                    val maxOffsetX = (elWpx * 0.07f).coerceIn(1.5f, (elWpx * 0.38f).coerceAtLeast(2f))
                    val maxOffsetY = (elHpx * 0.07f).coerceIn(1.5f, (elHpx * 0.38f).coerceAtLeast(2f))
                    var cx = (rawX + bellX * maxOffsetX).coerceIn(1f, mw)
                    var cy = (rawY + bellY * maxOffsetY).coerceIn(1f, mh)
                    if (kotlin.math.abs(cx - lastTapX) < 1.5f && kotlin.math.abs(cy - lastTapY) < 1.5f) {
                        val nudgeX = (if (kotlin.random.Random.nextBoolean()) 1f else -1f) * (2.0f + kotlin.random.Random.nextFloat() * 2.5f)
                        val nudgeY = (if (kotlin.random.Random.nextBoolean()) 1f else -1f) * (2.0f + kotlin.random.Random.nextFloat() * 2.5f)
                        cx = (cx + nudgeX).coerceIn(1f, mw)
                        cy = (cy + nudgeY).coerceIn(1f, mh)
                    }
                    lastTapX = cx
                    lastTapY = cy
                    cx to cy
                } else {
                    rawX.coerceIn(1f, mw) to rawY.coerceIn(1f, mh)
                }

                val downTime = SystemClock.uptimeMillis()
                val downEvt = obtainTouchMotionEvent(downTime, downTime, MotionEvent.ACTION_DOWN, tapX, tapY, basePressure)
                events.add(downEvt)
                webView.dispatchTouchEvent(downEvt)
                listOf(tapX, tapY, mw, mh)
            } ?: return
            val px = tapGeom[0]
            val py = tapGeom[1]
            val maxW = tapGeom[2]
            val maxH = tapGeom[3]

            if (humanTouch) {
                val holdMs = kotlin.random.Random.nextLong(50L, 111L) // 50ms–110ms
                val jitterCount = kotlin.random.Random.nextInt(2, 5) // 2 to 4 micro ACTION_MOVE tremors (±0.5–1.5px)
                val sliceMs = (holdMs / (jitterCount + 1)).coerceAtLeast(10L)

                var curX = px
                var curY = py
                for (step in 1..jitterCount) {
                    kotlinx.coroutines.delay(sliceMs)
                    val ampX = (if (kotlin.random.Random.nextBoolean()) 1f else -1f) * (0.5f + kotlin.random.Random.nextFloat())
                    val ampY = (if (kotlin.random.Random.nextBoolean()) 1f else -1f) * (0.5f + kotlin.random.Random.nextFloat())
                    curX = (px + ampX).coerceIn(1f, maxW)
                    curY = (py + ampY).coerceIn(1f, maxH)
                    val movePressure = (basePressure + (kotlin.random.Random.nextFloat() - 0.5f) * 0.10f).coerceIn(0.45f, 0.85f)
                    withContext(Dispatchers.Main) {
                        val downTime = events.firstOrNull()?.downTime ?: SystemClock.uptimeMillis()
                        val moveTime = SystemClock.uptimeMillis().coerceAtLeast(downTime + step * sliceMs)
                        val moveEvt = obtainTouchMotionEvent(downTime, moveTime, MotionEvent.ACTION_MOVE, curX, curY, movePressure)
                        events.add(moveEvt)
                        webView.dispatchTouchEvent(moveEvt)
                    }
                }

                val remaining = (holdMs - sliceMs * jitterCount).coerceAtLeast(10L)
                kotlinx.coroutines.delay(remaining)
                withContext(Dispatchers.Main) {
                    val downTime = events.firstOrNull()?.downTime ?: SystemClock.uptimeMillis()
                    val eventTime = SystemClock.uptimeMillis().coerceAtLeast(downTime + holdMs)
                    val upEvt = obtainTouchMotionEvent(downTime, eventTime, MotionEvent.ACTION_UP, curX, curY, basePressure)
                    events.add(upEvt)
                    webView.dispatchTouchEvent(upEvt)
                }
            } else {
                kotlinx.coroutines.delay(50L)
                withContext(Dispatchers.Main) {
                    val downTime = events.firstOrNull()?.downTime ?: SystemClock.uptimeMillis()
                    val eventTime = SystemClock.uptimeMillis().coerceAtLeast(downTime + 50L)
                    val upEvt = obtainTouchMotionEvent(downTime, eventTime, MotionEvent.ACTION_UP, px, py, basePressure)
                    events.add(upEvt)
                    webView.dispatchTouchEvent(upEvt)
                }
            }
        } catch (_: Exception) {
        } finally {
            events.forEach { evt ->
                try { evt.recycle() } catch (_: Exception) {}
            }
        }
    }

    private fun decodeJsResult(raw: String?): String? {
        if (raw == null || raw == "null" || raw == "undefined") return null
        return try {
            val parsed = JSONTokener(raw).nextValue()
            when (parsed) {
                is String -> parsed
                else -> raw
            }
        } catch (_: Exception) {
            raw.removeSurrounding("\"")
        }
    }

    fun allWebViews(): List<WebView> =
        listOf(mainWebView, viewerWebView)

    fun attachToOverlayViewport(container: FrameLayout, widthPx: Int, heightPx: Int) {
        val portraitWidthPx = minOf(widthPx, heightPx).coerceAtLeast(720)
        val portraitHeightPx = maxOf(widthPx, heightPx).coerceAtLeast(1280)
        runOnMain {
            allWebViews().forEach { wv ->
                try { (wv.parent as? ViewGroup)?.removeView(wv) } catch (_: Exception) {}
            }
            try {
                container.removeAllViews()
                allWebViews().forEach { wv ->
                    container.addView(wv, FrameLayout.LayoutParams(portraitWidthPx, portraitHeightPx))
                }
                syncActiveTabPresentation(container)
                allWebViews().forEach { wv -> ensureSized(wv, portraitWidthPx, portraitHeightPx) }
                keepWebViewsAwake()
            } catch (_: Exception) {
            }
        }
    }

    fun enforcePortraitSizeOnOverlay(container: FrameLayout, widthPx: Int, heightPx: Int) {
        val portraitWidthPx = minOf(widthPx, heightPx).coerceAtLeast(720)
        val portraitHeightPx = maxOf(widthPx, heightPx).coerceAtLeast(1280)
        runOnMain {
            try {
                container.layoutParams = FrameLayout.LayoutParams(portraitWidthPx, portraitHeightPx)
                allWebViews().forEach { wv ->
                    if (wv.parent === container) {
                        wv.layoutParams = FrameLayout.LayoutParams(portraitWidthPx, portraitHeightPx)
                    }
                    ensureSized(wv, portraitWidthPx, portraitHeightPx)
                }
                keepWebViewsAwake()
            } catch (_: Exception) {
            }
        }
    }

    fun detachFromOverlayViewport(expectedParent: ViewGroup? = null) {
        runOnMain {
            allWebViews().forEach { wv ->
                try {
                    if (expectedParent == null || wv.parent === expectedParent) {
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wv.layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        wv.requestLayout()
                    }
                } catch (_: Exception) {
                }
            }
            if (shouldKeepAwake()) {
                ensureSizedIfDetached()
                keepWebViewsAwake()
            }
        }
    }

    fun syncVisibleViewport(webView: WebView, container: ViewGroup? = webView.parent as? ViewGroup) {
        runOnMain {
            try {
                if (container != null) {
                    val lp = webView.layoutParams
                    if (lp !is FrameLayout.LayoutParams ||
                        lp.width != ViewGroup.LayoutParams.MATCH_PARENT ||
                        lp.height != ViewGroup.LayoutParams.MATCH_PARENT
                    ) {
                        webView.layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                    container.requestLayout()
                }
                webView.requestLayout()
                webView.invalidate()
                webView.postInvalidateOnAnimation()
                val resync = Runnable {
                    runCatching {
                        if (webView.alpha >= 0.99f && webView.visibility == View.VISIBLE) {
                            val currentUrl = webView.url
                            if (!currentUrl.isNullOrBlank() && currentUrl != "about:blank" && !isMetaOrInstagramUrl(currentUrl)) {
                                webView.evaluateJavascript(VIEWPORT_RESYNC_JS, null)
                            }
                            webView.requestLayout()
                            webView.invalidate()
                            webView.postInvalidateOnAnimation()
                        }
                    }
                }
                mainHandler.postDelayed(resync, 120L)
                mainHandler.postDelayed(resync, 360L)
            } catch (_: Exception) {
            }
        }
    }

    fun ensureSizedIfDetached() {
        runOnMain {
            val metrics = context.resources.displayMetrics
            val portraitWidthPx = minOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(720)
            val portraitHeightPx = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1280)
            allWebViews().forEach { wv ->
                if (wv.parent == null || wv.width <= 0 || wv.height <= 0 || wv.width > wv.height) {
                    ensureSized(wv, portraitWidthPx, portraitHeightPx)
                }
            }
        }
    }

    private fun ensureSized(webView: WebView, widthPx: Int, heightPx: Int) {
        try {
            if (webView.width != widthPx || webView.height != heightPx) {
                webView.measure(
                    View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
                )
                webView.layout(0, 0, widthPx, heightPx)
            }
        } catch (_: Exception) {
        }
    }

    fun syncActiveTabPresentation(container: ViewGroup? = mainWebView.parent as? ViewGroup) {
        runOnMain {
            val activeView = when (activeLiveWebTab.value) {
                1 -> viewerWebView
                else -> mainWebView
            }
            allWebViews().forEach { wv ->
                if (wv === activeView) {
                    wv.setBackgroundColor(Color.WHITE)
                    wv.visibility = View.VISIBLE
                    wv.alpha = 1f
                    wv.translationX = 0f
                    wv.isClickable = true
                    wv.isFocusable = true
                    wv.isFocusableInTouchMode = true
                } else {
                    wv.setBackgroundColor(Color.WHITE)
                    wv.visibility = View.VISIBLE
                    wv.alpha = 0f
                    wv.translationX = 10000f
                    // Keep offscreen WebViews clickable/focusable so parallel dispatchTouchEvent taps never get ignored
                    wv.isClickable = true
                    wv.isFocusable = true
                    wv.isFocusableInTouchMode = true
                }
            }
            applyLayerTypes(activeView)
            if (container != null && activeView.parent === container &&
                container.getChildAt(container.childCount - 1) !== activeView
            ) {
                container.bringChildToFront(activeView)
            }
            if (container != null && activeView.parent === container) {
                activeView.requestLayout()
                activeView.invalidate()
                activeView.postInvalidateOnAnimation()
            }
        }
    }

    fun keepWebViewsAwake() {
        runOnMain {
            ensureSizedIfDetached()
            val viewerActive = activeLiveWebTab.value == 1 ||
                _isIgViewerOpen.value ||
                (_viewerPageUrl.value.isNotBlank() && _viewerPageUrl.value != "about:blank")
            allWebViews().forEach { wv ->
                // Do not wake an idle about:blank Instagram viewer so it doesn't pin extra RAM
                if (wv === viewerWebView && !viewerActive) return@forEach
                runCatching { wv.visibility = View.VISIBLE }
                runCatching {
                    if (wv.windowVisibility != View.VISIBLE) {
                        wv.dispatchWindowVisibilityChanged(View.VISIBLE)
                    }
                }
                runCatching { wv.resumeTimers() }
                runCatching { wv.onResume() }
                runCatching {
                    val url = wv.url
                    // Do NOT inject VISIBILITY_KEEP_ALIVE_JS onto IG/Meta login pages
                    if (wv === mainWebView && !url.isNullOrBlank() && url != "about:blank" && !isMetaOrInstagramUrl(url)) {
                        wv.evaluateJavascript(VISIBILITY_KEEP_ALIVE_JS, null)
                    }
                }
            }
        }
    }

    fun destroy() {
        runOnMain {
            allWebViews().forEach { wv ->
                try { wv.destroy() } catch (_: Exception) {}
            }
        }
    }
}
