package com.example.ui.screens

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.EngineStatus
import com.example.automation.WebViewManager
import com.example.clone.CloneManagerDialog
import com.example.clone.CloneProfileRepository
import com.example.clone.MAX_CLONE_SLOTS
import com.example.config.AppConfig
import com.example.service.AutomationForegroundService
import com.example.stats.StatsRepository
import com.example.subscription.SubscriptionViewModel
import com.example.ui.components.InstagramLogoBadge
import com.example.ui.components.ObsidianCard
import com.example.ui.components.OnboardingAnchorKeys
import com.example.ui.components.OnboardingAnchorRegistry
import com.example.ui.components.PrBrandBadge
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.onboardingAnchor
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.DashboardCardColor
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetBorderBrush
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun AutomationScreen(
    service: AutomationForegroundService?,
    subViewModel: SubscriptionViewModel,
    statsRepo: StatsRepository,
    onStartRequested: (Int) -> Unit,
    onStopRequested: () -> Unit,
    onRequirePlan: () -> Unit,
    onboardingRegistry: OnboardingAnchorRegistry? = null
) {
    val subState by subViewModel.state.collectAsStateWithLifecycle()
    val stats by statsRepo.stats.collectAsStateWithLifecycle()

    if (!subState.isPlanActive) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground)
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            ObsidianCard(
                modifier = Modifier.widthIn(max = 460.dp),
                contentPadding = PaddingValues(22.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(ObsidianCardSolid)
                            .border(1.dp, SunsetBorderBrush, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Plan Required",
                            tint = SunsetGold,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "Plan Required",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Activate your 4-Hour Free Trial or a Package on Dashboard to use Automation",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    ShimmerGradientButton(
                        text = "Go to Dashboard",
                        icon = Icons.Filled.Dashboard,
                        onClick = onRequirePlan,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "locked_go_to_dashboard_button"
                    )
                }
            }
        }
        return
    }

    if (service == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground),
            contentAlignment = Alignment.Center
        ) {
            Text("Connecting to 24/7 Engine Service...", style = MaterialTheme.typography.titleMedium)
        }
        return
    }

    val engineState by service.engine.state.collectAsStateWithLifecycle()
    val isAlarmRinging by service.alarmManager.isRinging.collectAsStateWithLifecycle()
    val activeTab by service.webViewManager.activeLiveWebTab.collectAsStateWithLifecycle()
    val isIgViewerOpen by service.webViewManager.isIgViewerOpen.collectAsStateWithLifecycle()
    val viewerVersion by service.webViewManager.viewerVersion.collectAsStateWithLifecycle()
    val overlayActive by service.overlayActive.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var isFullscreen by remember { mutableStateOf(false) }
    var showCloneManager by remember { mutableStateOf(false) }
    var cloneCount by remember { mutableIntStateOf(CloneProfileRepository.loadProfiles(context).size) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                cloneCount = CloneProfileRepository.loadProfiles(context).size
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
    }

    val isRunningOrPaused = engineState.status != EngineStatus.IDLE

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .padding(if (isFullscreen) 4.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!isFullscreen) {
            ObsidianCard(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                animateSize = false
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        val combinedStatus = engineState.status
                        val dotColor = when (combinedStatus) {
                            EngineStatus.RUNNING -> EmeraldActive
                            EngineStatus.PAUSED_LOGIN, EngineStatus.PAUSED_CAPTCHA -> CrimsonError
                            EngineStatus.IDLE -> AmberWarning
                        }
                        PulsingStatusDot(
                            color = dotColor,
                            active = combinedStatus == EngineStatus.RUNNING
                        )
                        Spacer(Modifier.width(8.dp))
                        PrBrandBadge(size = 20.dp)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "IG • ${combinedStatus.label}",
                                style = MaterialTheme.typography.labelLarge.copy(color = TextPrimary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = engineState.stepText,
                                style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = stats.siteBalanceText,
                            style = MaterialTheme.typography.labelLarge.copy(
                                color = SunsetGold,
                                fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                            )
                        )
                        val timerLabel = when {
                            !isRunningOrPaused -> if (stats.selectedHours < 0) "Non-Stop ∞" else "${stats.selectedHours}H Timer"
                            engineState.isNonStop -> "24/7 ∞"
                            else -> formatCountdown(engineState.remainingTimerMs)
                        }
                        Text(
                            text = timerLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                            )
                        )
                    }
                }
            }

            // Isolated Multi-Process Automation Clones entry (moved from Dashboard to Automation)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("automation_clones_btn")
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DashboardCardColor)
                    .border(1.dp, ButtonBlueLight.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .clickable { showCloneManager = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = "Automation Clones",
                        tint = ButtonBlueGlow,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Clones ($cloneCount/$MAX_CLONE_SLOTS)",
                            style = MaterialTheme.typography.labelLarge.copy(
                                color = ButtonBlueGlow,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = if (cloneCount == 0) {
                                "Tap to add isolated clone accounts"
                            } else {
                                "Tap to open, add or manage clones"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open Clone Manager",
                    tint = ButtonBlueGlow,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Dynamic Browser-Like Tab Strip (PR Social + dynamic closable Instagram viewer tab)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DynamicBrowserTabPill(
                label = "PR Social",
                selected = activeTab == 0,
                closable = false,
                badge = { PrBrandBadge(size = 16.dp) },
                onSelect = { service.webViewManager.activeLiveWebTab.value = 0 },
                onClose = {},
                testTag = "live_web_tab_ig_main",
                modifier = Modifier.onboardingAnchor(onboardingRegistry, OnboardingAnchorKeys.LIVE_TAB_PR_SOCIAL)
            )
            if (isIgViewerOpen) {
                DynamicBrowserTabPill(
                    label = "Instagram",
                    selected = activeTab == 1,
                    closable = true,
                    badge = { InstagramLogoBadge(size = 16.dp) },
                    onSelect = { service.webViewManager.activeLiveWebTab.value = 1 },
                    onClose = { service.webViewManager.closeViewerTab("IG") },
                    testTag = "live_web_tab_ig_viewer"
                )
            }

            Box(
                modifier = Modifier.onboardingAnchor(onboardingRegistry, OnboardingAnchorKeys.LIVE_LOGIN_BUTTONS)
            ) {
                ShimmerGradientButton(
                    text = "IG Login",
                    icon = Icons.Filled.Login,
                    onClick = { service.webViewManager.openLoginTab("IG") },
                    minHeight = 40.dp,
                    testTag = "live_web_login_helper"
                )
            }

            ShimmerGradientButton(
                text = "",
                icon = Icons.Filled.Home,
                onClick = {
                    if (activeTab == 1) {
                        service.webViewManager.loadInViewerTab(AppConfig.INSTAGRAM_LOGIN_URL)
                    } else {
                        service.webViewManager.loadInMainTab(AppConfig.TARGET_URL)
                    }
                },
                minHeight = 40.dp,
                testTag = "live_web_home"
            )
            ShimmerGradientButton(
                text = "",
                icon = Icons.Filled.Refresh,
                onClick = {
                    if (activeTab == 1) {
                        service.webViewManager.viewerWebView.reload()
                    } else {
                        service.webViewManager.mainWebView.reload()
                    }
                },
                minHeight = 40.dp,
                testTag = "live_web_reload"
            )
            ShimmerGradientButton(
                text = "",
                icon = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                onClick = { isFullscreen = !isFullscreen },
                minHeight = 40.dp,
                testTag = "live_web_fullscreen"
            )
        }

        // Strictly isolated Zero-Blink PersistentWebViewHost (PR Social + Instagram viewer)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, SunsetBorderBrush, RoundedCornerShape(14.dp))
        ) {
            PersistentWebViewHost(
                webViewManager = service.webViewManager,
                activeTab = activeTab,
                viewerVersion = viewerVersion,
                overlayActive = overlayActive,
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (isAlarmRinging) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = ObsidianCardSolid,
            icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = CrimsonError) },
            title = { Text("Action Required / Captcha Alert", color = TextPrimary) },
            text = {
                Text(
                    engineState.stepText,
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary)
                )
            },
            confirmButton = {
                ShimmerGradientButton(
                    text = "Stop Alarm & Resume",
                    onClick = {
                        service.engine.resumeAfterUserAction()
                    }
                )
            }
        )
    }

    if (showCloneManager) {
        CloneManagerDialog(
            onDismiss = {
                showCloneManager = false
                cloneCount = CloneProfileRepository.loadProfiles(context).size
            },
            onProfilesChanged = {
                cloneCount = CloneProfileRepository.loadProfiles(context).size
            }
        )
    }
}

