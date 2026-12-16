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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import coil.compose.AsyncImage
import com.example.automation.AutomationPreferences
import com.example.automation.AutomationUiState
import com.example.automation.EngineStatus
import com.example.config.AppConfig
import com.example.service.AutomationForegroundService
import com.example.stats.StatsRepository
import com.example.subscription.PaymentMethod
import com.example.subscription.SubscriptionPackage
import com.example.subscription.SubscriptionViewModel
import com.example.ui.components.AnimatedDialogEntrance
import com.example.ui.components.AnimatedStatCounter
import com.example.ui.components.BentoStatTile
import com.example.ui.components.HoldToStopButton
import com.example.ui.components.InstagramLogoBadge
import com.example.ui.components.ObsidianCard
import com.example.ui.components.PaymentMethodBadge
import com.example.ui.components.PrBrandBadge
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.StaggeredCardReveal
import com.example.ui.components.UserProfileAvatar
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
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    subViewModel: SubscriptionViewModel,
    userEmail: String,
    userName: String = "",
    service: AutomationForegroundService? = null,
    onStartRequested: (Int) -> Unit = {},
    onStopRequested: () -> Unit = {},
    onGoToAutomation: () -> Unit
) {
    val context = LocalContext.current
    val state by subViewModel.state.collectAsStateWithLifecycle()
    val isBusy by subViewModel.isBusy.collectAsStateWithLifecycle()
    val actionMessage by subViewModel.actionMessage.collectAsStateWithLifecycle()

    val statsRepo = remember { StatsRepository.getInstance(context.applicationContext) }
    val stats by statsRepo.stats.collectAsStateWithLifecycle()
    val automationPrefs = remember { AutomationPreferences.getInstance(context.applicationContext) }
    val humanTouchSettings by automationPrefs.settings.collectAsStateWithLifecycle()

    val fallbackEngineFlow = remember { MutableStateFlow(AutomationUiState()) }
    val fallbackAlarmFlow = remember { MutableStateFlow(false) }
    val engineState by (service?.engine?.state ?: fallbackEngineFlow).collectAsStateWithLifecycle()
    val isAlarmRinging by (service?.alarmManager?.isRinging ?: fallbackAlarmFlow).collectAsStateWithLifecycle()
    val isEngineActive = engineState.status != EngineStatus.IDLE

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

    val codeInputs = remember { mutableStateMapOf<String, String>() }
    var selectedPackageForBuy by remember { mutableStateOf<SubscriptionPackage?>(null) }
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
                                        text = userName.ifBlank { "PR Social Member" },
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

            if (!overlayGranted) {
                item {
                    ObsidianCard(
                        borderColor = AmberWarning.copy(alpha = 0.65f),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Enable Screen-Off 24/7 Overlay",
                                    style = MaterialTheme.typography.titleMedium.copy(color = AmberWarning)
                                )
                                Text(
                                    text = "Grant Display Over Other Apps so automation continues smoothly when screen is locked or app is minimized.",
                                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            ShimmerGradientButton(
                                text = "Grant",
                                onClick = {
                                    runCatching {
                                        val intent = Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                        context.startActivity(intent)
                                    }
                                },
                                minHeight = 44.dp,
                                testTag = "dashboard_grant_overlay_button"
                            )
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
                                        color = if (state.isPlanActive) EmeraldActive else CrimsonError,
                                        active = state.isPlanActive
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = if (state.isPlanActive) state.activePackageName else "No Active Plan",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (state.isPlanActive) {
                                                "Expires in ${formatRemainingMs(state.remainingTimeMs)}"
                                            } else {
                                                "Activate trial or package to automate"
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = if (state.isPlanActive) EmeraldActive else AmberWarning,
                                                fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(Modifier.width(8.dp))

                                // Compact Plan Validity Badge
                                val badgeColor = if (state.isPlanActive) EmeraldActive else SunsetOrange
                                val badgeText = when {
                                    state.isPlanActive && state.planStatus == "trial" -> "4H TRIAL"
                                    state.isPlanActive -> "PRO ACTIVE"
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
                                    if (state.isPlanActive) {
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

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PrBrandBadge(size = 20.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "SITE BALANCE",
                                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                                )
                            }
                            AnimatedStatCounter(
                                text = stats.siteBalanceText,
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    color = SunsetGold,
                                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                )
                            )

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
                                    label = "Follows",
                                    value = "${stats.todayTasks}",
                                    valueColor = SunsetGold,
                                    subtitle = "All-time: ${stats.totalTasks}",
                                    tabularValue = true,
                                    animateValue = true,
                                    leadingBadge = { InstagramLogoBadge(size = 16.dp) },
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
                                    isEngineActive && engineState.isNonStop -> "24/7 ∞"
                                    isEngineActive -> formatRemainingMs(engineState.remainingTimerMs)
                                    state.isPlanActive -> formatRemainingMs(state.remainingTimeMs)
                                    else -> "Inactive"
                                }
                                BentoStatTile(
                                    label = "Timer",
                                    value = heroTimerValue,
                                    valueColor = if (state.isPlanActive) TextPrimary else AmberWarning,
                                    subtitle = proxySummary,
                                    tabularValue = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Sync: ${state.syncDiagnostic} • Offset ${state.serverTimeOffsetMs}ms",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = TextMuted,
                                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                        }
                    }
                }
                }
            }

            // Video-Like Looping Workflow Storyboard Card (~160.dp)
            item {
                StaggeredCardReveal(index = 2) {
                    DashboardWorkflowAnimationCard(
                        isRunning = engineState.status == EngineStatus.RUNNING
                    )
                }
            }

            if (state.isPlanActive) {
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
                                val isRestingOrCooldown = engineState.status == EngineStatus.RUNNING && (
                                    engineState.stepText.contains("Rest", ignoreCase = true) ||
                                        engineState.stepText.contains("Cooldown", ignoreCase = true) ||
                                        engineState.stepText.contains("checked", ignoreCase = true)
                                    )
                                val dotColor = when {
                                    isRestingOrCooldown -> AmberWarning
                                    engineState.status == EngineStatus.RUNNING -> EmeraldActive
                                    engineState.status == EngineStatus.PAUSED_LOGIN ||
                                        engineState.status == EngineStatus.PAUSED_CAPTCHA -> CrimsonError
                                    else -> ButtonBlueGlow
                                }
                                PulsingStatusDot(
                                    color = dotColor,
                                    active = true
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = engineState.status.label,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = engineState.stepText,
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

                        if (!isEngineActive) {
                            Spacer(Modifier.height(12.dp))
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
                                    val label = if (hr < 0) "Non-Stop" else "${hr}H"
                                    val chipShape = RoundedCornerShape(12.dp)
                                    val chipBorderColor by animateColorAsState(
                                        targetValue = if (selected) ButtonBlueLight else ChipSlateBorder,
                                        animationSpec = tween(200),
                                        label = "hr_border_$hr"
                                    )
                                    val chipTextColor by animateColorAsState(
                                        targetValue = if (selected) Color.White else TextMuted,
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

                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (engineState.status) {
                                EngineStatus.IDLE -> {
                                    ShimmerGradientButton(
                                        text = "Start Automation (${if (stats.selectedHours < 0) "∞" else "${stats.selectedHours}H"})",
                                        icon = Icons.Filled.PlayArrow,
                                        onClick = { onStartRequested(stats.selectedHours) },
                                        modifier = Modifier.fillMaxWidth(),
                                        testTag = "start_automation_button"
                                    )
                                }
                                EngineStatus.PAUSED_LOGIN, EngineStatus.PAUSED_CAPTCHA -> {
                                    ShimmerGradientButton(
                                        text = if (isAlarmRinging) "Stop Alarm & Resume" else "Resume Automation",
                                        icon = Icons.Filled.NotificationsOff,
                                        onClick = { service?.engine?.resumeAfterUserAction() },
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
                            text = "Open PR Social Live Web",
                            onClick = onGoToAutomation,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "go_to_automation_button"
                        )
                    }
                    }
                }
            }

            // 4-Hour Free Trial Card
            item {
                StaggeredCardReveal(index = 3) {
                val trialGlowTransition = rememberInfiniteTransition(label = "trial_badge_glow")
                val trialBadgePulse by trialGlowTransition.animateFloat(
                    initialValue = 1.0f,
                    targetValue = if (state.hasUsedTrial) 1.0f else 1.06f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1400, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "trial_pulse"
                )
                val trialGlowAlpha by trialGlowTransition.animateFloat(
                    initialValue = 0.14f,
                    targetValue = if (state.hasUsedTrial) 0.14f else 0.34f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1400, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "trial_alpha"
                )
                ObsidianCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .graphicsLayer {
                                    scaleX = trialBadgePulse
                                    scaleY = trialBadgePulse
                                }
                                .clip(RoundedCornerShape(12.dp))
                                .background(SunsetOrange.copy(alpha = trialGlowAlpha))
                                .border(1.dp, SunsetBorderBrush, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CardGiftcard,
                                contentDescription = null,
                                tint = SunsetGold,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("4-Hour Free Trial", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "1 Device = 1 Trial Ever • Join @autoearn25 & return to activate",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    ShimmerGradientButton(
                        text = if (state.hasUsedTrial) "Trial Already Claimed on Device" else "Claim 4-Hour Free Trial",
                        enabled = !state.hasUsedTrial && !isBusy,
                        onClick = {
                            subViewModel.markTelegramTrialOpened()
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.TELEGRAM_TRIAL_URL))
                                context.startActivity(intent)
                            }.onFailure {
                                Toast.makeText(context, "Unable to open Telegram link.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "claim_trial_button"
                    )
                }
                }
            }

            // Packages Header
            item {
                Text(
                    text = "Subscription Packages (${state.packages.size})",
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            if (state.packages.isEmpty() && !state.isLoadingPackages) {
                item {
                    ObsidianCard {
                        Text(
                            text = "No active packages published in Firestore yet. Tap Sync above after adding packages in your admin panel.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            items(state.packages, key = { it.id }) { pkg ->
                val codeValue = codeInputs[pkg.id] ?: ""
                StaggeredCardReveal(index = 4) {
                ObsidianCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pkg.name, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(pkg.description, style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = pkg.formattedBdt(),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    color = SunsetGold,
                                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                )
                            )
                            Text(
                                text = "${pkg.formattedUsdOrCents()} • ${pkg.durationDays}d",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Secret Activation Code Box per package
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = codeValue,
                            onValueChange = { codeInputs[pkg.id] = it },
                            label = { Text("Secret Activation Code") },
                            leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null, tint = SunsetOrange) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("activation_code_input_${pkg.id}")
                        )
                        ShimmerGradientButton(
                            text = "Activate",
                            onClick = { subViewModel.redeemCode(codeValue, pkg) },
                            enabled = codeValue.isNotBlank() && !isBusy,
                            minHeight = 52.dp,
                            testTag = "activate_code_button_${pkg.id}"
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    ShimmerGradientButton(
                        text = "Buy Now • ${pkg.formattedBdt()} (${pkg.formattedUsdOrCents()})",
                        icon = Icons.Filled.ShoppingBag,
                        onClick = { selectedPackageForBuy = pkg },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "buy_package_button_${pkg.id}"
                    )
                }
                }
            }

            if (state.paymentRequests.isNotEmpty()) {
                item {
                    Text("Recent Payment Requests", style = MaterialTheme.typography.headlineSmall)
                }
                items(state.paymentRequests.take(6), key = { it.id }) { req ->
                    val statusColor = when (req.status.lowercase()) {
                        "approved", "accepted", "active", "verified", "completed", "success" -> EmeraldActive
                        "rejected", "declined" -> CrimsonError
                        else -> AmberWarning
                    }
                    ObsidianCard(contentPadding = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(req.packageName, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "${req.method.uppercase()} • TrxID: ${req.trxId}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (req.status.lowercase() in listOf("rejected", "declined") && req.rejectReason.isNotBlank()) {
                                    Text(
                                        text = "Reason: ${req.rejectReason}",
                                        style = MaterialTheme.typography.bodySmall.copy(color = CrimsonError)
                                    )
                                }
                            }
                            Text(
                                text = req.status.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = statusColor,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    selectedPackageForBuy?.let { pkg ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var method by remember { mutableStateOf(PaymentMethod.BKASH) }
        var senderInput by remember { mutableStateOf("") }
        var trxIdInput by remember { mutableStateOf("") }
        var screenshotUri by remember { mutableStateOf<Uri?>(null) }

        val photoPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) screenshotUri = uri
        }

        ModalBottomSheet(
            onDismissRequest = { selectedPackageForBuy = null },
            sheetState = sheetState,
            containerColor = ObsidianCardSolid
        ) {
            AnimatedDialogEntrance {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Checkout • ${pkg.name}", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "Amount: ${pkg.formattedBdt()} (${pkg.formattedUsdOrCents()}) • ${pkg.durationDays} Days",
                    style = MaterialTheme.typography.labelSmall
                )

                // Method Selector Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaymentMethod.entries.forEach { pm ->
                        ShimmerGradientButton(
                            text = if (method == pm) "✓ ${pm.displayName}" else pm.displayName,
                            leadingBadge = { PaymentMethodBadge(method = pm, size = 18.dp) },
                            onClick = { method = pm },
                            modifier = Modifier.weight(1f),
                            minHeight = 46.dp,
                            testTag = "pay_method_${pm.id}"
                        )
                    }
                }

                // Account Number / ID Copy Card with smooth crossfade on method change
                AnimatedContent(
                    targetState = method,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140)) using SizeTransform(clip = false)
                    },
                    label = "checkout_method_card"
                ) { activeMethod ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ObsidianCardElevated)
                            .border(1.dp, SunsetBorderBrush, RoundedCornerShape(14.dp))
                            .padding(14.dp)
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
                                val accountNumber = state.paymentSettings.numberFor(activeMethod)
                                PaymentMethodBadge(method = activeMethod, size = 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(activeMethod.accountLabel, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = accountNumber,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            color = SunsetGold,
                                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                                        )
                                    )
                                    Text(
                                        text = if (activeMethod == PaymentMethod.BINANCE) {
                                            "Send exact ${pkg.formattedUsdOrCents()}"
                                        } else {
                                            "Send exact ${pkg.formattedBdt()} (${pkg.formattedUsdOrCents()})"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(color = EmeraldActive)
                                    )
                                    if (state.paymentSettings.paymentNote.isNotBlank()) {
                                        Text(
                                            text = state.paymentSettings.paymentNote,
                                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                                        )
                                    }
                                }
                            }
                            val copyNumber = state.paymentSettings.numberFor(activeMethod)
                            ShimmerGradientButton(
                                text = "Copy",
                                icon = Icons.Filled.ContentCopy,
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText(activeMethod.displayName, copyNumber))
                                    Toast.makeText(context, "Copied $copyNumber", Toast.LENGTH_SHORT).show()
                                },
                                minHeight = 44.dp
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = senderInput,
                    onValueChange = { senderInput = it },
                    label = {
                        Text(if (method == PaymentMethod.BINANCE) "Your Binance Pay ID / Email" else "Sender Number")
                    },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = trxIdInput,
                    onValueChange = { trxIdInput = it },
                    label = {
                        Text(if (method == PaymentMethod.BINANCE) "Binance Order / Reference ID" else "Unique TrxID")
                    },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                if (method == PaymentMethod.BINANCE) {
                    ShimmerGradientButton(
                        text = if (screenshotUri == null) "Select Binance Payment Screenshot" else "Change Screenshot",
                        icon = Icons.Filled.Image,
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "pick_binance_screenshot"
                    )
                    if (screenshotUri != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = screenshotUri,
                                contentDescription = "Selected payment screenshot",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EmeraldActive)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Screenshot ready (auto-compressed <150KB)",
                                style = MaterialTheme.typography.bodyMedium.copy(color = EmeraldActive)
                            )
                        }
                    }
                }

                ShimmerGradientButton(
                    text = "Submit ${method.displayName} Payment",
                    isLoading = isBusy,
                    onClick = {
                        subViewModel.submitPayment(
                            pkg = pkg,
                            method = method,
                            senderInput = senderInput,
                            trxIdInput = trxIdInput,
                            screenshotUri = screenshotUri
                        ) {
                            selectedPackageForBuy = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "submit_payment_button"
                )

                Spacer(Modifier.height(16.dp))
            }
            }
        }
    }

    if (isAlarmRinging && state.isPlanActive) {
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
                    onClick = { service?.engine?.resumeAfterUserAction() }
                )
            }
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

