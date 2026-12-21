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
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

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

        private fun resolveMatchedChromeUserAgent(context: Context): String {
            return try {
                val rawUa = WebSettings.getDefaultUserAgent(context)
                if (rawUa.isBlank()) {
                    MOBILE_UA
                } else {
                    rawUa
                        .replace("; wv)", ")")
                        .replace("; wv;", ";")
                        .replace(Regex("""\bVersion/\d+(?:\.\d+)*\s*"""), "")
                        .replace(Regex("""\s{2,}"""), " ")
                        .trim()
                }
            } catch (_: Exception) {
                MOBILE_UA
            }
        }
    }

    val activeLiveWebTab = MutableStateFlow(0) // 0 = IG Main, 1 = IG Viewer, 2 = X Main, 3 = X Viewer

    private val _isIgViewerOpen = MutableStateFlow(false)
    val isIgViewerOpen: StateFlow<Boolean> = _isIgViewerOpen.asStateFlow()

    private val _isTwViewerOpen = MutableStateFlow(false)
    val isTwViewerOpen: StateFlow<Boolean> = _isTwViewerOpen.asStateFlow()

    private val _viewerVersion = MutableStateFlow(0)
    val viewerVersion: StateFlow<Int> = _viewerVersion.asStateFlow()

    private val _mainPageUrl = MutableStateFlow(AppConfig.TARGET_URL)
    val mainPageUrl: StateFlow<String> = _mainPageUrl.asStateFlow()

    private val _viewerPageUrl = MutableStateFlow("about:blank")
    val viewerPageUrl: StateFlow<String> = _viewerPageUrl.asStateFlow()

    private val _twMainPageUrl = MutableStateFlow(AppConfig.TASKS_URL)
    val twMainPageUrl: StateFlow<String> = _twMainPageUrl.asStateFlow()

    private val _twViewerPageUrl = MutableStateFlow("about:blank")
    val twViewerPageUrl: StateFlow<String> = _twViewerPageUrl.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastTapX: Float = -1f
    @Volatile
    private var lastTapY: Float = -1f

    var mainWebView: WebView = createConfiguredWebView(isMainTab = true, isTwitter = false)
        private set
    var viewerWebView: WebView = createConfiguredWebView(isMainTab = false, isTwitter = false)
        private set
    var twMainWebView: WebView = createConfiguredWebView(isMainTab = true, isTwitter = true)
        private set
    var twViewerWebView: WebView = createConfiguredWebView(isMainTab = false, isTwitter = true)
        private set

    init {
        mainWebView.loadUrl(AppConfig.TARGET_URL)
        viewerWebView.loadUrl("about:blank")
        twMainWebView.loadUrl(AppConfig.TASKS_URL)
        twViewerWebView.loadUrl("about:blank")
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
    private fun createConfiguredWebView(isMainTab: Boolean, isTwitter: Boolean = false): WebView {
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
                    return handleUrlIntercept(view, rawUrl, isMainTab, isTwitter)
                }

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    val rawUrl = url ?: return false
                    return handleUrlIntercept(view, rawUrl, isMainTab, isTwitter)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (isTwitter) {
                        if (isMainTab) _twMainPageUrl.value = url.orEmpty()
                        else if (!url.isNullOrBlank()) _twViewerPageUrl.value = url
                    } else {
                        if (isMainTab) _mainPageUrl.value = url.orEmpty()
                        else if (!url.isNullOrBlank()) _viewerPageUrl.value = url
                    }
                    if (!url.isNullOrBlank() && url != "about:blank") {
                        view?.evaluateJavascript(VISIBILITY_KEEP_ALIVE_JS, null)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (isTwitter) {
                        if (isMainTab) _twMainPageUrl.value = url.orEmpty()
                        else _twViewerPageUrl.value = url.orEmpty()
                    } else {
                        if (isMainTab) _mainPageUrl.value = url.orEmpty()
                        else _viewerPageUrl.value = url.orEmpty()
                    }
                    if (!url.isNullOrBlank() && url != "about:blank") {
                        view?.evaluateJavascript(VISIBILITY_KEEP_ALIVE_JS, null)
                    }
                    CookieManager.getInstance().flush()
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    if (isTwitter) {
                        if (isMainTab) recreateTwMainWebViewAfterCrash()
                        else recreateTwViewerWebView(switchToMainTab = true)
                    } else {
                        if (isMainTab) recreateMainWebViewAfterCrash()
                        else recreateViewerWebView(switchToMainTab = true)
                    }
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
                    if (!isMainTab || resultMsg == null) return false
                    val freshViewer = createConfiguredWebView(isMainTab = false, isTwitter = isTwitter).apply {
                        setBackgroundColor(Color.WHITE)
                    }
                    val oldViewer = if (isTwitter) twViewerWebView else viewerWebView
                    val parentContainer = oldViewer.parent as? ViewGroup
                    val preservedLp = oldViewer.layoutParams ?: FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    if (isTwitter) {
                        twViewerWebView = freshViewer
                        _isTwViewerOpen.value = true
                        if (activeLiveWebTab.value == 2) activeLiveWebTab.value = 3
                    } else {
                        viewerWebView = freshViewer
                        _isIgViewerOpen.value = true
                        if (activeLiveWebTab.value == 0) activeLiveWebTab.value = 1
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

    private fun handleUrlIntercept(
        view: WebView?,
        rawUrl: String,
        isMainTab: Boolean,
        isTwitter: Boolean
    ): Boolean {
        val lower = rawUrl.lowercase()

        // CRITICAL: Never allow Android to launch external X/Twitter app via twitter:// or x:// or intent://
        if (lower.startsWith("twitter://") || lower.startsWith("x://") ||
            (lower.startsWith("intent://") && (lower.contains("twitter.com") || lower.contains("x.com") || isTwitter))
        ) {
            val converted = convertDeepLinkToTwitterHttps(rawUrl) ?: "https://x.com/"
            if (isMainTab) {
                loadInTwViewerTab(converted)
            } else {
                val targetView = view ?: twViewerWebView
                targetView.setBackgroundColor(Color.WHITE)
                targetView.loadUrl(converted)
                _twViewerPageUrl.value = converted
                _isTwViewerOpen.value = true
            }
            return true
        }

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

        // If main tab tries navigating directly to x.com / twitter.com, route to X viewer
        if (isMainTab && (lower.contains("://x.com") || lower.contains("://www.x.com") ||
                lower.contains("://mobile.x.com") || lower.contains("twitter.com"))
        ) {
            loadInTwViewerTab(rawUrl)
            return true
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

    private fun convertDeepLinkToTwitterHttps(rawUrl: String): String? {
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
                return if (pathPart.contains("x.com", true) || pathPart.contains("twitter.com", true)) {
                    "https://$pathPart"
                } else {
                    "https://x.com/$pathPart"
                }
            }
            val uri = Uri.parse(rawUrl)
            val screenName = uri.getQueryParameter("screen_name")
            if (!screenName.isNullOrBlank()) {
                return "https://x.com/$screenName"
            }
            "https://x.com/"
        } catch (_: Exception) {
            "https://x.com/"
        }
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

    fun recreateTwViewerWebView(switchToMainTab: Boolean = true) {
        runOnMain {
            val oldViewer = twViewerWebView
            val parentContainer = oldViewer.parent as? ViewGroup
            val preservedLp = oldViewer.layoutParams ?: FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            val freshViewer = createConfiguredWebView(isMainTab = false, isTwitter = true).apply {
                setBackgroundColor(Color.WHITE)
            }
            twViewerWebView = freshViewer
            _twViewerPageUrl.value = "about:blank"
            _isTwViewerOpen.value = false
            if (switchToMainTab && activeLiveWebTab.value == 3) {
                activeLiveWebTab.value = 2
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

    private fun recreateTwMainWebViewAfterCrash() {
        runOnMain {
            val oldMain = twMainWebView
            val parentContainer = oldMain.parent as? ViewGroup
            val preservedLp = oldMain.layoutParams ?: FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            val freshMain = createConfiguredWebView(isMainTab = true, isTwitter = true).apply {
                setBackgroundColor(Color.WHITE)
            }
            twMainWebView = freshMain
            _twMainPageUrl.value = AppConfig.TASKS_URL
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

    fun loadInTwMainTab(url: String) {
        mainHandler.post {
            twMainWebView.setBackgroundColor(Color.WHITE)
            twMainWebView.onResume()
            twMainWebView.resumeTimers()
            twMainWebView.loadUrl(url)
        }
    }

    fun reloadTwMainTab() {
        mainHandler.post {
            twMainWebView.setBackgroundColor(Color.WHITE)
            twMainWebView.onResume()
            twMainWebView.resumeTimers()
            twMainWebView.reload()
        }
    }

    fun loadInTwViewerTab(url: String) {
        mainHandler.post {
            twViewerWebView.setBackgroundColor(Color.WHITE)
            twViewerWebView.onResume()
            twViewerWebView.resumeTimers()
            twViewerWebView.loadUrl(url)
            _twViewerPageUrl.value = url
            val open = url.isNotBlank() && url != "about:blank"
            _isTwViewerOpen.value = open
            if (open && activeLiveWebTab.value == 2) {
                activeLiveWebTab.value = 3
            }
        }
    }

    fun clearTwViewerTab() {
        mainHandler.post {
            twViewerWebView.setBackgroundColor(Color.WHITE)
            twViewerWebView.loadUrl("about:blank")
            _twViewerPageUrl.value = "about:blank"
            _isTwViewerOpen.value = false
            if (activeLiveWebTab.value == 3) {
                activeLiveWebTab.value = 2
            }
        }
    }

    fun openLoginTab(platform: String) {
        if (platform.equals("X", ignoreCase = true) || platform.equals("TWITTER", ignoreCase = true)) {
            loadInTwViewerTab(AppConfig.TWITTER_LOGIN_URL)
            activeLiveWebTab.value = 3
        } else {
            loadInViewerTab(AppConfig.INSTAGRAM_LOGIN_URL)
            activeLiveWebTab.value = 1
        }
    }

    fun closeViewerTab(platform: String) {
        if (platform.equals("X", ignoreCase = true) || platform.equals("TWITTER", ignoreCase = true)) {
            clearTwViewerTab()
        } else {
            clearViewerTab()
        }
    }

    suspend fun getViewerCurrentUrl(): String = withContext(Dispatchers.Main) {
        viewerWebView.url ?: _viewerPageUrl.value
    }

    suspend fun getTwViewerCurrentUrl(): String = withContext(Dispatchers.Main) {
        twViewerWebView.url ?: _twViewerPageUrl.value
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

    fun allWebViews(): List<WebView> = listOf(mainWebView, viewerWebView, twMainWebView, twViewerWebView)

    fun attachToOverlayViewport(container: FrameLayout, widthPx: Int, heightPx: Int) {
        runOnMain {
            allWebViews().forEach { wv ->
                try { (wv.parent as? ViewGroup)?.removeView(wv) } catch (_: Exception) {}
            }
            try {
                container.removeAllViews()
                allWebViews().forEach { wv ->
                    container.addView(wv, FrameLayout.LayoutParams(widthPx, heightPx))
                }
                syncActiveTabPresentation(container)
                allWebViews().forEach { wv -> ensureSized(wv, widthPx, heightPx) }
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
            val dm = context.resources.displayMetrics
            val w = dm.widthPixels.coerceAtLeast(720)
            val h = dm.heightPixels.coerceAtLeast(1280)
            allWebViews().forEach { wv ->
                if (wv.width <= 0 || wv.height <= 0) {
                    ensureSized(wv, w, h)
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
                2 -> twMainWebView
                3 -> twViewerWebView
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
                    wv.isClickable = false
                    wv.isFocusable = false
                    wv.isFocusableInTouchMode = false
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
                    if (!url.isNullOrBlank() && url != "about:blank") {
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
