package com.example.clone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.example.config.AppConfig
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
        enableEdgeToEdge()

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

    val isRunning = engineState.status != EngineStatus.IDLE

    BackHandler {
        if (isFullscreen) isFullscreen = false
        else if (showSettings) showSettings = false
        else onBackKeepRunning()
    }

    val statusDotColor = when {
        !proxyState.hasConfig -> CrimsonError
        proxyState.isProxyDown -> AmberWarning
        isRunning -> EmeraldActive
        else -> ButtonBlueGlow
    }
    val statusText = when {
        !proxyState.hasConfig -> "Proxy Required"
        proxyState.isProxyDown -> "Proxy Down"
        isRunning -> "Running"
        else -> "Stopped"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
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
                        Text(
                            text = cloneName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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

                // Live Proxy IP pill
                val pillColor = when {
                    !proxyState.hasConfig || proxyState.isProxyDown -> CrimsonError
                    else -> EmeraldActive
                }
                val pillLabel = when {
                    !proxyState.hasConfig -> "No Proxy"
                    proxyState.isProxyDown -> "Proxy Down"
                    proxyState.verifiedIp.isNotBlank() && proxyState.countryCode.isNotBlank() ->
                        "${proxyState.verifiedIp} • ${proxyState.countryCode}"
                    proxyState.verifiedIp.isNotBlank() -> proxyState.verifiedIp
                    else -> "Connecting..."
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(pillColor.copy(alpha = 0.14f))
                        .border(1.dp, pillColor.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .clickable { showSettings = true }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (proxyState.hasConfig && !proxyState.isProxyDown) "🟢" else "🔴",
                        style = MaterialTheme.typography.labelSmall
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

        // Slim WebView Tab Bar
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
                    onClick = { service?.webViewManager?.activeLiveWebTab?.value = 0 }
                )
                SlimTabChip(
                    label = "IG Login",
                    selected = activeTab == 1,
                    onClick = {
                        if (proxyState.hasConfig) {
                            service?.webViewManager?.openLoginTab(AppConfig.INSTAGRAM_LOGIN_URL)
                        } else {
                            showSettings = true
                        }
                    }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        if (proxyState.hasConfig) {
                            service?.webViewManager?.loadInMainTab(AppConfig.TASKS_URL)
                            service?.webViewManager?.activeLiveWebTab?.value = 0
                        }
                    }
                ) {
                    Icon(Icons.Filled.Home, contentDescription = "Home", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        if (activeTab == 1) service?.webViewManager?.viewerWebView?.reload()
                        else service?.webViewManager?.reloadMainTab()
                    }
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { isFullscreen = !isFullscreen }) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        contentDescription = "Fullscreen",
                        tint = ButtonBlueGlow,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // 2. LARGE FULL-SPACE LIVE WEBVIEW (or Proxy Required / Down overlay)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.White)
        ) {
            if (service != null && proxyState.hasConfig && !overlayActive) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { container ->
                        val wvm = service.webViewManager
                        val all = wvm.allWebViews()
                        all.forEach { wv ->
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
                        wvm.syncActiveTabPresentation(container)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Strict No-Leak Gate Overlay when NO proxy is configured yet
            if (!proxyState.hasConfig) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBackground),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = AmberWarning,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Proxy Required",
                            style = MaterialTheme.typography.titleLarge.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = "Tap Settings above to add a proxy for Clone #$slotId.\npr.social will NOT load on your real IP.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                            textAlign = TextAlign.Center
                        )
                        ShimmerGradientButton(
                            text = "Add Proxy",
                            icon = Icons.Filled.Settings,
                            onClick = { showSettings = true },
                            modifier = Modifier.testTag("clone_add_proxy_cta")
                        )
                    }
                }
            } else if (proxyState.isProxyDown) {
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
                        text = if (proxyState.hasConfig) "Start Clone" else "Add Proxy to Start",
                        icon = if (proxyState.hasConfig) Icons.Filled.PlayArrow else Icons.Filled.Settings,
                        onClick = {
                            if (proxyState.hasConfig) onStartClone(selectedHours)
                            else showSettings = true
                        },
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
        onDispose { }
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
