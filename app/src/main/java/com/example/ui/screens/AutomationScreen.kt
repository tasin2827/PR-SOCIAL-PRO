package com.example.ui.screens

import android.graphics.BitmapFactory
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.EngineStatus
import com.example.automation.WebViewManager
import com.example.clone.BaseCloneWorkerService
import com.example.clone.CloneLiveStatus
import com.example.clone.CloneManagerDialog
import com.example.clone.CloneProfile
import com.example.clone.CloneProfileRepository
import com.example.clone.CloneProxyConfig
import com.example.clone.CloneProxyRepository
import com.example.clone.CloneSettingsSheet
import com.example.clone.CloneSlotsRegistry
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
import com.example.ui.theme.ButtonBlueGradient
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.ChipSlateBorder
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.DashboardCardColor
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.PlusJakartaFamily
import com.example.ui.theme.SunsetBorderBrush
import com.example.ui.theme.SunsetGold
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
    var showSingleMainView by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var showCloneManager by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var showBulkAssign by remember { mutableStateOf(false) }
    var bulkText by remember { mutableStateOf("") }
    var noticeBanner by remember { mutableStateOf<String?>(null) }
    var settingsSlotId by remember { mutableStateOf<Int?>(null) }
    var deleteTarget by remember { mutableStateOf<CloneProfile?>(null) }

    var profiles by remember { mutableStateOf(CloneProfileRepository.loadProfiles(context)) }
    var proxies by remember { mutableStateOf<Map<Int, CloneProxyConfig>>(emptyMap()) }
    var statuses by remember { mutableStateOf<Map<Int, CloneLiveStatus>>(emptyMap()) }
    var mainPreview by remember { mutableStateOf<ImageBitmap?>(null) }
    val clonePreviews = remember { mutableStateMapOf<Int, ImageBitmap>() }
    val clonePreviewMods = remember { mutableStateMapOf<Int, Long>() }

    suspend fun refreshGridState() {
        val loadedProfiles = withContext(Dispatchers.IO) {
            CloneProfileRepository.loadProfiles(context)
        }
        val loadedProxies = withContext(Dispatchers.IO) {
            loadedProfiles.associate { it.slotId to CloneProxyRepository.loadProxy(context, it.slotId) }
        }
        val loadedStatuses = withContext(Dispatchers.IO) {
            loadedProfiles.associate { it.slotId to CloneProfileRepository.readStatus(context, it.slotId) }
        }
        profiles = loadedProfiles
        proxies = loadedProxies
        statuses = loadedStatuses

        // Remove stale preview entries for deleted slots
        val activeIds = loadedProfiles.map { it.slotId }.toSet()
        clonePreviews.keys.toList().filter { it !in activeIds }.forEach {
            clonePreviews.remove(it)
            clonePreviewMods.remove(it)
        }

        // Load updated clone preview JPEGs only when lastModified changed
        loadedProfiles.forEach { p ->
            val file = BaseCloneWorkerService.previewFile(context, p.slotId)
            if (file.exists() && file.length() > 0L) {
                val mod = file.lastModified()
                if (clonePreviewMods[p.slotId] != mod) {
                    val decoded = withContext(Dispatchers.IO) {
                        runCatching {
                            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                        }.getOrNull()
                    }
                    if (decoded != null) {
                        clonePreviews[p.slotId] = decoded
                        clonePreviewMods[p.slotId] = mod
                    }
                }
            }
        }
    }

    LaunchedEffect(showSingleMainView) {
        refreshGridState()
        while (!showSingleMainView) {
            val bytes = runCatching {
                val wvm = service.webViewManager
                val viewerUrl = wvm.viewerWebView.url.orEmpty()
                val target = if (wvm.activeLiveWebTab.value == 1 && viewerUrl.isNotBlank() && viewerUrl != "about:blank") {
                    wvm.viewerWebView
                } else {
                    wvm.mainWebView
                }
                BaseCloneWorkerService.renderWebViewPreviewBytes(target, targetWidthPx = 360, quality = 45)
            }.getOrNull()
            if (bytes != null) {
                val bmp = withContext(Dispatchers.IO) {
                    runCatching {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
                if (bmp != null) mainPreview = bmp
            }
            refreshGridState()
            delay(2_000L)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) refreshGridState()
    }

    BackHandler(enabled = isFullscreen || showSingleMainView) {
        if (isFullscreen) isFullscreen = false
        else showSingleMainView = false
    }

    val isMainRunning = engineState.status != EngineStatus.IDLE
    val anyCloneRunning = profiles.any { statuses[it.slotId]?.isRunning == true }
    val anyProfileRunning = isMainRunning || anyCloneRunning
    val totalProfiles = 1 + profiles.size

    if (!showSingleMainView) {
        // ============================================================
        // 2×2 SPLIT GRID MULTI-PROFILE VIEW (Main #0 + Clones #1..#30)
        // ============================================================
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Control Row: Split · N | + Clone | Start/Stop All | ⋮
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .testTag("automation_split_count_pill")
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(DashboardCardColor)
                            .border(1.dp, ButtonBlueLight.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GridView,
                            contentDescription = "Split Grid",
                            tint = ButtonBlueGlow,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Split · $totalProfiles",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = PlusJakartaFamily,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.1.sp
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Row(
                        modifier = Modifier
                            .testTag("automation_add_clone_btn")
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(DashboardCardColor)
                            .border(1.dp, ChipSlateBorder, RoundedCornerShape(999.dp))
                            .clickable {
                                if (profiles.size >= MAX_CLONE_SLOTS) {
                                    noticeBanner = "Maximum 30 clones reached. Delete an unused clone to add a new one."
                                } else {
                                    val created = CloneProfileRepository.createClone(context)
                                    noticeBanner = if (created != null) {
                                        "Created Clone #${created.slotId} (${created.name})"
                                    } else {
                                        "Maximum 30 clones reached."
                                    }
                                    resumeTick++
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Add Clone",
                            tint = ButtonBlueGlow,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Clone",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = PlusJakartaFamily,
                                color = ButtonBlueGlow,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.1.sp
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val startAllBg = if (anyProfileRunning) {
                        CrimsonError.copy(alpha = 0.16f)
                    } else {
                        Color.Transparent
                    }
                    Row(
                        modifier = Modifier
                            .testTag("automation_start_stop_all_btn")
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .then(
                                if (anyProfileRunning) {
                                    Modifier
                                        .background(startAllBg)
                                        .border(1.dp, CrimsonError.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                                } else {
                                    Modifier.background(ButtonBlueGradient)
                                }
                            )
                            .clickable {
                                if (anyProfileRunning) {
                                    if (isMainRunning) onStopRequested()
                                    CloneSlotsRegistry.stopAllClones(context, "Stopped via Stop All")
                                    noticeBanner = "Stopping all running profiles..."
                                } else {
                                    onStartRequested(stats.selectedHours)
                                    profiles.forEach { p ->
                                        if (statuses[p.slotId]?.isRunning != true) {
                                            CloneSlotsRegistry.startCloneService(context, p.slotId, stats.selectedHours)
                                        }
                                    }
                                    noticeBanner = "Started Main + ${profiles.size} clone(s)"
                                }
                                resumeTick++
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (anyProfileRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = if (anyProfileRunning) "Stop All" else "Start All",
                            tint = if (anyProfileRunning) CrimsonError else Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (anyProfileRunning) "Stop All" else "Start All",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = PlusJakartaFamily,
                                color = if (anyProfileRunning) CrimsonError else Color.White,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.1.sp
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showTopMenu = true },
                            modifier = Modifier.testTag("automation_split_overflow_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More options",
                                tint = TextPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = showTopMenu,
                            onDismissRequest = { showTopMenu = false },
                            modifier = Modifier.background(ObsidianCardSolid)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Single View (Main)", color = TextPrimary) },
                                onClick = {
                                    showTopMenu = false
                                    showSingleMainView = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Manage All Clones", color = TextPrimary) },
                                onClick = {
                                    showTopMenu = false
                                    showCloneManager = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Bulk Assign Proxies", color = TextPrimary) },
                                onClick = {
                                    showTopMenu = false
                                    showBulkAssign = true
                                }
                            )
                        }
                    }
                }
            }

            noticeBanner?.let { msg ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(DashboardCardColor)
                        .border(1.dp, ButtonBlueLight.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { noticeBanner = null },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(28.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = TextMuted, modifier = Modifier.size(15.dp))
                    }
                }
            }

            // Dynamic Profile Grid Layout: 1 = Full, 2 = 50/50, 3 = 1+2, 4 = 2×2, 5+ = Scrollable 2-Col (250.dp)
            val mainCardContent: @Composable (Modifier) -> Unit = { cardMod ->
                val mainStateText = when (engineState.status) {
                    EngineStatus.RUNNING -> "Running"
                    EngineStatus.PAUSED_LOGIN, EngineStatus.PAUSED_CAPTCHA -> "Paused"
                    EngineStatus.IDLE -> "Stopped"
                }
                val mainDot = when (engineState.status) {
                    EngineStatus.RUNNING -> EmeraldActive
                    EngineStatus.PAUSED_LOGIN, EngineStatus.PAUSED_CAPTCHA -> AmberWarning
                    EngineStatus.IDLE -> ButtonBlueGlow
                }
                SplitProfileCard(
                    serialBadge = "#0",
                    profileTitle = "Main",
                    statusLabel = mainStateText,
                    dotColor = mainDot,
                    isRunning = isMainRunning,
                    followsDone = stats.todayIgTasks,
                    secondaryText = stats.siteBalanceText,
                    proxyActive = false,
                    previewBitmap = mainPreview,
                    fallbackStep = engineState.stepText,
                    canDelete = false,
                    canOpenSettings = false,
                    onCardClick = { showSingleMainView = true },
                    onToggleRun = {
                        if (isMainRunning) onStopRequested()
                        else onStartRequested(stats.selectedHours)
                    },
                    onOpenBig = { showSingleMainView = true },
                    onOpenSettings = {},
                    onDelete = {},
                    testTag = "split_card_main_0",
                    modifier = cardMod
                )
            }

            val cloneCardContent: @Composable (CloneProfile, Modifier) -> Unit = { profile, cardMod ->
                val status = statuses[profile.slotId] ?: CloneLiveStatus(slotId = profile.slotId)
                val proxyCfg = proxies[profile.slotId] ?: CloneProxyConfig()
                val proxyActive = proxyCfg.proxyEnabled && proxyCfg.isConfigured()
                val proxyDown = proxyCfg.proxyEnabled && status.isProxyDown
                val dotColor = when {
                    proxyDown -> AmberWarning
                    status.isRunning -> EmeraldActive
                    else -> ButtonBlueGlow
                }
                val stateLabel = when {
                    proxyDown -> "Proxy Down"
                    status.isRunning -> "Running"
                    status.stateLabel == "Proxy Required" -> "Stopped"
                    else -> status.stateLabel
                }
                val secondaryText = if (proxyCfg.proxyEnabled && status.verifiedIp.isNotBlank()) {
                    status.verifiedIp
                } else {
                    status.balanceText
                }
                SplitProfileCard(
                    serialBadge = "#${profile.slotId}",
                    profileTitle = profile.name,
                    statusLabel = stateLabel,
                    dotColor = dotColor,
                    isRunning = status.isRunning,
                    followsDone = status.followsDone,
                    secondaryText = secondaryText,
                    proxyActive = proxyActive,
                    previewBitmap = clonePreviews[profile.slotId],
                    fallbackStep = status.stepText,
                    canDelete = true,
                    canOpenSettings = true,
                    onCardClick = { CloneSlotsRegistry.launchWorkspace(context, profile.slotId) },
                    onToggleRun = {
                        if (status.isRunning) {
                            CloneSlotsRegistry.stopCloneService(context, profile.slotId, "Stopped from Split Grid")
                        } else {
                            CloneSlotsRegistry.startCloneService(context, profile.slotId, stats.selectedHours)
                        }
                        resumeTick++
                    },
                    onOpenBig = { CloneSlotsRegistry.launchWorkspace(context, profile.slotId) },
                    onOpenSettings = { settingsSlotId = profile.slotId },
                    onDelete = { deleteTarget = profile },
                    testTag = "split_card_clone_${profile.slotId}",
                    modifier = cardMod
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (totalProfiles) {
                    1 -> {
                        mainCardContent(Modifier.fillMaxSize())
                    }
                    2 -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            mainCardContent(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                            cloneCardContent(
                                profiles[0],
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        }
                    }
                    3 -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            mainCardContent(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                cloneCardContent(
                                    profiles[0],
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                cloneCardContent(
                                    profiles[1],
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                    4 -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                mainCardContent(
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                cloneCardContent(
                                    profiles[0],
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                cloneCardContent(
                                    profiles[1],
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                cloneCardContent(
                                    profiles[2],
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "main_profile_0") {
                                mainCardContent(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(250.dp)
                                )
                            }
                            items(profiles, key = { it.slotId }) { profile ->
                                cloneCardContent(
                                    profile,
                                    Modifier
                                        .fillMaxWidth()
                                        .height(250.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        // ============================================================
        // SINGLE INTERACTIVE MAIN (#0) LIVE WEB VIEW (with ← Split Grid)
        // ============================================================
        val isRunningOrPaused = engineState.status != EngineStatus.IDLE

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBackground)
                .padding(if (isFullscreen) 4.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isFullscreen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .testTag("automation_back_to_split_btn")
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(DashboardCardColor)
                            .border(1.dp, ButtonBlueLight.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                            .clickable { showSingleMainView = false }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Split Grid",
                            tint = ButtonBlueGlow,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Split Grid",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = PlusJakartaFamily,
                                color = ButtonBlueGlow,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.1.sp
                            )
                        )
                    }
                    Text(
                        text = "#0 Main Live Web",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = PlusJakartaFamily,
                            color = TextSecondary,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.1.sp
                        )
                    )
                }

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
                resumeTick++
            },
            onProfilesChanged = {
                resumeTick++
            }
        )
    }

    settingsSlotId?.let { slot ->
        CloneSettingsSheet(
            slotId = slot,
            onDismiss = { settingsSlotId = null },
            onSavedAndApply = { _, _ ->
                settingsSlotId = null
                resumeTick++
            }
        )
    }

    if (showBulkAssign) {
        AlertDialog(
            onDismissRequest = { showBulkAssign = false },
            containerColor = ObsidianCardSolid,
            title = {
                Text("Bulk Assign Proxies (Max 30)", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste up to 30 lines (ip:port:user:pass or socks5://user:pass@ip:port). Missing clones are created automatically.",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                    OutlinedTextField(
                        value = bulkText,
                        onValueChange = { bulkText = it },
                        minLines = 5,
                        maxLines = 8,
                        placeholder = { Text("185.x.x.x:1080:user:pass") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ButtonBlueLight,
                            unfocusedBorderColor = ChipSlateBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val count = CloneProxyRepository.bulkAssignProxies(context, bulkText)
                        noticeBanner = if (count > 0) "Assigned $count proxy config(s) across clones." else "No valid proxy lines found."
                        bulkText = ""
                        showBulkAssign = false
                        resumeTick++
                    }
                ) {
                    Text("Assign", color = ButtonBlueGlow, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkAssign = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = ObsidianCardSolid,
            title = { Text("Delete ${target.name}?", color = CrimsonError, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This stops :clone${target.slotId}, removes its saved proxy config, and wipes its isolated cookies & WebView data.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        CloneProfileRepository.deleteClone(context, target.slotId)
                        clonePreviews.remove(target.slotId)
                        clonePreviewMods.remove(target.slotId)
                        deleteTarget = null
                        resumeTick++
                    }
                ) {
                    Text("Delete", color = CrimsonError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SplitProfileCard(
    serialBadge: String,
    profileTitle: String,
    statusLabel: String,
    dotColor: Color,
    isRunning: Boolean,
    followsDone: Int,
    secondaryText: String,
    proxyActive: Boolean,
    previewBitmap: ImageBitmap?,
    fallbackStep: String,
    canDelete: Boolean,
    canOpenSettings: Boolean,
    onCardClick: () -> Unit,
    onToggleRun: () -> Unit,
    onOpenBig: () -> Unit,
    onOpenSettings: () -> Unit,
    onDelete: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val cardInteraction = remember { MutableInteractionSource() }
    val isPressed by cardInteraction.collectIsPressedAsState()
    val cardScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "split_card_scale"
    )
    val shape = RoundedCornerShape(16.dp)
    val cardBorderColor = if (isRunning) ButtonBlueLight else ChipSlateBorder
    val cardBorderWidth = if (isRunning) 1.5.dp else 1.dp

    Column(
        modifier = modifier
            .testTag(testTag)
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
            }
            .clip(shape)
            .background(DashboardCardColor)
            .border(cardBorderWidth, cardBorderColor, shape)
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                onClick = onCardClick
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Compact Header: #N badge + dot + ✓ count + shield + ▶/⏸ + ⋮
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ObsidianCardSolid)
                        .border(1.dp, ButtonBlueLight.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = serialBadge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = ButtonBlueGlow,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                        ),
                        maxLines = 1
                    )
                }
                PulsingStatusDot(color = dotColor, active = isRunning)
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = SunsetGold,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "$followsDone",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = SunsetGold,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                    ),
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = if (proxyActive) Icons.Filled.Shield else Icons.Filled.Public,
                    contentDescription = if (proxyActive) "Proxy Active" else "Direct IP",
                    tint = if (proxyActive) EmeraldActive else TextMuted,
                    modifier = Modifier.size(14.dp)
                )

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isRunning) CrimsonError.copy(alpha = 0.16f) else ButtonBlueLight.copy(alpha = 0.18f))
                        .border(
                            1.dp,
                            if (isRunning) CrimsonError.copy(alpha = 0.6f) else ButtonBlueLight.copy(alpha = 0.6f),
                            RoundedCornerShape(8.dp)
                        )
                        .clickable(onClick = onToggleRun),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isRunning) "Pause" else "Start",
                        tint = if (isRunning) CrimsonError else ButtonBlueGlow,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Box {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { menuExpanded = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Profile menu",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.background(ObsidianCardSolid)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open Big", color = TextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onOpenBig()
                            }
                        )
                        if (canOpenSettings) {
                            DropdownMenuItem(
                                text = { Text("Settings / Proxy", color = TextPrimary) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenSettings()
                                }
                            )
                        }
                        if (canDelete) {
                            DropdownMenuItem(
                                text = { Text("Delete Clone", color = CrimsonError) },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Compact Status & Balance / IP Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = PlusJakartaFamily,
                    color = dotColor,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.1.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = secondaryText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = PlusJakartaFamily,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Live Preview Thumbnail Box (fills available dynamic card height)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianBackground)
                .border(1.dp, ChipSlateBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap,
                    contentDescription = "$profileTitle live preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(ObsidianBackground.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = profileTitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = PlusJakartaFamily,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.1.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = null,
                        tint = ButtonBlueGlow.copy(alpha = 0.85f),
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = serialBadge,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = PlusJakartaFamily,
                            color = ButtonBlueGlow,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = TabularNumericStyle.fontFeatureSettings
                        )
                    )
                    Text(
                        text = "PR Social",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = PlusJakartaFamily,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.1.sp
                        ),
                        maxLines = 1
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = fallbackStep.ifBlank { statusLabel },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = PlusJakartaFamily,
                            color = TextMuted,
                            letterSpacing = 0.1.sp
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Tap to Open",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = PlusJakartaFamily,
                            color = ButtonBlueGlow,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.1.sp
                        )
                    )
                }
            }
        }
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
                fontFamily = PlusJakartaFamily,
                color = if (selected) Color.White else TextSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.1.sp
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
            var reattached = false
            expected.forEach { wv ->
                if (wv.parent !== container) {
                    reattached = true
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
            if (reattached) {
                val activeView = if (activeTab == 1) webViewManager.viewerWebView else webViewManager.mainWebView
                webViewManager.syncVisibleViewport(activeView, container)
            }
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