@Composable
private fun DynamicBrowserTabPill(
    label: String,
    selected: Boolean,
    closable: Boolean,
    badge: @Composable () -> Unit,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) ButtonBlueLight.copy(alpha = 0.24f) else ObsidianCardSolid)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) ButtonBlueGlow else ButtonBlueLight.copy(alpha = 0.30f),
                shape = shape
            )
            .clickable(onClick = onSelect)
            .padding(start = 10.dp, end = if (closable) 2.dp else 10.dp)
            .height(40.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        badge()
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                color = if (selected) Color.White else TextSecondary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            maxLines = 1
        )
        if (closable) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close $label tab",
                    tint = TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun PersistentWebViewHost(
    webViewManager: WebViewManager,
    activeTab: Int,
    viewerVersion: Int,
    overlayActive: Boolean,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            FrameLayout(ctx).apply {
                webViewManager.allWebViews().forEach { wv ->
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    addView(
                        wv,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            }
        },
        update = { container ->
            val expected = webViewManager.allWebViews()
            expected.forEach { wv ->
                if (wv.parent !== container) {
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    container.addView(
                        wv,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            }
            for (i in container.childCount - 1 downTo 0) {
                val child = container.getChildAt(i)
                if (expected.none { it === child }) {
                    container.removeViewAt(i)
                }
            }
            expected.forEach { wv ->
                wv.isClickable = true
                wv.isFocusable = true
                wv.isFocusableInTouchMode = true
            }
            webViewManager.syncActiveTabPresentation(container)
            @Suppress("UNUSED_EXPRESSION")
            activeTab
            @Suppress("UNUSED_EXPRESSION")
            viewerVersion
            @Suppress("UNUSED_EXPRESSION")
            overlayActive
        }
    )
}

private fun formatCountdown(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}