@Composable
private fun DashboardWorkflowAnimationCard(
    isRunning: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "dashboard_workflow_loop")
    val progress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "workflow_progress"
    )

    val sceneIndex = when {
        progress < 0.25f -> 0
        progress < 0.52f -> 1
        progress < 0.80f -> 2
        else -> 3
    }

    val sceneLabel = when (sceneIndex) {
        0 -> "01 • CATEGORY SCAN"
        1 -> "02 • HUMAN TOUCH FOLLOW"
        2 -> "03 • WALLET TRANSFER"
        else -> "04 • 24/7 ENGINE PULSE"
    }

    val cardBg = Color(0xFF0A1120)
    val borderBlue = Color(0xFF2563EB)
    val cyanLaser = Color(0xFF38BDF8)
    val cardShape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(164.dp)
            .testTag("dashboard_workflow_animation_card")
            .clip(cardShape)
            .background(cardBg)
            .border(1.dp, borderBlue.copy(alpha = 0.52f), cardShape)
            .drawBehind {
                val auroraX = size.width * (0.22f + 0.56f * progress)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            borderBlue.copy(alpha = 0.22f),
                            cyanLaser.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    ),
                    radius = size.width * 0.55f,
                    center = Offset(auroraX, size.height * 0.45f)
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top micro-header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    PulsingStatusDot(
                        color = if (isRunning) EmeraldActive else cyanLaser,
                        active = true
                    )
                    Text(
                        text = sceneLabel,
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = cyanLaser,
                        letterSpacing = 0.8.sp,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(borderBlue.copy(alpha = 0.18f))
                        .border(1.dp, borderBlue.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (isRunning) "LIVE FLOW" else "AUTO DEMO",
                        fontFamily = FontFamily.SansSerif,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }

            // Center 4-scene animated stage with smooth crossfade transitions
            AnimatedContent(
                targetState = sceneIndex,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 14 }) togetherWith
                        (fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { -it / 14 })
                },
                label = "workflow_scene_transition",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { activeScene ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    when (activeScene) {
                    0 -> {
                        val t = (progress / 0.25f).coerceIn(0f, 1f)
                        val igLocked = t >= 0.48f
                        val lockRingScale = if (igLocked) {
                            1f + ((t - 0.48f) / 0.52f) * 0.45f
                        } else 1f
                        val lockRingAlpha = if (igLocked) {
                            (1f - (t - 0.48f) / 0.52f).coerceIn(0f, 1f)
                        } else 0f

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(58.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // All chip
                                    Box(
                                        modifier = Modifier
                                            .size(width = 52.dp, height = 46.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF131D35))
                                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "All",
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextMuted
                                        )
                                    }

                                    // Instagram category tile with pulse lock ring
                                    Box(contentAlignment = Alignment.Center) {
                                        if (igLocked) {
                                            Box(
                                                modifier = Modifier
                                                    .size(54.dp)
                                                    .graphicsLayer {
                                                        scaleX = lockRingScale
                                                        scaleY = lockRingScale
                                                        alpha = lockRingAlpha
                                                    }
                                                    .border(2.dp, cyanLaser, RoundedCornerShape(14.dp))
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(width = 62.dp, height = 50.dp)
                                                .graphicsLayer {
                                                    val s = if (igLocked) 1.07f else 1f
                                                    scaleX = s
                                                    scaleY = s
                                                }
                                                .clip(RoundedCornerShape(13.dp))
                                                .background(if (igLocked) Color(0xFF132447) else Color(0xFF131D35))
                                                .border(
                                                    width = if (igLocked) 1.6.dp else 1.dp,
                                                    color = if (igLocked) cyanLaser else Color.White.copy(alpha = 0.14f),
                                                    shape = RoundedCornerShape(13.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            InstagramLogoBadge(size = 28.dp)
                                        }
                                    }

                                    // TG chip
                                    Box(
                                        modifier = Modifier
                                            .size(width = 52.dp, height = 46.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF131D35))
                                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "TG",
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextMuted
                                        )
                                    }
                                }

                                // Sweeping cyan laser scanner line across tiles
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val scanX = size.width * (0.14f + 0.72f * (t / 0.56f).coerceIn(0f, 1f))
                                    val beamAlpha = if (t < 0.65f) 0.9f else (1f - (t - 0.65f) / 0.35f).coerceIn(0f, 1f)
                                    drawLine(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                cyanLaser.copy(alpha = beamAlpha),
                                                Color.White.copy(alpha = beamAlpha * 0.9f),
                                                cyanLaser.copy(alpha = beamAlpha),
                                                Color.Transparent
                                            )
                                        ),
                                        start = Offset(scanX, 0f),
                                        end = Offset(scanX, size.height),
                                        strokeWidth = 3.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                            Text(
                                text = if (igLocked) "Instagram Logo Locked ✓" else "Detecting IG Tasks...",
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (igLocked) EmeraldActive else TextSecondary
                            )
                        }
                    }

                    1 -> {
                        val t = ((progress - 0.25f) / 0.27f).coerceIn(0f, 1f)
                        val tapped = t >= 0.45f
                        val rippleProgress = if (tapped) ((t - 0.45f) / 0.55f).coerceIn(0f, 1f) else 0f
                        val buttonBounce = when {
                            t in 0.40f..0.48f -> 0.90f
                            t in 0.48f..0.60f -> 1.06f
                            else -> 1f
                        }

                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF111B33))
                                    .border(1.dp, borderBlue.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    InstagramLogoBadge(size = 32.dp)
                                    Column {
                                        Text(
                                            text = "@creator_studio",
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = if (tapped) "Human tap verified" else "Opening IG profile...",
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 11.sp,
                                            color = if (tapped) EmeraldActive else TextMuted
                                        )
                                    }
                                }

                                Box(contentAlignment = Alignment.Center) {
                                    // Dual expanding ripple rings on tap
                                    if (tapped) {
                                        val s1 = 0.4f + 1.3f * rippleProgress
                                        val a1 = (1f - rippleProgress).coerceIn(0f, 1f) * 0.7f
                                        val r2 = (rippleProgress - 0.16f).coerceIn(0f, 1f)
                                        val s2 = 0.4f + 1.3f * r2
                                        val a2 = (1f - r2).coerceIn(0f, 1f) * 0.45f
                                        Box(
                                            modifier = Modifier
                                                .size(width = 78.dp, height = 30.dp)
                                                .graphicsLayer {
                                                    scaleX = s1
                                                    scaleY = s1
                                                    alpha = a1
                                                }
                                                .border(1.5.dp, EmeraldActive, RoundedCornerShape(999.dp))
                                        )
                                        if (r2 > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 78.dp, height = 30.dp)
                                                    .graphicsLayer {
                                                        scaleX = s2
                                                        scaleY = s2
                                                        alpha = a2
                                                    }
                                                    .border(1.dp, cyanLaser, RoundedCornerShape(999.dp))
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .graphicsLayer {
                                                scaleX = buttonBounce
                                                scaleY = buttonBounce
                                            }
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(
                                                if (tapped) EmeraldActive.copy(alpha = 0.22f)
                                                else borderBlue
                                            )
                                            .border(
                                                1.dp,
                                                if (tapped) EmeraldActive else cyanLaser.copy(alpha = 0.6f),
                                                RoundedCornerShape(999.dp)
                                            )
                                            .padding(horizontal = 13.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (tapped) "Following ✓" else "Follow",
                                            fontFamily = FontFamily.SansSerif,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (tapped) EmeraldActive else Color.White
                                        )
                                    }
                                }
                            }

                            // Animated gliding cursor/finger approaching Follow pill
                            val cursorApproach = (t / 0.44f).coerceIn(0f, 1f)
                            val cursorAlpha = if (t < 0.72f) 1f else (1f - (t - 0.72f) / 0.28f).coerceIn(0f, 1f)
                            Icon(
                                imageVector = Icons.Filled.TouchApp,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 26.dp, bottom = 4.dp)
                                    .size(20.dp)
                                    .graphicsLayer {
                                        translationX = (1f - cursorApproach) * 28f
                                        translationY = (1f - cursorApproach) * 18f
                                        val pressScale = if (t in 0.42f..0.52f) 0.84f else 1f
                                        scaleX = pressScale
                                        scaleY = pressScale
                                        alpha = cursorAlpha
                                    }
                            )
                        }
                    }

                    2 -> {
                        val t = ((progress - 0.52f) / 0.28f).coerceIn(0f, 1f)
                        val sparkT = (t / 0.64f).coerceIn(0f, 1f)
                        val arrived = t >= 0.60f
                        val popT = if (arrived) ((t - 0.60f) / 0.40f).coerceIn(0f, 1f) else 0f

                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Left IG Checked Node
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(Color(0xFF131D35))
                                            .border(1.dp, borderBlue.copy(alpha = 0.55f), RoundedCornerShape(13.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        InstagramLogoBadge(size = 24.dp)
                                    }
                                    Text(
                                        text = "IG ✓",
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = EmeraldActive
                                    )
                                }

                                // Curved blue-to-gold bezier trail + glowing spark
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(68.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val p0 = Offset(8.dp.toPx(), size.height * 0.62f)
                                        val p1 = Offset(size.width * 0.5f, size.height * 0.08f)
                                        val p2 = Offset(size.width - 8.dp.toPx(), size.height * 0.62f)

                                        val curvePath = Path().apply {
                                            moveTo(p0.x, p0.y)
                                            quadraticTo(p1.x, p1.y, p2.x, p2.y)
                                        }
                                        drawPath(
                                            path = curvePath,
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(
                                                    borderBlue.copy(alpha = 0.45f),
                                                    cyanLaser.copy(alpha = 0.65f),
                                                    SunsetGold.copy(alpha = 0.85f)
                                                )
                                            ),
                                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                                        )

                                        // Quadratic Bezier point B(s)
                                        val u = 1f - sparkT
                                        val bx = u * u * p0.x + 2f * u * sparkT * p1.x + sparkT * sparkT * p2.x
                                        val by = u * u * p0.y + 2f * u * sparkT * p1.y + sparkT * sparkT * p2.y
                                        val sparkCenter = Offset(bx, by)

                                        drawCircle(
                                            brush = Brush.radialGradient(
                                                colors = listOf(
                                                    SunsetGold.copy(alpha = 0.75f),
                                                    cyanLaser.copy(alpha = 0.25f),
                                                    Color.Transparent
                                                ),
                                                center = sparkCenter,
                                                radius = 16.dp.toPx()
                                            ),
                                            radius = 16.dp.toPx(),
                                            center = sparkCenter
                                        )
                                        drawCircle(
                                            color = Color.White,
                                            radius = 4.dp.toPx(),
                                            center = sparkCenter
                                        )
                                    }

                                    // Floating +$0.0024 & On Review pop
                                    if (arrived) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.graphicsLayer {
                                                translationY = -(popT * 14f)
                                                val s = if (popT < 0.35f) 0.75f + (popT / 0.35f) * 0.30f else 1.05f
                                                scaleX = s
                                                scaleY = s
                                                alpha = if (popT < 0.8f) 1f else ((1f - popT) / 0.2f).coerceIn(0f, 1f)
                                            }
                                        ) {
                                            Text(
                                                text = "+\$0.0024",
                                                fontFamily = FontFamily.SansSerif,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = SunsetGold
                                            )
                                            Text(
                                                text = "On Review ✓",
                                                fontFamily = FontFamily.SansSerif,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = EmeraldActive
                                            )
                                        }
                                    }
                                }

                                // Right PR Wallet Node
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .graphicsLayer {
                                                val s = if (arrived) 1.08f else 1f
                                                scaleX = s
                                                scaleY = s
                                            }
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(Color(0xFF131D35))
                                            .border(
                                                width = if (arrived) 1.5.dp else 1.dp,
                                                color = if (arrived) SunsetGold else borderBlue.copy(alpha = 0.55f),
                                                shape = RoundedCornerShape(13.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        PrBrandBadge(size = 24.dp)
                                    }
                                    Text(
                                        text = "PR Wallet",
                                        fontFamily = FontFamily.SansSerif,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (arrived) SunsetGold else TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        val t = if (progress < 0.25f) 1f else ((progress - 0.80f) / 0.20f).coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth(0.72f)
                                    .height(44.dp)
                            ) {
                                val barCount = 11
                                val gap = 6.dp.toPx()
                                val barW = (size.width - gap * (barCount - 1)) / barCount
                                for (i in 0 until barCount) {
                                    val phase = i * 0.55f
                                    val wave = (0.32f + 0.68f * ((sin(t * 2f * PI.toFloat() + phase) + 1f) * 0.5f))
                                    val barH = size.height * wave
                                    val left = i * (barW + gap)
                                    val top = (size.height - barH) * 0.5f
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                cyanLaser,
                                                borderBlue,
                                                EmeraldActive.copy(alpha = 0.85f)
                                            )
                                        ),
                                        topLeft = Offset(left, top),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isRunning) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = EmeraldActive,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = if (isRunning) {
                                        "⚡ Engine Active • Human-Touch Flow"
                                    } else {
                                        "✨ 24/7 Smart Automation Ready"
                                    },
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isRunning) EmeraldActive else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                }
            }

            // Clean Footer Micro-Bar (6-second loop progress hairline)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(borderBlue, cyanLaser, SunsetGold)
                            )
                        )
                )
            }
        }
    }
}
