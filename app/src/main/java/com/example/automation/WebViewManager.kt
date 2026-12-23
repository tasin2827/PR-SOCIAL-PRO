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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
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

class WebViewManager(private val context: Context) {

    companion object {
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        const val TIKTOK_LOGIN_URL = "https://www.tiktok.com/login"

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

        private const val SURF_WINDOW_OPEN_HOOK_JS = """
            (function() {
                if (window.__surfHooked) return;
                window.__surfHooked = true;
                var origOpen = window.open;
                window.open = function(url, target, features) {
                    try {
                        if (url && window.SurfOpenBridge && typeof window.SurfOpenBridge.onOpenUrl === 'function') {
                            window.SurfOpenBridge.onOpenUrl(String(url));
                        }
                    } catch (e) {}
                    try {
                        var w = origOpen ? origOpen.apply(this, arguments) : null;
                        if (w) return w;
                    } catch (e) {}
                    return {
                        closed: false,
                        focus: function() {},
                        blur: function() {},
                        close: function() { this.closed = true; },
                        location: { href: url ? String(url) : '' }
                    };
                };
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

        private fun isTikTokUrl(url: String?): Boolean {
            val u = url?.lowercase() ?: return false
            return u.contains("tiktok.com") ||
                u.contains("tiktokcdn") ||
                u.contains("tiktokv.com") ||
                u.contains("byteoversea") ||
                u.contains("ibytedtos") ||
                u.contains("musically") ||
                u.contains("snssdk")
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

    val activeLiveWebTab = MutableStateFlow(0) // 0 = PR Social Main, 1 = IG Viewer, 2 = Surfing Main, 3 = Surfing Viewer, 4 = TT Main, 5 = TT Viewer

    private val _isIgViewerOpen = MutableStateFlow(false)
    val isIgViewerOpen: StateFlow<Boolean> = _isIgViewerOpen.asStateFlow()

    private val _isSurfViewerOpen = MutableStateFlow(false)
    val isSurfViewerOpen: StateFlow<Boolean> = _isSurfViewerOpen.asStateFlow()

    private val _isTtViewerOpen = MutableStateFlow(false)
    val isTtViewerOpen: StateFlow<Boolean> = _isTtViewerOpen.asStateFlow()

    private val _viewerVersion = MutableStateFlow(0)
    val viewerVersion: StateFlow<Int> = _viewerVersion.asStateFlow()

    private val _surfViewerVersion = MutableStateFlow(0)
    val surfViewerVersion: StateFlow<Int> = _surfViewerVersion.asStateFlow()

    private val _ttViewerVersion = MutableStateFlow(0)
    val ttViewerVersion: StateFlow<Int> = _ttViewerVersion.asStateFlow()

    private val _mainPageUrl = MutableStateFlow(AppConfig.TARGET_URL)
    val mainPageUrl: StateFlow<String> = _mainPageUrl.asStateFlow()

    private val _viewerPageUrl = MutableStateFlow("about:blank")
    val viewerPageUrl: StateFlow<String> = _viewerPageUrl.asStateFlow()

    private val _surfMainPageUrl = MutableStateFlow(AppConfig.TASKS_URL)
    val surfMainPageUrl: StateFlow<String> = _surfMainPageUrl.asStateFlow()

    private val _surfViewerPageUrl = MutableStateFlow("about:blank")
    val surfViewerPageUrl: StateFlow<String> = _surfViewerPageUrl.asStateFlow()

    private val _ttMainPageUrl = MutableStateFlow(AppConfig.TASKS_URL)
    val ttMainPageUrl: StateFlow<String> = _ttMainPageUrl.asStateFlow()

    private val _ttViewerPageUrl = MutableStateFlow("about:blank")
    val ttViewerPageUrl: StateFlow<String> = _ttViewerPageUrl.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastTapX: Float = -1f
    @Volatile
    private var lastTapY: Float = -1f
    @Volatile
    private var lastCapturedSurfOpenUrl: String = ""

    private inner class SurfOpenBridge {
        @JavascriptInterface
        fun onOpenUrl(url: String?) {
            val cleaned = url?.trim().orEmpty()
            if (cleaned.isBlank() || cleaned.equals("about:blank", ignoreCase = true)) return
            val lower = cleaned.lowercase()
            val normalized = when {
                lower.startsWith("http://") || lower.startsWith("https://") -> cleaned
                lower.startsWith("intent://") || lower.startsWith("vnd.youtube:") || lower.startsWith("youtube://") ->
                    convertDeepLinkToYoutubeHttps(cleaned) ?: cleaned
                cleaned.startsWith("//") -> "https:$cleaned"
                else -> return
            }
            lastCapturedSurfOpenUrl = normalized
        }
    }

    fun clearCapturedSurfOpenUrl() {
        lastCapturedSurfOpenUrl = ""
    }

    fun getCapturedSurfOpenUrl(): String = lastCapturedSurfOpenUrl

    var mainWebView: WebView = createConfiguredWebView(isMainTab = true)
        private set
    var viewerWebView: WebView = createConfiguredWebView(isMainTab = false)
        private set
    var surfMainWebView: WebView = createSurfWebView(isSurfMain = true)
        private set
    var surfViewerWebView: WebView = createSurfWebView(isSurfMain = false)
        private set
    var ttMainWebView: WebView = createTtWebView(isTtMain = true)
        private set
    var ttViewerWebView: WebView = createTtWebView(isTtMain = false)
        private set

    init {
        mainWebView.loadUrl(AppConfig.TARGET_URL)
        viewerWebView.loadUrl("about:blank")
        surfMainWebView.loadUrl("about:blank")
        surfViewerWebView.loadUrl("about:blank")
        ttMainWebView.loadUrl("about:blank")
        ttViewerWebView.loadUrl("about:blank")
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    private inner class KeepAliveWebView(ctx: Context) : WebView(ctx) {
        override fun onWindowVisibilityChanged(visibility: Int) {
            val keepAwake = com.example.service.AutomationForegroundService.isServiceRunning
            super.onWindowVisibilityChanged(if (keepAwake) View.VISIBLE else visibility)
        }

        override fun onVisibilityChanged(changedView: View, visibility: Int) {
            val keepAwake = com.example.service.AutomationForegroundService.isServiceRunning
            if (keepAwake && changedView === this) {
                super.onVisibilityChanged(changedView, View.VISIBLE)
            } else {
                super.onVisibilityChanged(changedView, visibility)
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
                userAgentString = resolveMatchedChromeUserAgent(context)
                useWideViewPort = true
                loadWithOverviewMode = true
                cacheMode = WebSettings.LOAD_DEFAULT
                blockNetworkImage = false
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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }

            val wv = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(wv, true)
            }

            webViewClient = object : WebViewClient() {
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
                    else if (!url.isNullOrBlank()) _viewerPageUrl.value = url
                    if (isMainTab && !url.isNullOrBlank() && url != "about:blank" && !isMetaOrInstagramUrl(url)) {
                        view?.evaluateJavascript(VISIBILITY_KEEP_ALIVE_JS, null)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (isMainTab) _mainPageUrl.value = url.orEmpty()
                    else _viewerPageUrl.value = url.orEmpty()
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
                    if (isMainTab) recreateMainWebViewAfterCrash()
                    else recreateViewerWebView(switchToMainTab = true)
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
                        val popupWebView = WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.userAgentString = resolveMatchedChromeUserAgent(context)
                            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                            }
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    popupView: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val targetUrl = request?.url?.toString()
                                    if (!targetUrl.isNullOrBlank()) {
                                        handleUrlIntercept(viewerWebView, targetUrl, isMainTab = false).let { intercepted ->
                                            if (!intercepted) viewerWebView.loadUrl(targetUrl)
                                        }
                                    }
                                    mainHandler.post { runCatching { popupView?.destroy() } }
                                    return true
                                }
                            }
                        }
                        val transport = resultMsg.obj as? WebView.WebViewTransport
                        if (transport != null) {
                            transport.webView = popupWebView
                            resultMsg.sendToTarget()
                            return true
                        }
                        popupWebView.destroy()
                        return false
                    }
                    val freshViewer = createConfiguredWebView(isMainTab = false).apply {
                        setBackgroundColor(Color.WHITE)
                    }
                    val oldViewer = viewerWebView
                    val parentContainer = oldViewer.parent as? ViewGroup
                    val preservedLp = oldViewer.layoutParams ?: FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    viewerWebView = freshViewer
                    _isIgViewerOpen.value = true
                    if (activeLiveWebTab.value == 0) activeLiveWebTab.value = 1

                    if (parentContainer != null) {
                        try {
                            parentContainer.removeView(oldViewer)
                            parentContainer.addView(freshViewer, preservedLp)
                            syncActiveTabPresentation(parentContainer)
                        } catch (_: Exception) {
                        }
                    }
                    _viewerVersion.value += 1

                    val transport = resultMsg.obj as? WebView.WebViewTransport
                    if (transport != null) {
                        transport.webView = freshViewer
                        resultMsg.sendToTarget()
                    }
                    if (oldViewer !== freshViewer) {
                        mainHandler.post {
                            try {
                                (oldViewer.parent as? ViewGroup)?.removeView(oldViewer)
                                oldViewer.destroy()
                            } catch (_: Exception) {
                            }
                        }
                    }
                    return true
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createSurfWebView(isSurfMain: Boolean): WebView {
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
                userAgentString = resolveMatchedChromeUserAgent(context)
                useWideViewPort = true
                loadWithOverviewMode = true
                cacheMode = WebSettings.LOAD_DEFAULT
                blockNetworkImage = false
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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }

            val wv = this
            if (isSurfMain) {
                addJavascriptInterface(SurfOpenBridge(), "SurfOpenBridge")
            }
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(wv, true)
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val rawUrl = request?.url?.toString() ?: return false
                    return handleSurfUrlIntercept(view, rawUrl, isSurfMain)
                }

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    val rawUrl = url ?: return false
                    return handleSurfUrlIntercept(view, rawUrl, isSurfMain)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (isSurfMain) {
                        _surfMainPageUrl.value = url.orEmpty()
                        if (!url.isNullOrBlank() && url != "about:blank" && !isMetaOrInstagramUrl(url)) {
                            view?.evaluateJavascript(SURF_WINDOW_OPEN_HOOK_JS, null)
                        }
                    } else if (!url.isNullOrBlank()) {
                        _surfViewerPageUrl.value = url
                        _isSurfViewerOpen.value = url != "about:blank"
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (isSurfMain) {
                        _surfMainPageUrl.value = url.orEmpty()
                        if (!url.isNullOrBlank() && url != "about:blank" && !isMetaOrInstagramUrl(url)) {
                            view?.evaluateJavascript(SURF_WINDOW_OPEN_HOOK_JS, null)
                        }
                    } else {
                        _surfViewerPageUrl.value = url.orEmpty()
                        _isSurfViewerOpen.value = !url.isNullOrBlank() && url != "about:blank"
                    }
                    CookieManager.getInstance().flush()
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (!isSurfMain && !url.isNullOrBlank() && url != "about:blank") {
                        _surfViewerPageUrl.value = url
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    recreateSurfWebViewAfterCrash(isSurfMain)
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
                    if (!isSurfMain) {
                        val popupWebView = WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.userAgentString = resolveMatchedChromeUserAgent(context)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    popupView: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val targetUrl = request?.url?.toString()
                                    if (!targetUrl.isNullOrBlank()) {
                                        if (!handleSurfUrlIntercept(surfViewerWebView, targetUrl, isSurfMain = false)) {
                                            surfViewerWebView.loadUrl(targetUrl)
                                            _surfViewerPageUrl.value = targetUrl
                                            _isSurfViewerOpen.value = true
                                        }
                                    }
                                    mainHandler.post { runCatching { popupView?.destroy() } }
                                    return true
                                }
                            }
                        }
                        val transport = resultMsg.obj as? WebView.WebViewTransport
                        if (transport != null) {
                            transport.webView = popupWebView
                            resultMsg.sendToTarget()
                            return true
                        }
                        popupWebView.destroy()
                        return false
                    }

                    // Route popup windows spawned by surfMainWebView into a fresh surfViewerWebView
                    val freshSurfViewer = createSurfWebView(isSurfMain = false).apply {
                        setBackgroundColor(Color.WHITE)
                    }
                    val oldViewer = surfViewerWebView
                    val parentContainer = oldViewer.parent as? ViewGroup
                    val preservedLp = oldViewer.layoutParams ?: FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    surfViewerWebView = freshSurfViewer
                    _isSurfViewerOpen.value = true
                    if (activeLiveWebTab.value == 2) {
                        activeLiveWebTab.value = 3
                    }

                    if (parentContainer != null) {
                        try {
                            parentContainer.removeView(oldViewer)
                            parentContainer.addView(freshSurfViewer, preservedLp)
                            syncActiveTabPresentation(parentContainer)
                        } catch (_: Exception) {
                        }
                    }
                    _surfViewerVersion.value += 1
                    _viewerVersion.value += 1

                    val transport = resultMsg.obj as? WebView.WebViewTransport
                    if (transport != null) {
                        transport.webView = freshSurfViewer
                        resultMsg.sendToTarget()
                    }
                    if (oldViewer !== freshSurfViewer) {
                        mainHandler.post {
                            try {
                                (oldViewer.parent as? ViewGroup)?.removeView(oldViewer)
                                oldViewer.destroy()
                            } catch (_: Exception) {
                            }
                        }
                    }
                    return true
                }
            }
        }
    }

    private fun handleSurfUrlIntercept(
        view: WebView?,
        rawUrl: String,
        isSurfMain: Boolean
    ): Boolean {
        val lower = rawUrl.lowercase()

        // Convert YouTube / generic intent:// deep links into HTTPS URLs inside surfViewerWebView
        if (lower.startsWith("intent://") || lower.startsWith("vnd.youtube:") || lower.startsWith("youtube://")) {
            val converted = convertDeepLinkToYoutubeHttps(rawUrl)
            if (!converted.isNullOrBlank()) {
                if (isSurfMain) {
                    loadInSurfViewerTab(converted, switchTabIfSurfMode = (activeLiveWebTab.value == 2))
                } else {
                    val target = view ?: surfViewerWebView
                    target.loadUrl(converted)
                    _surfViewerPageUrl.value = converted
                    _isSurfViewerOpen.value = true
                }
            }
            return true
        }

        // Allow all http:// and https:// URLs in surfViewerWebView directly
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

    fun convertDeepLinkToYoutubeHttps(rawUrl: String): String? {
        return try {
            val lower = rawUrl.lowercase()
            if (lower.startsWith("intent://")) {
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
                if (pathPart.contains("youtube.com", true) || pathPart.contains("youtu.be", true)) {
                    return "https://$pathPart"
                }
                if (pathPart.isNotBlank() && pathPart.contains('.')) {
                    return "https://$pathPart"
                }
                return null
            }
            if (lower.startsWith("vnd.youtube://")) {
                val rest = rawUrl.removePrefix("vnd.youtube://").substringBefore("#Intent").trimStart('/')
                return if (rest.startsWith("watch") || rest.contains("youtube.com", true)) {
                    if (rest.contains("youtube.com", true)) "https://$rest" else "https://m.youtube.com/$rest"
                } else if (rest.isNotBlank()) {
                    "https://m.youtube.com/watch?v=${rest.substringBefore('?')}"
                } else {
                    "https://m.youtube.com/"
                }
            }
            if (lower.startsWith("vnd.youtube:")) {
                val id = rawUrl.removePrefix("vnd.youtube:").substringBefore('#').trimStart('/')
                return if (id.isNotBlank()) "https://m.youtube.com/watch?v=$id" else "https://m.youtube.com/"
            }
            if (lower.startsWith("youtube://")) {
                val rest = rawUrl.removePrefix("youtube://").substringBefore("#Intent").trimStart('/')
                return if (rest.contains("youtube.com", true)) "https://$rest" else "https://m.youtube.com/$rest"
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun recreateSurfWebViewAfterCrash(isSurfMain: Boolean) {
        runOnMain {
            val oldView = if (isSurfMain) surfMainWebView else surfViewerWebView
            val parentContainer = oldView.parent as? ViewGroup
            val preservedLp = oldView.layoutParams ?: FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            val fresh = createSurfWebView(isSurfMain).apply {
                setBackgroundColor(Color.WHITE)
            }
            if (isSurfMain) {
                surfMainWebView = fresh
                _surfMainPageUrl.value = AppConfig.TASKS_URL
                fresh.loadUrl(AppConfig.TASKS_URL)
            } else {
                surfViewerWebView = fresh
                _surfViewerPageUrl.value = "about:blank"
                _isSurfViewerOpen.value = false
                if (activeLiveWebTab.value == 3) activeLiveWebTab.value = 2
            }
            if (parentContainer != null) {
                try {
                    parentContainer.removeView(oldView)
                    parentContainer.addView(fresh, preservedLp)
                    syncActiveTabPresentation(parentContainer)
                } catch (_: Exception) {
                }
            }
            _surfViewerVersion.value += 1
            _viewerVersion.value += 1
            mainHandler.post {
                try {
                    (oldView.parent as? ViewGroup)?.removeView(oldView)
                    oldView.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTtWebView(isTtMain: Boolean): WebView {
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
                // Native WebView UA stripped ONLY of "; wv" and "Version/x.x " to match Sec-CH-UA
                userAgentString = resolveMatchedChromeUserAgent(context)
                useWideViewPort = true
                loadWithOverviewMode = true
                cacheMode = WebSettings.LOAD_DEFAULT
                blockNetworkImage = false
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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }

            val wv = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(wv, true)
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val rawUrl = request?.url?.toString() ?: return false
                    return handleTtUrlIntercept(view, rawUrl, isTtMain)
                }

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    val rawUrl = url ?: return false
                    return handleTtUrlIntercept(view, rawUrl, isTtMain)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (isTtMain) {
                        _ttMainPageUrl.value = url.orEmpty()
                        // Never inject navigator tampering onto TikTok/login pages
                        if (!url.isNullOrBlank() && url != "about:blank" && !isMetaOrInstagramUrl(url) && !isTikTokUrl(url)) {
                            view?.evaluateJavascript(VISIBILITY_KEEP_ALIVE_JS, null)
                        }
                    } else if (!url.isNullOrBlank()) {
                        _ttViewerPageUrl.value = url
                        _isTtViewerOpen.value = url != "about:blank"
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (isTtMain) {
                        _ttMainPageUrl.value = url.orEmpty()
                        if (!url.isNullOrBlank() && url != "about:blank" && !isMetaOrInstagramUrl(url) && !isTikTokUrl(url)) {
                            view?.evaluateJavascript(VISIBILITY_KEEP_ALIVE_JS, null)
                        }
                    } else {
                        _ttViewerPageUrl.value = url.orEmpty()
                        _isTtViewerOpen.value = !url.isNullOrBlank() && url != "about:blank"
                    }
                    CookieManager.getInstance().flush()
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (!isTtMain && !url.isNullOrBlank() && url != "about:blank") {
                        _ttViewerPageUrl.value = url
                        _isTtViewerOpen.value = true
                        CookieManager.getInstance().flush()
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    recreateTtWebViewAfterCrash(isTtMain)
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
                    if (!isTtMain) {
                        val popupWebView = WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.userAgentString = resolveMatchedChromeUserAgent(context)
                            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                            }
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    popupView: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val targetUrl = request?.url?.toString()
                                    if (!targetUrl.isNullOrBlank()) {
                                        if (!handleTtUrlIntercept(ttViewerWebView, targetUrl, isTtMain = false)) {
                                            ttViewerWebView.loadUrl(targetUrl)
                                            _ttViewerPageUrl.value = targetUrl
                                            _isTtViewerOpen.value = true
                                        }
                                    }
                                    mainHandler.post { runCatching { popupView?.destroy() } }
                                    return true
                                }
                            }
                        }
                        val transport = resultMsg.obj as? WebView.WebViewTransport
                        if (transport != null) {
                            transport.webView = popupWebView
                            resultMsg.sendToTarget()
                            return true
                        }
                        popupWebView.destroy()
                        return false
                    }

                    val freshTtViewer = createTtWebView(isTtMain = false).apply {
                        setBackgroundColor(Color.WHITE)
                    }
                    val oldViewer = ttViewerWebView
                    val parentContainer = oldViewer.parent as? ViewGroup
                    val preservedLp = oldViewer.layoutParams ?: FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    ttViewerWebView = freshTtViewer
                    _isTtViewerOpen.value = true
                    if (activeLiveWebTab.value == 4) {
                        activeLiveWebTab.value = 5
                    }

                    if (parentContainer != null) {
                        try {
                            parentContainer.removeView(oldViewer)
                            parentContainer.addView(freshTtViewer, preservedLp)
                            syncActiveTabPresentation(parentContainer)
                        } catch (_: Exception) {
                        }
                    }
                    _ttViewerVersion.value += 1
                    _viewerVersion.value += 1

                    val transport = resultMsg.obj as? WebView.WebViewTransport
                    if (transport != null) {
                        transport.webView = freshTtViewer
                        resultMsg.sendToTarget()
                    }
                    if (oldViewer !== freshTtViewer) {
                        mainHandler.post {
                            try {
                                (oldViewer.parent as? ViewGroup)?.removeView(oldViewer)
                                oldViewer.destroy()
                            } catch (_: Exception) {
                            }
                        }
                    }
                    return true
                }
            }
        }
    }

    private fun handleTtUrlIntercept(
        view: WebView?,
        rawUrl: String,
        isTtMain: Boolean
    ): Boolean {
        val lower = rawUrl.lowercase()

        // Strictly block external TikTok app deep links; load HTTPS inside ttViewerWebView
        if (lower.startsWith("intent://") ||
            lower.startsWith("tiktok://") ||
            lower.startsWith("snssdk1233://") ||
            lower.startsWith("musically://")
        ) {
            val converted = convertDeepLinkToTikTokHttps(rawUrl) ?: "https://www.tiktok.com/"
            if (isTtMain) {
                loadInTtViewerTab(converted, switchTabIfTtMode = (activeLiveWebTab.value == 4))
            } else {
                val target = view ?: ttViewerWebView
                target.setBackgroundColor(Color.WHITE)
                target.loadUrl(converted)
                _ttViewerPageUrl.value = converted
                _isTtViewerOpen.value = true
            }
            return true
        }

        // Route tiktok.com URLs opened on ttMainWebView cleanly into dynamic ttViewerWebView
        if (isTtMain && (lower.contains("tiktok.com") || lower.contains("vm.tiktok.") || lower.contains("vt.tiktok."))) {
            loadInTtViewerTab(rawUrl, switchTabIfTtMode = (activeLiveWebTab.value == 4))
            return true
        }

        val isAllowedScheme = lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("about:") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("data:") ||
            lower.startsWith("blob:")
        return !isAllowedScheme
    }

    fun convertDeepLinkToTikTokHttps(rawUrl: String): String? {
        return try {
            val lower = rawUrl.lowercase()
            if (lower.startsWith("intent://")) {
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
                return if (pathPart.contains("tiktok.com", true)) {
                    "https://$pathPart"
                } else if (pathPart.startsWith("@")) {
                    "https://www.tiktok.com/$pathPart"
                } else if (pathPart.isNotBlank()) {
                    "https://www.tiktok.com/$pathPart"
                } else {
                    "https://www.tiktok.com/"
                }
            }
            val uri = runCatching { Uri.parse(rawUrl) }.getOrNull()
            val userParam = uri?.getQueryParameter("uniqueId") ?: uri?.getQueryParameter("username")
            if (!userParam.isNullOrBlank()) {
                return "https://www.tiktok.com/@${userParam.removePrefix("@")}"
            }
            val stripped = rawUrl.substringAfter("://").substringBefore("#Intent").trimStart('/')
            when {
                stripped.contains("tiktok.com", true) -> "https://$stripped"
                stripped.startsWith("user/profile/", true) -> "https://www.tiktok.com/"
                stripped.startsWith("@") -> "https://www.tiktok.com/$stripped"
                else -> "https://www.tiktok.com/"
            }
        } catch (_: Exception) {
            "https://www.tiktok.com/"
        }
    }

    private fun recreateTtWebViewAfterCrash(isTtMain: Boolean) {
        runOnMain {
            val oldView = if (isTtMain) ttMainWebView else ttViewerWebView
            val parentContainer = oldView.parent as? ViewGroup
            val preservedLp = oldView.layoutParams ?: FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            val fresh = createTtWebView(isTtMain).apply {
                setBackgroundColor(Color.WHITE)
            }
            if (isTtMain) {
                ttMainWebView = fresh
                _ttMainPageUrl.value = AppConfig.TASKS_URL
                fresh.loadUrl(AppConfig.TASKS_URL)
            } else {
                ttViewerWebView = fresh
                _ttViewerPageUrl.value = "about:blank"
                _isTtViewerOpen.value = false
                if (activeLiveWebTab.value == 5) activeLiveWebTab.value = 4
            }
            if (parentContainer != null) {
                try {
                    parentContainer.removeView(oldView)
                    parentContainer.addView(fresh, preservedLp)
                    syncActiveTabPresentation(parentContainer)
                } catch (_: Exception) {
                }
            }
            _ttViewerVersion.value += 1
            _viewerVersion.value += 1
            mainHandler.post {
                try {
                    (oldView.parent as? ViewGroup)?.removeView(oldView)
                    oldView.destroy()
                } catch (_: Exception) {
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

    fun recreateViewerWebView(switchToMainTab: Boolean = true) {
        runOnMain {
            val oldViewer = viewerWebView
            val parentContainer = oldViewer.parent as? ViewGroup
            val preservedLp = oldViewer.layoutParams ?: FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            val freshViewer = createConfiguredWebView(isMainTab = false).apply {
                setBackgroundColor(Color.WHITE)
            }
            viewerWebView = freshViewer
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
            mainHandler.post {
                try {
                    (oldViewer.parent as? ViewGroup)?.removeView(oldViewer)
                    oldViewer.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun recreateMainWebViewAfterCrash() {
        runOnMain {
            val oldMain = mainWebView
            val parentContainer = oldMain.parent as? ViewGroup
            val preservedLp = oldMain.layoutParams ?: FrameLayout.LayoutParams(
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
            freshMain.loadUrl(AppConfig.TASKS_URL)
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

    fun loadInViewerTab(url: String) {
        mainHandler.post {
            viewerWebView.setBackgroundColor(Color.WHITE)
            viewerWebView.onResume()
            viewerWebView.resumeTimers()
            viewerWebView.loadUrl(url)
            _viewerPageUrl.value = url
            val open = url.isNotBlank() && url != "about:blank"
            _isIgViewerOpen.value = open
            if (open && activeLiveWebTab.value == 0) {
                activeLiveWebTab.value = 1
            }
        }
    }

    fun clearViewerTab() {
        mainHandler.post {
            viewerWebView.setBackgroundColor(Color.WHITE)
            viewerWebView.loadUrl("about:blank")
            _viewerPageUrl.value = "about:blank"
            _isIgViewerOpen.value = false
            if (activeLiveWebTab.value == 1) {
                activeLiveWebTab.value = 0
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
        resetUnauthenticatedInstagramCookiesIfNeeded()
        loadInViewerTab(AppConfig.INSTAGRAM_LOGIN_URL)
        activeLiveWebTab.value = 1
    }

    fun closeViewerTab(@Suppress("UNUSED_PARAMETER") platform: String = "IG") {
        clearViewerTab()
    }

    suspend fun getViewerCurrentUrl(): String = withContext(Dispatchers.Main) {
        viewerWebView.url ?: _viewerPageUrl.value
    }

    fun loadInSurfMainTab(url: String) {
        mainHandler.post {
            surfMainWebView.setBackgroundColor(Color.WHITE)
            surfMainWebView.onResume()
            surfMainWebView.resumeTimers()
            surfMainWebView.loadUrl(url)
            _surfMainPageUrl.value = url
        }
    }

    fun reloadSurfMainTab() {
        mainHandler.post {
            surfMainWebView.setBackgroundColor(Color.WHITE)
            surfMainWebView.onResume()
            surfMainWebView.resumeTimers()
            surfMainWebView.reload()
        }
    }

    fun loadInSurfViewerTab(url: String, switchTabIfSurfMode: Boolean = false) {
        mainHandler.post {
            surfViewerWebView.setBackgroundColor(Color.WHITE)
            surfViewerWebView.onResume()
            surfViewerWebView.resumeTimers()
            surfViewerWebView.loadUrl(url)
            _surfViewerPageUrl.value = url
            val open = url.isNotBlank() && url != "about:blank"
            _isSurfViewerOpen.value = open
            if (open && switchTabIfSurfMode && activeLiveWebTab.value == 2) {
                activeLiveWebTab.value = 3
            }
        }
    }

    fun clearSurfViewerTab() {
        mainHandler.post {
            surfViewerWebView.setBackgroundColor(Color.WHITE)
            surfViewerWebView.loadUrl("about:blank")
            _surfViewerPageUrl.value = "about:blank"
            _isSurfViewerOpen.value = false
            if (activeLiveWebTab.value == 3) {
                activeLiveWebTab.value = 2
            }
        }
    }

    suspend fun getSurfMainCurrentUrl(): String = withContext(Dispatchers.Main) {
        surfMainWebView.url ?: _surfMainPageUrl.value
    }

    suspend fun getSurfViewerCurrentUrl(): String = withContext(Dispatchers.Main) {
        surfViewerWebView.url ?: _surfViewerPageUrl.value
    }

    fun resumeSurfMainTimers() {
        runOnMain {
            try {
                surfMainWebView.onResume()
                surfMainWebView.resumeTimers()
            } catch (_: Exception) {
            }
        }
    }

    fun loadInTtMainTab(url: String) {
        mainHandler.post {
            ttMainWebView.setBackgroundColor(Color.WHITE)
            ttMainWebView.onResume()
            ttMainWebView.resumeTimers()
            ttMainWebView.loadUrl(url)
            _ttMainPageUrl.value = url
        }
    }

    fun reloadTtMainTab() {
        mainHandler.post {
            ttMainWebView.setBackgroundColor(Color.WHITE)
            ttMainWebView.onResume()
            ttMainWebView.resumeTimers()
            ttMainWebView.reload()
        }
    }

    fun loadInTtViewerTab(url: String, switchTabIfTtMode: Boolean = false) {
        mainHandler.post {
            ttViewerWebView.setBackgroundColor(Color.WHITE)
            ttViewerWebView.onResume()
            ttViewerWebView.resumeTimers()
            ttViewerWebView.loadUrl(url)
            _ttViewerPageUrl.value = url
            val open = url.isNotBlank() && url != "about:blank"
            _isTtViewerOpen.value = open
            if (open && switchTabIfTtMode) {
                activeLiveWebTab.value = 5
            }
        }
    }

    fun clearTtViewerTab() {
        mainHandler.post {
            ttViewerWebView.setBackgroundColor(Color.WHITE)
            ttViewerWebView.loadUrl("about:blank")
            _ttViewerPageUrl.value = "about:blank"
            _isTtViewerOpen.value = false
            if (activeLiveWebTab.value == 5) {
                activeLiveWebTab.value = 4
            }
        }
    }

    fun openTtLoginTab() {
        loadInTtViewerTab(TIKTOK_LOGIN_URL, switchTabIfTtMode = true)
        activeLiveWebTab.value = 5
    }

    suspend fun getTtMainCurrentUrl(): String = withContext(Dispatchers.Main) {
        ttMainWebView.url ?: _ttMainPageUrl.value
    }

    suspend fun getTtViewerCurrentUrl(): String = withContext(Dispatchers.Main) {
        ttViewerWebView.url ?: _ttViewerPageUrl.value
    }

    suspend fun evaluateJs(webView: WebView, script: String): String? =
        withTimeoutOrNull(8_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    try {
                        if (com.example.service.AutomationForegroundService.isServiceRunning) {
                            if (webView.width <= 0 || webView.height <= 0) {
                                ensureSizedIfDetached()
                            }
                            webView.onResume()
                            webView.resumeTimers()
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
        listOf(mainWebView, viewerWebView, surfMainWebView, surfViewerWebView, ttMainWebView, ttViewerWebView)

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
                    }
                } catch (_: Exception) {
                }
            }
            if (com.example.service.AutomationForegroundService.isServiceRunning) {
                ensureSizedIfDetached()
                keepWebViewsAwake()
            }
        }
    }

    fun ensureSizedIfDetached() {
        runOnMain {
            val metrics = context.resources.displayMetrics
            val portraitWidthPx = minOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(720)
            val portraitHeightPx = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1280)
            allWebViews().forEach { wv ->
                if (wv.width <= 0 || wv.height <= 0 || wv.width > wv.height) {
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
                2 -> surfMainWebView
                3 -> surfViewerWebView
                4 -> ttMainWebView
                5 -> ttViewerWebView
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
            if (container != null && activeView.parent === container &&
                container.getChildAt(container.childCount - 1) !== activeView
            ) {
                container.bringChildToFront(activeView)
            }
        }
    }

    fun keepWebViewsAwake() {
        runOnMain {
            ensureSizedIfDetached()
            allWebViews().forEach { wv ->
                try {
                    wv.visibility = View.VISIBLE
                    if (wv.windowVisibility != View.VISIBLE) {
                        wv.dispatchWindowVisibilityChanged(View.VISIBLE)
                    }
                    wv.onResume()
                    wv.resumeTimers()
                    val url = wv.url
                    // Do NOT inject VISIBILITY_KEEP_ALIVE_JS onto surfMainWebView or TikTok/IG login pages
                    if ((wv === mainWebView || wv === ttMainWebView) && !url.isNullOrBlank() && url != "about:blank" && !isMetaOrInstagramUrl(url) && !isTikTokUrl(url)) {
                        wv.evaluateJavascript(VISIBILITY_KEEP_ALIVE_JS, null)
                    }
                } catch (_: Exception) {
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
