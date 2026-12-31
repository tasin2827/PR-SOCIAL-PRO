package com.example.clone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.AutomationUiState
import com.example.automation.EngineStatus
import com.example.automation.WebViewManager
import com.example.config.AppConfig
import kotlinx.coroutines.delay
import com.example.ui.components.HoldToStopButton
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.ChipSlateBorder
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.DashboardCardColor
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.PRSocialProTheme
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

abstract class BaseCloneWorkspaceActivity : ComponentActivity() {

    abstract val slotId: Int

    private var boundService by mutableStateOf<BaseCloneWorkerService?>(null)
    private var isBound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? BaseCloneWorkerService.LocalBinder
            boundService = binder?.getService()
            isBound = true
            val inFg = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && isScreenInteractive()
            boundService?.setAppForegroundState(inFg)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundService = null
            isBound = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Process-first init guard BEFORE creating ANY WebView
        BaseCloneWorkerService.ensureWebViewSuffix(slotId)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        val svcIntent = Intent(this, CloneSlotsRegistry.workerClass(slotId))
        bindService(svcIntent, connection, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)

        setContent {
            PRSocialProTheme {
                CloneWorkspaceScreen(
                    slotId = slotId,
                    service = boundService,
                    onBackKeepRunning = { finish() },
                    onStartClone = { hours ->
                        CloneSlotsRegistry.startCloneService(this, slotId, hours)
                    },
                    onStopClone = {
                        boundService?.stopCloneAndService("Stopped by user")
                            ?: CloneSlotsRegistry.stopCloneService(this, slotId, "Stopped by user")
                    }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        boundService?.setAppForegroundState(isScreenInteractive())
    }

    override fun onStop() {
        boundService?.capturePreviewNow()
        runCatching { CookieManager.getInstance().flush() }
        super.onStop()
        boundService?.setAppForegroundState(false)
    }

    override fun onDestroy() {
        boundService?.setAppForegroundState(false)
        super.onDestroy()
        if (isBound) {
            runCatching { unbindService(connection) }
            isBound = false
        }
    }

    private fun isScreenInteractive(): Boolean = try {
        (getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
    } catch (_: Exception) {
        true
    }
}

@Composable
private fun CloneWorkspaceScreen(
    slotId: Int,
    service: BaseCloneWorkerService?,
    onBackKeepRunning: () -> Unit,
    onStartClone: (Int) -> Unit,
    onStopClone: () -> Unit
) {
    val fallbackEngine = remember { MutableStateFlow(AutomationUiState()) }
    val fallbackProxy = remember(slotId) { MutableStateFlow(CloneProxyRuntimeState(slotId = slotId)) }
    val fallbackTab = remember { MutableStateFlow(0) }
    val fallbackFollows = remember { MutableStateFlow(0) }
    val fallbackBalance = remember { MutableStateFlow("$0.0000") }
    val fallbackName = remember(slotId) { MutableStateFlow("Clone #$slotId") }
    val fallbackOverlay = remember { MutableStateFlow(false) }
    val fallbackViewerVer = remember { MutableStateFlow(0) }

    val engineState by (service?.engine?.state ?: fallbackEngine).collectAsStateWithLifecycle()
    val proxyState by (service?.proxyController?.state ?: fallbackProxy).collectAsStateWithLifecycle()
    val activeTab by (service?.webViewManager?.activeLiveWebTab ?: fallbackTab).collectAsStateWithLifecycle()
    val followsDone by (service?.followsDone ?: fallbackFollows).collectAsStateWithLifecycle()
    val balanceText by (service?.balanceText ?: fallbackBalance).collectAsStateWithLifecycle()
    val cloneName by (service?.cloneName ?: fallbackName).collectAsStateWithLifecycle()
    val overlayActive by (service?.overlayActive ?: fallbackOverlay).collectAsStateWithLifecycle()
    val viewerVersion by (service?.webViewManager?.viewerVersion ?: fallbackViewerVer).collectAsStateWithLifecycle()

    var selectedHours by remember { mutableIntStateOf(4) }
    var isFullscreen by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var mountedContainer by remember { mutableStateOf<FrameLayout?>(null) }

    val mainThreadHandler = remember { Handler(Looper.getMainLooper()) }
    val isRunning = engineState.status != EngineStatus.IDLE

    // Flush IG cookies & refresh preview thumbnail every 2s while workspace is visible
    LaunchedEffect(service) {
        if (service == null) return@LaunchedEffect
        while (true) {
            delay(2_000L)
            runCatching { CookieManager.getInstance().flush() }
            service.capturePreviewNow()
        }
    }

    fun switchCloneTab(targetTab: Int) {
        val svc = service ?: return
        val wvm = svc.webViewManager
        mainThreadHandler.post {
            wvm.activeLiveWebTab.value = targetTab
            if (targetTab == 1) {
                ensureCleanInstagramViewerSettings(wvm.viewerWebView)
            }
            applyCloneTabPresentation(
                container = mountedContainer,
                wvm = wvm,
                tab = targetTab,
                loadInstagramIfNeeded = (targetTab == 1)
            )
            runCatching { CookieManager.getInstance().flush() }
            svc.capturePreviewNow()
        }
    }

    BackHandler {
        if (isFullscreen) isFullscreen = false
        else if (showSettings) showSettings = false
        else {
            service?.capturePreviewNow()
            onBackKeepRunning()
        }
    }

    val isProxyDownActive = proxyState.proxyEnabled && proxyState.isProxyDown
    val statusDotColor = when {
        isProxyDownActive -> AmberWarning
        isRunning -> EmeraldActive
        else -> ButtonBlueGlow
    }
    val statusText = when {
        isProxyDownActive -> "Proxy Down"
        isRunning -> "Running"
        else -> "Stopped"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .then(
                if (isFullscreen) {
                    Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
                } else {
                    Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                }
            )
    ) {
        // 1. TOP HEADER BAR
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ObsidianCardSolid)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onBackKeepRunning,
                        modifier = Modifier.testTag("clone_workspace_back")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Clone Manager",
                            tint = TextPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DashboardCardColor)
                                    .border(1.dp, ButtonBlueLight.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "#$slotId",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = ButtonBlueGlow,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                    )
                                )
                            }
                            Text(
                                text = cloneName,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PulsingStatusDot(color = statusDotColor, active = isRunning)
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall.copy(color = statusDotColor)
                            )
                        }
                    }
                }

                // Live Proxy IP / Direct IP pill
                val pillColor = when {
                    !proxyState.proxyEnabled -> ButtonBlueGlow
                    proxyState.isProxyDown -> CrimsonError
                    else -> EmeraldActive
                }
                val pillLabel = when {
                    !proxyState.proxyEnabled -> "Direct IP"
                    proxyState.isProxyDown -> "Proxy Down"
                    proxyState.verifiedIp.isNotBlank() && proxyState.countryCode.isNotBlank() ->
                        "${proxyState.verifiedIp} • ${proxyState.countryCode}"
                    proxyState.verifiedIp.isNotBlank() -> proxyState.verifiedIp
                    else -> "Connecting..."
                }
                val pillDot = when {
                    !proxyState.proxyEnabled -> "●"
                    proxyState.isProxyDown -> "🔴"
                    else -> "🟢"
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(pillColor.copy(alpha = 0.14f))
                        .border(1.dp, pillColor.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .clickable { showSettings = true }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = pillDot,
                        style = MaterialTheme.typography.labelSmall.copy(color = pillColor)
                    )
                    Text(
                        text = pillLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = pillColor,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.width(6.dp))

                // Prominent ⚙️ Settings Button strictly for Clone #N
                Row(
                    modifier = Modifier
                        .testTag("clone_workspace_settings_btn")
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DashboardCardColor)
                        .border(1.dp, ButtonBlueLight.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .clickable { showSettings = true }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "Clone Settings",
                        tint = ButtonBlueGlow,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = ButtonBlueGlow,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        }

        // Slim WebView Tab Bar (hidden in Fullscreen)
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DashboardCardColor)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SlimTabChip(
                        label = "PR Social",
                        selected = activeTab == 0,
                        onClick = { switchCloneTab(0) }
                    )
                    SlimTabChip(
                        label = "IG Login",
                        selected = activeTab == 1,
                        onClick = { switchCloneTab(1) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val wvm = service?.webViewManager ?: return@IconButton
                            mainThreadHandler.post {
                                if (activeTab == 1) {
                                    ensureCleanInstagramViewerSettings(wvm.viewerWebView)
                                    wvm.viewerWebView.loadUrl(AppConfig.INSTAGRAM_LOGIN_URL)
                                    applyCloneTabPresentation(mountedContainer, wvm, 1, loadInstagramIfNeeded = false)
                                } else {
                                    wvm.mainWebView.loadUrl(AppConfig.TARGET_URL)
                                    applyCloneTabPresentation(mountedContainer, wvm, 0, loadInstagramIfNeeded = false)
                                }
                                runCatching { CookieManager.getInstance().flush() }
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Home, contentDescription = "Home", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            if (activeTab == 1) {
                                service?.webViewManager?.viewerWebView?.let { viewer ->
                                    ensureCleanInstagramViewerSettings(viewer)
                                    viewer.reload()
                                }
                            } else {
                                service?.webViewManager?.reloadMainTab()
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { isFullscreen = true },
                        modifier = Modifier.testTag("clone_fullscreen_enter_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Fullscreen,
                            contentDescription = "Enter Fullscreen",
                            tint = ButtonBlueGlow,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // 2. LARGE FULL-SPACE LIVE WEBVIEW (mounted continuously across Direct IP & Fullscreen)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.White)
        ) {
            if (service != null && !overlayActive) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            mountedContainer = this
                        }
                    },
                    update = { container ->
                        // Explicitly read activeTab & viewerVersion so Compose ALWAYS re-runs update on tab switch
                        val currentTab = activeTab
                        val currentViewerVer = viewerVersion
                        mountedContainer = container
                        val wvm = service.webViewManager
                        if (currentTab == 1) {
                            ensureCleanInstagramViewerSettings(wvm.viewerWebView)
                        }
                        applyCloneTabPresentation(
                            container = container,
                            wvm = wvm,
                            tab = currentTab,
                            loadInstagramIfNeeded = (currentTab == 1)
                        )
                        @Suppress("UNUSED_EXPRESSION")
                        currentViewerVer
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Show Proxy Down warning ONLY when user explicitly enabled Proxy for this clone
            if (isProxyDownActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(CrimsonError.copy(alpha = 0.92f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "🔴 Proxy Down — Traffic Blocked (Retrying every 10s...)",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Translucent floating Exit Fullscreen pill at top-right
            if (isFullscreen) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                        .padding(10.dp)
                        .testTag("clone_fullscreen_exit_btn")
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(ObsidianCardSolid.copy(alpha = 0.78f))
                        .border(1.dp, ButtonBlueLight.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                        .clickable { isFullscreen = false }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.FullscreenExit,
                        contentDescription = "Exit Fullscreen",
                        tint = ButtonBlueGlow,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Exit Fullscreen",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }

            // Suppress unused var warning while triggering recomposition when viewer recreates
            if (viewerVersion < 0) Spacer(Modifier.size(0.dp))
        }

        // 3. COMPACT BOTTOM CONTROL BAR
        if (!isFullscreen) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ObsidianCardSolid)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Status & Counters Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = engineState.stepText,
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Follows: $followsDone • $balanceText",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = SunsetGold,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                        )
                    )
                }

                // Border-only Hour Chips
                if (!isRunning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppConfig.HOUR_OPTIONS.forEach { hr ->
                            val selected = selectedHours == hr
                            val borderColor by animateColorAsState(
                                targetValue = if (selected) ButtonBlueLight else ChipSlateBorder,
                                animationSpec = tween(180),
                                label = "clone_hr_border_$hr"
                            )
                            Box(
                                modifier = Modifier
                                    .testTag("clone_hour_$hr")
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Transparent)
                                    .border(if (selected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
                                    .clickable { selectedHours = hr }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (hr < 0) "∞" else "${hr}H",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = if (selected) ButtonBlueGlow else TextMuted,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                )
                            }
                        }
                    }
                }

                // Start Clone / Hold to Stop Button
                if (isRunning) {
                    HoldToStopButton(
                        text = "Hold to Stop Clone",
                        onStopConfirmed = onStopClone,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    ShimmerGradientButton(
                        text = "Start Clone",
                        icon = Icons.Filled.PlayArrow,
                        onClick = { onStartClone(selectedHours) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clone_start_btn")
                    )
                }
            }
        }
    }

    if (showSettings) {
        CloneSettingsSheet(
            slotId = slotId,
            onDismiss = { showSettings = false },
            onSavedAndApply = { _, _ ->
                showSettings = false
                service?.refreshProfileAndUserAgent()
                service?.reloadProxyNow()
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            service?.capturePreviewNow()
            runCatching { CookieManager.getInstance().flush() }
        }
    }
}

private fun ensureCleanInstagramViewerSettings(viewer: WebView) {
    runCatching {
        viewer.setBackgroundColor(AndroidColor.WHITE)
        val settings = viewer.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        val currentUa = settings.userAgentString.orEmpty()
        val cleanedUa = currentUa
            .replace("; wv", "")
            .replace(Regex("""Version/\d+(\.\d+)*\s*"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        if (cleanedUa.isNotBlank() && cleanedUa != currentUa) {
            settings.userAgentString = cleanedUa
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(viewer, true)
    }
}

private fun applyCloneTabPresentation(
    container: FrameLayout?,
    wvm: WebViewManager,
    tab: Int,
    loadInstagramIfNeeded: Boolean
) {
    val main = wvm.mainWebView
    val viewer = wvm.viewerWebView
    if (container != null) {
        listOf(main, viewer).forEach { wv ->
            if (wv.parent !== container) {
                runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
                container.addView(
                    wv,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
        }
    }
    if (tab == 1) {
        main.setBackgroundColor(AndroidColor.WHITE)
        main.visibility = View.VISIBLE
        main.alpha = 0f
        main.translationX = 10000f

        viewer.setBackgroundColor(AndroidColor.WHITE)
        viewer.visibility = View.VISIBLE
        viewer.alpha = 1f
        viewer.translationX = 0f
        viewer.isClickable = true
        viewer.isFocusable = true
        viewer.isFocusableInTouchMode = true
        viewer.onResume()
        viewer.resumeTimers()
        if (container != null && viewer.parent === container) {
            container.bringChildToFront(viewer)
        }
        wvm.syncVisibleViewport(viewer, container)
        viewer.requestFocus()
        if (loadInstagramIfNeeded) {
            val curUrl = viewer.url.orEmpty()
            if (curUrl.isBlank() || curUrl == "about:blank" || !curUrl.contains("instagram.com", ignoreCase = true)) {
                viewer.post {
                    val latest = viewer.url.orEmpty()
                    if (latest.isBlank() || latest == "about:blank" || !latest.contains("instagram.com", ignoreCase = true)) {
                        viewer.loadUrl(AppConfig.INSTAGRAM_LOGIN_URL)
                    }
                }
            }
        }
    } else {
        viewer.setBackgroundColor(AndroidColor.WHITE)
        viewer.visibility = View.VISIBLE
        viewer.alpha = 0f
        viewer.translationX = 10000f

        main.setBackgroundColor(AndroidColor.WHITE)
        main.visibility = View.VISIBLE
        main.alpha = 1f
        main.translationX = 0f
        main.isClickable = true
        main.isFocusable = true
        main.isFocusableInTouchMode = true
        main.onResume()
        main.resumeTimers()
        if (container != null && main.parent === container) {
            container.bringChildToFront(main)
        }
        wvm.syncVisibleViewport(main, container)
        main.requestFocus()
    }
}

@Composable
private fun SlimTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ButtonBlueLight.copy(alpha = 0.2f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) ButtonBlueLight else ChipSlateBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                color = if (selected) ButtonBlueGlow else TextSecondary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        )
    }
}
