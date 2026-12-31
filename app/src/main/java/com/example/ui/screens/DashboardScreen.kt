package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import android.os.PowerManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.AutomationPreferences
import com.example.automation.AutomationUiState
import com.example.automation.EngineStatus
import com.example.automation.SiteExecutionMode
import com.example.config.AppConfig
import com.example.service.AutomationForegroundService
import com.example.stats.StatsRepository
import com.example.subscription.SubscriptionPackage
import com.example.subscription.SubscriptionViewModel
import com.example.ui.components.AnimatedStatCounter
import com.example.ui.components.BentoStatTile
import com.example.ui.components.HoldToStopButton
import com.example.ui.components.InstagramLogoBadge
import com.example.ui.components.ObsidianCard
import com.example.ui.components.OnboardingAnchorKeys
import com.example.ui.components.OnboardingAnchorRegistry
import com.example.ui.components.PrBrandBadge
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.StaggeredCardReveal
import com.example.ui.components.UserProfileAvatar
import com.example.ui.components.onboardingAnchor
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueGradient
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.ChipSlateBorder
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.DashboardCardColor
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.SunsetBorderBrush
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.SunsetOrange
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    subViewModel: SubscriptionViewModel,
    userEmail: String,
    userName: String = "",
    service: AutomationForegroundService? = null,
    onStartRequested: (Int) -> Unit = {},
    onStopRequested: () -> Unit = {},
    onGoToAutomation: () -> Unit,
    onboardingRegistry: OnboardingAnchorRegistry? = null
) {
    val context = LocalContext.current
    val state by subViewModel.state.collectAsStateWithLifecycle()
    val isBusy by subViewModel.isBusy.collectAsStateWithLifecycle()
    val actionMessage by subViewModel.actionMessage.collectAsStateWithLifecycle()

    val statsRepo = remember { StatsRepository.getInstance(context.applicationContext) }
    val stats by statsRepo.stats.collectAsStateWithLifecycle()
    val automationPrefs = remember { AutomationPreferences.getInstance(context.applicationContext) }
    val humanTouchSettings by automationPrefs.settings.collectAsStateWithLifecycle()
    val famsUpSettings by automationPrefs.famsUpSettings.collectAsStateWithLifecycle()

    val fallbackEngineFlow = remember { MutableStateFlow(AutomationUiState()) }
    val fallbackAlarmFlow = remember { MutableStateFlow(false) }
    val engineState by (service?.engine?.state ?: fallbackEngineFlow).collectAsStateWithLifecycle()
    val famsEngineState by (service?.famsUpEngine?.state ?: fallbackEngineFlow).collectAsStateWithLifecycle()
    val isAlarmRinging by (service?.alarmManager?.isRinging ?: fallbackAlarmFlow).collectAsStateWithLifecycle()
    val isPrActiveRunning = engineState.status != EngineStatus.IDLE
    val isFamsActiveRunning = famsEngineState.status != EngineStatus.IDLE
    val isEngineActive = isPrActiveRunning || isFamsActiveRunning
    val combinedStatus = when {
        engineState.status == EngineStatus.PAUSED_LOGIN || engineState.status == EngineStatus.PAUSED_CAPTCHA -> engineState.status
        famsEngineState.status == EngineStatus.PAUSED_LOGIN || famsEngineState.status == EngineStatus.PAUSED_CAPTCHA -> famsEngineState.status
        isEngineActive -> EngineStatus.RUNNING
        else -> EngineStatus.IDLE
    }
    val combinedStepText = when {
        !isEngineActive -> "Ready • ${famsUpSettings.siteMode.label}"
        isPrActiveRunning && isFamsActiveRunning -> "PR: ${engineState.stepText} | FamsUp: ${famsEngineState.stepText}"
        isFamsActiveRunning -> famsEngineState.stepText
        else -> engineState.stepText
    }
    val hasAnyActivePlan = state.isPlanActive || state.isFamsUpPlanActive

    val proxySummary = remember(state.syncDiagnostic) {
        val prefs = context.getSharedPreferences("pr_social_proxy_prefs", Context.MODE_PRIVATE)
        when (prefs.getString("mode", "DIRECT")) {
            "NORD_VPN" -> "Nord (${prefs.getString("nord_country_code", "US") ?: "US"})"
            "CUSTOM" -> {
                val host = prefs.getString("custom_host", "").orEmpty().trim()
                val port = prefs.getString("custom_port", "").orEmpty().trim()
                if (host.isNotEmpty() && port.isNotEmpty()) "$host:$port" else "Custom Proxy"
            }
            else -> "Direct / VPN"
        }
    }

    val lazyListState = rememberLazyListState()
    val uiScope = rememberCoroutineScope()
    val codeInputs = remember { mutableStateMapOf<String, String>() }
    var selectedPackageForBuy by remember { mutableStateOf<SubscriptionPackage?>(null) }
    var lockGuardModule by remember { mutableStateOf<String?>(null) }
    var overlayRefreshTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val overlayGranted = remember(overlayRefreshTick) { Settings.canDrawOverlays(context) }
    val ignoringBattery = remember(overlayRefreshTick) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    val diagSnap = remember(combinedStatus, overlayRefreshTick) {
        val prefs = context.getSharedPreferences("pr_social_engine_diag", Context.MODE_PRIVATE)
        val reason = prefs.getString("last_stop_reason", "").orEmpty().trim()
        val timeLabel = prefs.getString("last_stop_time_label", "").orEmpty().trim()
        reason to timeLabel
    }
    val stopDiag = remember(combinedStatus, overlayRefreshTick) {
        com.example.service.StopDiagnostics.captureHistoricalExitIfUnexpected(
            context = context,
            serviceRunning = com.example.service.AutomationForegroundService.isServiceRunning
        )
        com.example.service.StopDiagnostics.getDiagnosticSnapshot(context)
    }
    var stopDiagExpanded by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SunsetOrange,
        unfocusedBorderColor = SunsetOrange.copy(alpha = 0.35f),
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedLabelColor = TextSecondary,
        unfocusedLabelColor = TextMuted,
        cursorColor = SunsetOrange
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SunsetOrange.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        radius = size.maxDimension * 0.65f
                    )
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                StaggeredCardReveal(index = 0) {
                    ObsidianCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                UserProfileAvatar(
                                    displayNameOrEmail = userName.ifBlank { userEmail },
                                    size = 44.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = userName.ifBlank { "PR-Fams Member" },
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(visible = !actionMessage.isNullOrBlank()) {
                    ObsidianCard(
                        borderColor = SunsetOrange.copy(alpha = 0.65f),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = actionMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            ShimmerGradientButton(
                                text = "OK",
                                onClick = { subViewModel.clearMessage() },
                                minHeight = 40.dp
                            )
                        }
                    }
                }
            }

            if (!isEngineActive && stopDiag != null && stopDiag.isUnexpected) {
                item {
                    ObsidianCard(
                        borderColor = CrimsonError.copy(alpha = 0.55f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .testTag("dashboard_stop_diag_pill")
                            .clickable { stopDiagExpanded = !stopDiagExpanded }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stopDiag.shortLine,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = CrimsonError,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    maxLines = if (stopDiagExpanded) 4 else 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                ShimmerGradientButton(
                                    text = "Copy Log",
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(
                                            ClipData.newPlainText("PRSocialStopDiag", stopDiag.fullReport)
                                        )
                                        Toast.makeText(context, "Stop diagnostic copied", Toast.LENGTH_SHORT).show()
                                    },
                                    minHeight = 40.dp,
                                    testTag = "dashboard_copy_stop_log_button"
                                )
                            }
                            AnimatedVisibility(visible = stopDiagExpanded) {
                                Text(
                                    text = stopDiag.detailText.ifBlank { stopDiag.fullReport },
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                                )
                            }
                        }
                    }
                }
            }

            if (!overlayGranted || !ignoringBattery) {
                item {
                    ObsidianCard(
                        borderColor = AmberWarning.copy(alpha = 0.65f),
                        contentPadding = PaddingValues(12.dp),
                        modifier = Modifier
                            .testTag("dashboard_screen_off_permissions_card")
                            .onboardingAnchor(onboardingRegistry, OnboardingAnchorKeys.PERMISSIONS_CARD)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Enable Overlay & Unrestricted Battery for Screen-Off Mode",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = AmberWarning,
                                        fontFamily = FontFamily.SansSerif,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.sp
                                    )
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = buildString {
                                        val missing = mutableListOf<String>()
                                        if (!overlayGranted) missing.add("Display Over Other Apps")
                                        if (!ignoringBattery) missing.add("Unrestricted Battery")
                                        append("Missing: ${missing.joinToString(" & ")}. Enable for uninterrupted 24/7 background & screen-off runs.")
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!overlayGranted) {
                                    ShimmerGradientButton(
                                        text = "Grant Overlay",
                                        onClick = {
                                            runCatching {
                                                val intent = Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                                context.startActivity(intent)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        minHeight = 44.dp,
                                        testTag = "dashboard_grant_overlay_button"
                                    )
                                }
                                if (!ignoringBattery) {
                                    ShimmerGradientButton(
                                        text = "Unrestricted Battery",
                                        onClick = {
                                            val direct = runCatching {
                                                val intent = Intent(
                                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                                context.startActivity(intent)
                                            }
                                            if (direct.isFailure) {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        minHeight = 44.dp,
                                        testTag = "dashboard_grant_battery_button"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Hero Status & Earnings Card
            item {
                StaggeredCardReveal(index = 1) {
                ObsidianCard {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            SunsetOrange.copy(alpha = 0.24f),
                                            SunsetGold.copy(alpha = 0.08f),
                                            Color.Transparent
                                        )
                                    ),
                                    radius = size.width * 0.45f,
                                    center = center.copy(x = size.width * 0.8f, y = size.height * 0.35f)
                                )
                            }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    PulsingStatusDot(
                                        color = if (hasAnyActivePlan) EmeraldActive else CrimsonError,
                                        active = hasAnyActivePlan
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        val heroPlanTitle = when {
                                            state.isPlanActive && state.isFamsUpPlanActive -> "PR Social + FamsUp Active"
                                            state.isPlanActive -> state.activePackageName
                                            state.isFamsUpPlanActive -> state.activeFamsUpPackageName
                                            else -> "No Active Plan"
                                        }
                                        val heroExpiryLine = buildList {
                                            if (state.isPlanActive) add("PR: ${formatRemainingMs(state.remainingTimeMs)}")
                                            if (state.isFamsUpPlanActive) add("FamsUp: ${formatRemainingMs(state.famsUpRemainingTimeMs)}")
                                        }.joinToString(" • ").ifBlank { "Activate trial or package to automate" }
                                        Text(
                                            text = heroPlanTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = heroExpiryLine,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = if (hasAnyActivePlan) EmeraldActive else AmberWarning,
                                                fontFamily = FontFamily.SansSerif,
                                                fontWeight = FontWeight.Medium,
                                                letterSpacing = 0.sp,
                                                fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(Modifier.width(8.dp))

                                // Compact Plan Validity Badge
                                val badgeColor = if (hasAnyActivePlan) EmeraldActive else SunsetOrange
                                val badgeText = when {
                                    state.isPlanActive && state.isFamsUpPlanActive -> "DUAL ACTIVE"
                                    state.isPlanActive && state.planStatus == "trial" -> "PR TRIAL"
                                    state.isFamsUpPlanActive && state.famsUpPlanStatus == "trial" -> "FAMSUP TRIAL"
                                    hasAnyActivePlan -> "PRO ACTIVE"
                                    else -> "FREE TIER"
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(badgeColor.copy(alpha = 0.16f))
                                        .border(1.dp, badgeColor.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    if (hasAnyActivePlan) {
                                        Icon(
                                            imageVector = Icons.Filled.Verified,
                                            contentDescription = "Active",
                                            tint = badgeColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = badgeColor,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1
                                    )
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        PrBrandBadge(size = 20.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Balance",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = TextMuted,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    AnimatedStatCounter(
                                        text = stats.siteBalanceText,
                                        style = MaterialTheme.typography.headlineLarge.copy(
                                            color = SunsetGold,
                                            fontFamily = FontFamily.SansSerif,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = (-0.4).sp,
                                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                        )
                                    )
                                }

                                Spacer(Modifier.width(10.dp))

                                Column(
                                    horizontalAlignment = Alignment.End,
                                    modifier = Modifier
                                        .testTag("dashboard_pending_balance_card")
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(DashboardCardColor.copy(alpha = 0.85f))
                                        .border(1.dp, AmberWarning.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Pending Balance",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = AmberWarning,
                                            fontFamily = FontFamily.SansSerif,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.1.sp
                                        ),
                                        maxLines = 1
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    AnimatedStatCounter(
                                        text = stats.pendingBalanceText,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                        )
                                    )
                                    Text(
                                        text = "On review",
                                        style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                                        maxLines = 1
                                    )
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            // 2x2 Bento Stat Grid
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                BentoStatTile(
                                    label = "Today",
                                    value = String.format(Locale.US, "+$%.4f", stats.todayEarningsUsd),
                                    valueColor = EmeraldActive,
                                    subtitle = "Earned USD",
                                    tabularValue = true,
                                    animateValue = true,
                                    modifier = Modifier.weight(1f)
                                )
                                BentoStatTile(
                                    label = "Today IG",
                                    value = "${stats.todayIgTasks}",
                                    valueColor = SunsetGold,
                                    subtitle = "Instagram Follows",
                                    tabularValue = true,
                                    animateValue = true,
                                    leadingBadge = {
                                        InstagramLogoBadge(size = 15.dp)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val quotaLimit = humanTouchSettings.hourlyFollowLimit
                                val quotaUsed = humanTouchSettings.recentFollowsLastHour
                                val quotaValue = if (quotaLimit < 0) "$quotaUsed / ∞" else "$quotaUsed / $quotaLimit"
                                val rawProgress = if (quotaLimit > 0) {
                                    (quotaUsed.toFloat() / quotaLimit.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                val animatedQuotaFraction by animateFloatAsState(
                                    targetValue = rawProgress,
                                    animationSpec = tween(400),
                                    label = "hourly_quota_progress"
                                )
                                BentoStatTile(
                                    label = "Hourly Quota",
                                    value = quotaValue,
                                    valueColor = ButtonBlueGlow,
                                    subtitle = "${humanTouchSettings.speed.label} • ${if (humanTouchSettings.humanTouchEnabled) "HT ON" else "HT OFF"}",
                                    tabularValue = true,
                                    footer = if (quotaLimit > 0) {
                                        {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(5.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(DashboardCardColor)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(animatedQuotaFraction)
                                                        .fillMaxHeight()
                                                        .background(ButtonBlueGradient)
                                                )
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                val heroTimerValue = when {
                                    isEngineActive && (engineState.isNonStop || famsEngineState.isNonStop) -> "24/7 ∞"
                                    isEngineActive && engineState.remainingTimerMs > 0L -> formatRemainingMs(engineState.remainingTimerMs)
                                    isEngineActive && famsEngineState.remainingTimerMs > 0L -> formatRemainingMs(famsEngineState.remainingTimerMs)
                                    state.isPlanActive -> formatRemainingMs(state.remainingTimeMs)
                                    state.isFamsUpPlanActive -> formatRemainingMs(state.famsUpRemainingTimeMs)
                                    else -> "Inactive"
                                }
                                BentoStatTile(
                                    label = "Timer",
                                    value = heroTimerValue,
                                    valueColor = if (hasAnyActivePlan) TextPrimary else AmberWarning,
                                    subtitle = proxySummary,
                                    tabularValue = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                BentoStatTile(
                                    label = "PR Social",
                                    value = "PR #${stats.todayIgTasks}",
                                    valueColor = if (state.isPlanActive) EmeraldActive else TextMuted,
                                    subtitle = if (state.isPlanActive) "Plan Active" else "Locked",
                                    tabularValue = true,
                                    modifier = Modifier.weight(1f)
                                )
                                BentoStatTile(
                                    label = "FamsUpTasks",
                                    value = "FamsUp #${stats.todayFamsUpTotalTasks}",
                                    valueColor = if (state.isFamsUpPlanActive) ButtonBlueGlow else TextMuted,
                                    subtitle = "IG ${stats.todayFamsUpIgTasks} / YT ${stats.todayFamsUpYtTasks} / X ${stats.todayFamsUpXTasks}",
                                    tabularValue = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Sync: ${state.syncDiagnostic}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = TextMuted,
                                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                        }
                    }
                }
                }
            }

            // Hero Status card ends above


            if (hasAnyActivePlan) {
                item {
                    StaggeredCardReveal(index = 2) {
                    ObsidianCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                val isRestingOrCooldown = combinedStatus == EngineStatus.RUNNING && (
                                    combinedStepText.contains("Rest", ignoreCase = true) ||
                                        combinedStepText.contains("Cooldown", ignoreCase = true) ||
                                        combinedStepText.contains("checked", ignoreCase = true)
                                    )
                                val dotColor = when {
                                    isRestingOrCooldown -> AmberWarning
                                    combinedStatus == EngineStatus.RUNNING -> EmeraldActive
                                    combinedStatus == EngineStatus.PAUSED_LOGIN ||
                                        combinedStatus == EngineStatus.PAUSED_CAPTCHA -> CrimsonError
                                    else -> ButtonBlueGlow
                                }
                                PulsingStatusDot(
                                    color = dotColor,
                                    active = true
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = combinedStatus.label,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = combinedStepText,
                                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            val timerLabel = when {
                                !isEngineActive -> if (stats.selectedHours < 0) "Non-Stop ∞" else "${stats.selectedHours}H Timer"
                                engineState.isNonStop -> "24/7 ∞"
                                else -> formatRemainingMs(engineState.remainingTimerMs)
                            }
                            Text(
                                text = timerLabel,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = SunsetGold,
                                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                )
                            )
                        }

                        if (!isEngineActive && diagSnap.first.isNotBlank()) {
                            val stopReason = diagSnap.first
                            val stopTime = diagSnap.second
                            val isExpectedStop = stopReason.contains("user", ignoreCase = true) ||
                                stopReason.contains("completed", ignoreCase = true)
                            val badgeAccent = if (isExpectedStop) TextSecondary else CrimsonError
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dashboard_last_stop_badge")
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(badgeAccent.copy(alpha = 0.10f))
                                    .border(1.dp, badgeAccent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = badgeAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (stopTime.isNotBlank()) {
                                        "Last Stop ($stopTime): $stopReason"
                                    } else {
                                        "Last Stop: $stopReason"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = badgeAccent,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (!isEngineActive) {
                            Spacer(Modifier.height(12.dp))
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "SITE EXECUTION MODE",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SiteExecutionMode.entries.forEach { mode ->
                                        val selected = famsUpSettings.siteMode == mode
                                        val lockedForMode = (mode.includesFamsUp() && !state.isFamsUpPlanActive) ||
                                            (mode.includesPrSocial() && !state.isPlanActive)
                                        val chipShape = RoundedCornerShape(12.dp)
                                        val chipBorderColor by animateColorAsState(
                                            targetValue = when {
                                                selected && lockedForMode -> AmberWarning
                                                selected -> ButtonBlueLight
                                                else -> ChipSlateBorder
                                            },
                                            animationSpec = tween(180),
                                            label = "site_mode_border_${mode.id}"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .testTag("site_mode_chip_${mode.id}")
                                                .heightIn(min = 48.dp)
                                                .clip(chipShape)
                                                .background(if (selected) ButtonBlueLight.copy(alpha = 0.14f) else Color.Transparent)
                                                .border(if (selected) 2.dp else 1.dp, chipBorderColor, chipShape)
                                                .clickable { automationPrefs.setSiteExecutionMode(mode) }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                if (lockedForMode) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Lock,
                                                        contentDescription = "Locked",
                                                        tint = AmberWarning,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                                Text(
                                                    text = mode.label,
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        color = if (selected) TextPrimary else TextMuted,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (famsUpSettings.siteMode.includesFamsUp()) {
                            Spacer(Modifier.height(12.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(DashboardCardColor.copy(alpha = 0.85f))
                                    .border(1.dp, ChipSlateBorder, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "FAMSUPTASKS SUB-TASKS",
                                    style = MaterialTheme.typography.labelSmall.copy(color = ButtonBlueGlow, fontWeight = FontWeight.Bold)
                                )
                                FamsUpToggleRow(
                                    label = "IG Follow",
                                    checked = famsUpSettings.igFollowEnabled,
                                    enabled = !isEngineActive,
                                    testTag = "famsup_toggle_ig",
                                    onCheckedChange = { automationPrefs.setFamsUpIgFollowEnabled(it) }
                                )
                                FamsUpToggleRow(
                                    label = "YT Subscribe & Like",
                                    checked = famsUpSettings.ytSubLikeEnabled,
                                    enabled = !isEngineActive,
                                    testTag = "famsup_toggle_yt",
                                    onCheckedChange = { automationPrefs.setFamsUpYtSubLikeEnabled(it) }
                                )
                                FamsUpToggleRow(
                                    label = "X (Twitter) Follow",
                                    checked = famsUpSettings.xFollowEnabled,
                                    enabled = !isEngineActive,
                                    testTag = "famsup_toggle_x",
                                    onCheckedChange = { automationPrefs.setFamsUpXFollowEnabled(it) }
                                )
                            }
                        }

                        if (!isEngineActive) {
                            Spacer(Modifier.height(12.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onboardingAnchor(onboardingRegistry, OnboardingAnchorKeys.MODE_HOUR_SECTION)
                            ) {
                            Text(
                                text = "RUN DURATION",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AppConfig.HOUR_OPTIONS.forEach { hr ->
                                    val selected = stats.selectedHours == hr
                                    val label = if (hr < 0) "Non-Stop (∞)" else "${hr}H"
                                    val chipShape = RoundedCornerShape(12.dp)
                                    val chipBorderColor by animateColorAsState(
                                        targetValue = if (selected) ButtonBlueLight else ChipSlateBorder,
                                        animationSpec = tween(200),
                                        label = "hr_border_$hr"
                                    )
                                    val chipTextColor by animateColorAsState(
                                        targetValue = if (selected) ButtonBlueGlow else TextMuted,
                                        animationSpec = tween(200),
                                        label = "hr_text_$hr"
                                    )
                                    val chipScale by animateFloatAsState(
                                        targetValue = if (selected) 1.04f else 1.0f,
                                        animationSpec = tween(180),
                                        label = "hr_scale_$hr"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .testTag("hour_option_$hr")
                                            .graphicsLayer {
                                                scaleX = chipScale
                                                scaleY = chipScale
                                            }
                                            .heightIn(min = 48.dp)
                                            .clip(chipShape)
                                            .background(Color.Transparent, chipShape)
                                            .border(
                                                width = if (selected) 2.dp else 1.dp,
                                                color = chipBorderColor,
                                                shape = chipShape
                                            )
                                            .clickable { statsRepo.setSelectedHours(hr) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                color = chipTextColor,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onboardingAnchor(onboardingRegistry, OnboardingAnchorKeys.START_BUTTON),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (combinedStatus) {
                                EngineStatus.IDLE -> {
                                    ShimmerGradientButton(
                                        text = "Start (${famsUpSettings.siteMode.shortLabel} • ${if (stats.selectedHours < 0) "∞" else "${stats.selectedHours}H"})",
                                        icon = Icons.Filled.PlayArrow,
                                        onClick = {
                                            val mode = famsUpSettings.siteMode
                                            when {
                                                mode.includesFamsUp() && !state.isFamsUpPlanActive -> {
                                                    lockGuardModule = SubscriptionPackage.MODULE_FAMSUP
                                                }
                                                mode.includesPrSocial() && !state.isPlanActive -> {
                                                    lockGuardModule = SubscriptionPackage.MODULE_PR_SOCIAL
                                                }
                                                mode.includesFamsUp() && !famsUpSettings.hasAnyFamsUpTaskEnabled() -> {
                                                    Toast.makeText(
                                                        context,
                                                        "Enable at least 1 FamsUpTasks sub-task (IG, YT, or X).",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                                else -> onStartRequested(stats.selectedHours)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        testTag = "start_automation_button"
                                    )
                                }
                                EngineStatus.PAUSED_LOGIN, EngineStatus.PAUSED_CAPTCHA -> {
                                    ShimmerGradientButton(
                                        text = if (isAlarmRinging) "Stop Alarm & Resume" else "Resume Automation",
                                        icon = Icons.Filled.NotificationsOff,
                                        onClick = {
                                            service?.engine?.resumeAfterUserAction()
                                        },
                                        modifier = Modifier.weight(1f),
                                        testTag = "resume_automation_button"
                                    )
                                    HoldToStopButton(
                                        text = "Hold to Stop",
                                        onStopConfirmed = onStopRequested,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                EngineStatus.RUNNING -> {
                                    HoldToStopButton(
                                        text = "Hold to Stop Engine",
                                        onStopConfirmed = onStopRequested
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        ShimmerGradientButton(
                            text = "Open Live Web & + Browser",
                            onClick = onGoToAutomation,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "go_to_automation_button"
                        )
                    }
                    }
                }
            }

            // 2-Tab Module Switcher (PR Social | FamsUpTasks)
            item {
                SubscriptionModuleSwitcher(
                    selectedModule = state.selectedPackageModule,
                    isPrActive = state.isPlanActive,
                    isFamsUpActive = state.isFamsUpPlanActive,
                    onSelectModule = { subViewModel.selectPackageModule(it) }
                )
            }

            // 4-Hour Free Trial Card (independent per module)
            item {
                val isSelectedTrialUsed = if (state.selectedPackageModule == SubscriptionPackage.MODULE_FAMSUP) {
                    state.hasUsedTrialFamsUp
                } else {
                    state.hasUsedTrial
                }
                StaggeredCardReveal(index = 3) {
                    SubscriptionTrialCard(
                        selectedModule = state.selectedPackageModule,
                        isTrialUsed = isSelectedTrialUsed,
                        isBusy = isBusy,
                        onTrialOpened = { subViewModel.markTelegramTrialOpened(it) },
                        modifier = Modifier.onboardingAnchor(onboardingRegistry, OnboardingAnchorKeys.TRIAL_CARD)
                    )
                }
            }

            val filteredPackages = state.packages.filter { it.matchesTabModule(state.selectedPackageModule) }
            val selectedTabLabel = if (state.selectedPackageModule == SubscriptionPackage.MODULE_FAMSUP) {
                "FamsUpTasks Packages"
            } else {
                "PR Social Packages"
            }

            // Packages Header
            item(key = "packages_section_header") {
                Text(
                    text = "$selectedTabLabel (${filteredPackages.size})",
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            if (filteredPackages.isEmpty() && !state.isLoadingPackages) {
                item {
                    ObsidianCard {
                        Text(
                            text = "No active $selectedTabLabel published in Firestore yet. Tap Sync above after adding packages in your admin panel.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            items(filteredPackages, key = { it.id }) { pkg ->
                val codeValue = codeInputs[pkg.id] ?: ""
                StaggeredCardReveal(index = 4) {
                    SubscriptionPackageCard(
                        pkg = pkg,
                        codeValue = codeValue,
                        isBusy = isBusy,
                        fieldColors = fieldColors,
                        onCodeChange = { codeInputs[pkg.id] = it },
                        onActivateCode = { subViewModel.redeemCode(codeValue, pkg) },
                        onBuyClick = { selectedPackageForBuy = pkg }
                    )
                }
            }

            if (state.paymentRequests.isNotEmpty()) {
                item {
                    Text("Recent Payment Requests", style = MaterialTheme.typography.headlineSmall)
                }
                items(state.paymentRequests.take(6), key = { it.id }) { req ->
                    RecentPaymentRequestCard(req = req)
                }
            }
        }
    }

    selectedPackageForBuy?.let { pkg ->
        SubscriptionCheckoutSheet(
            pkg = pkg,
            paymentSettings = state.paymentSettings,
            isBusy = isBusy,
            fieldColors = fieldColors,
            onDismiss = { selectedPackageForBuy = null },
            onSubmit = { method, senderInput, trxIdInput, screenshotUri ->
                subViewModel.submitPayment(
                    pkg = pkg,
                    method = method,
                    senderInput = senderInput,
                    trxIdInput = trxIdInput,
                    screenshotUri = screenshotUri
                ) {
                    selectedPackageForBuy = null
                }
            }
        )
    }

    lockGuardModule?.let { requiredModule ->
        val isFamsRequired = requiredModule == SubscriptionPackage.MODULE_FAMSUP
        AlertDialog(
            onDismissRequest = { lockGuardModule = null },
            containerColor = ObsidianCardSolid,
            icon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = SunsetGold) },
            title = {
                Text(
                    text = if (isFamsRequired) "🔒 FamsUpTasks Package Required" else "🔒 PR Social Package Required",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isFamsRequired) {
                        "Your PR Social plan does not unlock FamsUpTasks. Claim the FamsUpTasks 4H trial or activate a FamsUp/Combo package first."
                    } else {
                        "Your FamsUpTasks plan does not unlock PR Social. Claim the PR Social 4H trial or activate a PR Social/Combo package first."
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                )
            },
            confirmButton = {
                ShimmerGradientButton(
                    text = if (isFamsRequired) "Go to FamsUp Packages" else "Go to PR Social Packages",
                    onClick = {
                        lockGuardModule = null
                        subViewModel.selectPackageModule(requiredModule)
                        uiScope.launch {
                            lazyListState.animateScrollToItem(4)
                        }
                    },
                    testTag = "lock_guard_go_packages"
                )
            },
            dismissButton = {
                TextButton(onClick = { lockGuardModule = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (isAlarmRinging && hasAnyActivePlan) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = ObsidianCardSolid,
            icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = CrimsonError) },
            title = { Text("Action Required / Captcha Alert", color = TextPrimary) },
            text = {
                Text(
                    combinedStepText,
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary)
                )
            },
            confirmButton = {
                ShimmerGradientButton(
                    text = "Stop Alarm & Resume",
                    onClick = {
                        service?.engine?.resumeAfterUserAction()
                    }
                )
            }
        )
    }
}

@Composable
private fun FamsUpToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = if (checked) TextPrimary else TextMuted,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal
            )
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = ButtonBlueLight,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ObsidianCardSolid
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

private fun formatRemainingMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val days = totalSec / 86_400L
    val hours = (totalSec % 86_400L) / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (days > 0) {
        String.format(Locale.US, "%dd %02dh %02dm", days, hours, mins)
    } else {
        String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
    }
}
