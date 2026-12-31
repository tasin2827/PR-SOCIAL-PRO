package com.example

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Logout
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.style.TextAlign
import com.example.auth.AccountBlockedException
import com.example.auth.AuthRepository
import com.example.auth.AuthViewModel
import com.example.auth.DeviceMismatchException
import com.example.auth.UserSecurityStatus
import com.example.automation.AutomationPreferences
import com.example.automation.FamsUpMediaHelper
import com.example.service.AutomationForegroundService
import com.example.stats.StatsRepository
import com.example.subscription.SubscriptionRepository
import com.example.subscription.SubscriptionViewModel
import com.example.ui.components.DeveloperSupportDialog
import com.example.ui.components.HumanTouchSpeedDialog
import com.example.ui.components.ONBOARDING_STEPS
import com.example.ui.components.ObsidianCard
import com.example.ui.components.OnboardingAnchorKeys
import com.example.ui.components.OnboardingAnchorRegistry
import com.example.ui.components.OnboardingGuideOverlay
import com.example.ui.components.OnboardingPreferences
import com.example.ui.components.PrBrandBadge
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.onboardingAnchor
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.AutomationScreen
import com.example.ui.screens.DailyStatsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ProxySettingsScreen
import com.example.ui.screens.WalletScreen
import com.example.wallet.WalletViewModel
import com.example.ui.theme.ButtonBlueGlow
import com.example.ui.theme.ButtonBlueLight
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianCardSolid
import com.example.ui.theme.PRSocialProTheme
import com.example.ui.theme.SunsetOrange
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var boundServiceState by mutableStateOf<AutomationForegroundService?>(null)
    private var isBound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? AutomationForegroundService.LocalBinder
            boundServiceState = binder?.getService()
            isBound = true
            val inFg = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && isScreenInteractive()
            boundServiceState?.setAppForegroundState(inFg)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundServiceState = null
            isBound = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        FamsUpMediaHelper.setHostActivity(this)

        com.example.service.StopDiagnostics.captureHistoricalExitIfUnexpected(
            context = this,
            serviceRunning = AutomationForegroundService.isServiceRunning
        )

        val svcIntent = Intent(this, AutomationForegroundService::class.java)
        bindService(svcIntent, connection, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)

        setContent {
            PRSocialProTheme {
                PRSocialAppRoot(
                    service = boundServiceState,
                    onStartAutomation = { hours ->
                        ensureOemBatteryAndAutostartGuard()
                        val intent = Intent(this, AutomationForegroundService::class.java).apply {
                            action = AutomationForegroundService.ACTION_START
                            putExtra(AutomationForegroundService.EXTRA_HOURS, hours)
                        }
                        try {
                            ContextCompat.startForegroundService(this, intent)
                        } catch (_: Exception) {
                        }
                    },
                    onStopAutomation = { reason, stopReason ->
                        boundServiceState?.stopAutomationAndService(reason, stopReason)
                    },
                    onMoveToBack = {
                        moveTaskToBack(true)
                    }
                )
            }
        }
    }

    private fun ensureOemBatteryAndAutostartGuard() {
        try {
            val prefs = getSharedPreferences("pr_social_service_run", Context.MODE_PRIVATE)
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            val ignoringBattery = pm?.isIgnoringBatteryOptimizations(packageName) == true
            if (!ignoringBattery && !prefs.getBoolean("prompted_battery_guard", false)) {
                prefs.edit().putBoolean("prompted_battery_guard", true).apply()
                StatsRepository.getInstance(applicationContext)
                    .appendLog("Requesting Unrestricted Battery for 24/7 screen-off survival")
                runCatching {
                    val intent = Intent(
                        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        android.net.Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
            }
            val oem = Build.MANUFACTURER.orEmpty().lowercase()
            if ((oem.contains("xiaomi") || oem.contains("redmi") || oem.contains("poco") ||
                    oem.contains("oppo") || oem.contains("realme") || oem.contains("vivo")) &&
                !prefs.getBoolean("logged_oem_autostart_hint", false)
            ) {
                prefs.edit().putBoolean("logged_oem_autostart_hint", true).apply()
                StatsRepository.getInstance(applicationContext)
                    .appendLog("OEM device (${Build.MANUFACTURER}): enable Autostart + No Restrictions in Battery Saver for 24/7 screen-off")
            }
        } catch (_: Exception) {
        }
    }

    private fun isScreenInteractive(): Boolean {
        return try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isInteractive
        } catch (_: Exception) {
            true
        }
    }

    override fun onStart() {
        super.onStart()
        boundServiceState?.setAppForegroundState(isScreenInteractive())
    }

    override fun onResume() {
        super.onResume()
        FamsUpMediaHelper.setHostActivity(this)
        boundServiceState?.setAppForegroundState(isScreenInteractive())
    }

    override fun onPause() {
        super.onPause()
        if (!isScreenInteractive()) {
            boundServiceState?.setAppForegroundState(false)
        }
    }

    override fun onStop() {
        super.onStop()
        boundServiceState?.setAppForegroundState(false)
    }

    override fun onDestroy() {
        if (FamsUpMediaHelper.getHostActivity() === this) {
            FamsUpMediaHelper.setHostActivity(null)
        }
        if (AutomationForegroundService.isServiceRunning ||
            boundServiceState?.isAnyEngineRunning() == true ||
            AutomationForegroundService.isPersistedRunning(this)
        ) {
            boundServiceState?.setAppForegroundState(false)
        }
        super.onDestroy()
        if (isBound) {
            try {
                unbindService(connection)
            } catch (_: Exception) {
            }
            isBound = false
        }
    }
}

@Composable
private fun PRSocialAppRoot(
    service: AutomationForegroundService?,
    onStartAutomation: (Int) -> Unit,
    onStopAutomation: (String, AutomationForegroundService.StopReason) -> Unit,
    onMoveToBack: () -> Unit
) {
    val context = LocalContext.current
    val authRepo = remember { AuthRepository(context.applicationContext) }
    val currentUser by authRepo.observeAuthState().collectAsStateWithLifecycle(initialValue = authRepo.currentUser())
    var deviceGateError by remember { mutableStateOf<String?>(null) }
    var serverBanOverride by remember { mutableStateOf<UserSecurityStatus?>(null) }
    val uiScope = rememberCoroutineScope()

    val securityFlow = remember(currentUser?.uid) {
        val uid = currentUser?.uid
        if (uid.isNullOrBlank()) {
            kotlinx.coroutines.flow.MutableStateFlow(UserSecurityStatus())
        } else {
            authRepo.observeUserSecurityStatus(uid)
        }
    }
    val liveSecurityStatus by securityFlow.collectAsStateWithLifecycle(initialValue = UserSecurityStatus())
    var sessionConflictMessage by remember { mutableStateOf<String?>(null) }
    val effectiveBlocked = (liveSecurityStatus.fromServer && liveSecurityStatus.isBlocked) ||
        (serverBanOverride?.isBlocked == true)
    val effectiveBanReason = liveSecurityStatus.banReason.ifBlank { serverBanOverride?.banReason.orEmpty() }

    // Request POST_NOTIFICATIONS on Android 13+
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Verify active session lock and Admin Ban whenever an existing session becomes active
    LaunchedEffect(currentUser?.uid) {
        val uid = currentUser?.uid
        if (uid.isNullOrBlank()) {
            SubscriptionRepository.stopSharedUserListener()
        } else {
            SubscriptionRepository.startSharedUserListener(context.applicationContext, uid)
        }
        serverBanOverride = null
        if (!uid.isNullOrBlank()) {
            val serverSec = authRepo.fetchServerSecurityStatus(uid)
            if (serverSec != null) {
                serverBanOverride = serverSec
            }
            if (!AuthRepository.isAuthFlowInProgress()) {
                val check = authRepo.verifyActiveDeviceLock()
                if (check.isFailure) {
                    val err = check.exceptionOrNull()
                    if (err is AccountBlockedException || err is DeviceMismatchException) {
                        deviceGateError = err.localizedMessage
                        if (AutomationForegroundService.isServiceRunning ||
                            service?.isAnyEngineRunning() == true ||
                            AutomationForegroundService.isPersistedRunning(context)
                        ) {
                            onStopAutomation(
                                deviceGateError ?: "Session invalidated",
                                AutomationForegroundService.StopReason.ACCOUNT_BANNED_OR_SESSION_REPLACED_VERIFIED
                            )
                        }
                    } else {
                        deviceGateError = null
                    }
                } else {
                    deviceGateError = null
                }
            } else {
                deviceGateError = null
            }
        }
    }

    // Re-check Admin Ban on app resume so banned users are blocked even if offline earlier
    val rootLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(rootLifecycleOwner, currentUser?.uid) {
        val observer = LifecycleEventObserver { _, event ->
            val uid = currentUser?.uid
            if (event == Lifecycle.Event.ON_RESUME && !uid.isNullOrBlank()) {
                uiScope.launch {
                    val serverSec = authRepo.fetchServerSecurityStatus(uid)
                    if (serverSec != null) {
                        serverBanOverride = serverSec
                    }
                }
            }
        }
        rootLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { rootLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Immediately stop foreground engine if server-verified check detects Admin Ban
    LaunchedEffect(effectiveBlocked, service) {
        if (effectiveBlocked && (AutomationForegroundService.isServiceRunning ||
                service?.isAnyEngineRunning() == true ||
                AutomationForegroundService.isPersistedRunning(context))
        ) {
            onStopAutomation(
                "Account blocked by Admin",
                AutomationForegroundService.StopReason.ACCOUNT_BANNED_OR_SESSION_REPLACED_VERIFIED
            )
        }
    }

    // Immediately stop automation & log out if activeSessionToken changes remotely to another device
    LaunchedEffect(liveSecurityStatus.activeSessionToken, liveSecurityStatus.fromServer, currentUser?.uid) {
        if (AuthRepository.isAuthFlowInProgress()) return@LaunchedEffect
        val uid = currentUser?.uid ?: return@LaunchedEffect
        val remoteToken = liveSecurityStatus.activeSessionToken.trim()
        val localToken = authRepo.getLocalSessionToken(uid).trim()
        if (liveSecurityStatus.fromServer && localToken.isNotBlank() && remoteToken.isNotBlank() && remoteToken != localToken) {
            onStopAutomation(
                "Session logged out remotely",
                AutomationForegroundService.StopReason.ACCOUNT_BANNED_OR_SESSION_REPLACED_VERIFIED
            )
            authRepo.clearLocalSessionToken(uid)
            authRepo.signOut()
            sessionConflictMessage = AuthRepository.SESSION_CONFLICT_MESSAGE
        }
    }

    var showEntryReveal by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(650L)
        showEntryReveal = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val user = currentUser
        if (user == null) {
            val authVm: AuthViewModel = viewModel()
            AuthScreen(
                viewModel = authVm,
                initialDeviceError = deviceGateError,
                onClearDeviceError = { deviceGateError = null }
            )
        } else if (effectiveBlocked) {
            SuspendedAccountScreen(
                banReason = effectiveBanReason,
                onSignOut = {
                    onStopAutomation(
                        "Account blocked by Admin",
                        AutomationForegroundService.StopReason.ACCOUNT_BANNED_OR_SESSION_REPLACED_VERIFIED
                    )
                    uiScope.launch { authRepo.clearSessionAndSignOut(user.uid) }
                }
            )
        } else {
            key(user.uid) {
                MainAuthenticatedShell(
                    uid = user.uid,
                    email = user.email ?: "user@prsocial.app",
                    displayName = user.displayName.orEmpty(),
                    service = service,
                    onStartAutomation = onStartAutomation,
                    onStopAutomation = onStopAutomation,
                    onMoveToBack = onMoveToBack,
                    onSignOut = {
                        onStopAutomation(
                            "User signed out",
                            AutomationForegroundService.StopReason.USER_MANUAL_STOP
                        )
                        uiScope.launch { authRepo.clearSessionAndSignOut(user.uid) }
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = showEntryReveal,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(260, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize()
        ) {
            val logoScale = remember { Animatable(0.85f) }
            val textAlpha = remember { Animatable(0f) }
            val glowAlpha = remember { Animatable(0.22f) }
            LaunchedEffect(Unit) {
                launch {
                    logoScale.animateTo(1f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f))
                }
                launch {
                    glowAlpha.animateTo(0.55f, animationSpec = tween(360, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(80L)
                    textAlpha.animateTo(1f, animationSpec = tween(280, easing = FastOutSlowInEasing))
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF060913)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(132.dp)
                                .graphicsLayer {
                                    alpha = glowAlpha.value
                                    scaleX = logoScale.value * 1.15f
                                    scaleY = logoScale.value * 1.15f
                                }
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            ButtonBlueLight.copy(alpha = 0.55f),
                                            ButtonBlueGlow.copy(alpha = 0.12f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                        PrBrandBadge(
                            size = 64.dp,
                            modifier = Modifier.graphicsLayer {
                                scaleX = logoScale.value
                                scaleY = logoScale.value
                            }
                        )
                    }
                    Spacer(Modifier.size(16.dp))
                    Text(
                        text = "PR-Fams Pro",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = com.example.ui.theme.PlusJakartaFamily,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.3.sp
                        ),
                        modifier = Modifier.graphicsLayer { alpha = textAlpha.value }
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = "Smart Automation Suite",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = com.example.ui.theme.PlusJakartaFamily,
                            color = ButtonBlueGlow,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp
                        ),
                        modifier = Modifier.graphicsLayer { alpha = textAlpha.value }
                    )
                }
            }
        }
    }

    sessionConflictMessage?.let { msg ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { sessionConflictMessage = null },
            containerColor = ObsidianCardSolid,
            title = {
                Text(
                    text = "Session Ended",
                    style = MaterialTheme.typography.titleLarge.copy(
                        color = CrimsonError,
                        fontWeight = FontWeight.Bold
                    )
                )
            },
            text = {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary)
                )
            },
            confirmButton = {
                ShimmerGradientButton(
                    text = "OK",
                    onClick = { sessionConflictMessage = null },
                    testTag = "session_conflict_ok_button"
                )
            }
        )
    }
}

@Composable
private fun SuspendedAccountScreen(
    banReason: String,
    onSignOut: () -> Unit
) {
    var showSupportDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        ObsidianCard(
            borderColor = CrimsonError.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(CrimsonError.copy(alpha = 0.16f))
                        .border(1.dp, CrimsonError.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Block,
                        contentDescription = "Suspended",
                        tint = CrimsonError,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Text(
                    text = "🚫 Account Suspended by Admin",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        color = CrimsonError,
                        fontWeight = FontWeight.Bold
                    ),
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (banReason.isNotBlank()) {
                        "Reason: $banReason"
                    } else {
                        "Your account access and automation privileges have been suspended by an administrator."
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                ShimmerGradientButton(
                    text = "Developer Support",
                    icon = Icons.Filled.SupportAgent,
                    onClick = { showSupportDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "suspended_support_button"
                )
                ShimmerGradientButton(
                    text = "Logout",
                    icon = Icons.Filled.Logout,
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "suspended_logout_button"
                )
            }
        }
    }

    if (showSupportDialog) {
        DeveloperSupportDialog(onDismiss = { showSupportDialog = false })
    }
}

@Composable
private fun MainAuthenticatedShell(
    uid: String,
    email: String,
    displayName: String,
    service: AutomationForegroundService?,
    onStartAutomation: (Int) -> Unit,
    onStopAutomation: (String, AutomationForegroundService.StopReason) -> Unit,
    onMoveToBack: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val subViewModel: SubscriptionViewModel = viewModel(key = uid)
    val walletViewModel: WalletViewModel = viewModel(
        key = "wallet_$uid",
        factory = remember(uid, email, context.applicationContext) {
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return WalletViewModel(
                        application = context.applicationContext as Application,
                        uid = uid,
                        userEmail = email
                    ) as T
                }
            }
        }
    )
    val subState by subViewModel.state.collectAsStateWithLifecycle()
    val isSyncBusy by subViewModel.isBusy.collectAsStateWithLifecycle()
    val statsRepo = remember { StatsRepository.getInstance(context.applicationContext) }
    val automationPrefs = remember { AutomationPreferences.getInstance(context.applicationContext) }
    val humanTouchSettings by automationPrefs.settings.collectAsStateWithLifecycle()
    val famsUpSettings by automationPrefs.famsUpSettings.collectAsStateWithLifecycle()
    val hasAnyActivePlan = subState.isPlanActive || subState.isFamsUpPlanActive

    var showMoreMenu by remember { mutableStateOf(false) }
    var showHumanTouchDialog by remember { mutableStateOf(false) }
    var showDeveloperDialog by remember { mutableStateOf(false) }
    var isAutomationFullscreen by remember { mutableStateOf(false) }

    LaunchedEffect(uid) {
        subViewModel.bindUser(uid)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                subViewModel.onAppResumedCheckTrial()
                subViewModel.refreshPackagesOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    LaunchedEffect(selectedTab) {
        if (selectedTab != 1) {
            isAutomationFullscreen = false
        }
    }

    var pendingFileChooserCb by remember { mutableStateOf<((Array<Uri>?) -> Unit)?>(null) }
    val manualFilePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val cb = pendingFileChooserCb
        pendingFileChooserCb = null
        cb?.invoke(if (uri != null) arrayOf(uri) else null)
    }
    DisposableEffect(service) {
        val wvm = service?.webViewManager
        if (wvm != null) {
            wvm.manualFileChooserHandler = { cb, _ ->
                pendingFileChooserCb?.invoke(null)
                pendingFileChooserCb = cb
                try {
                    manualFilePickerLauncher.launch("image/*")
                    true
                } catch (_: Exception) {
                    pendingFileChooserCb = null
                    false
                }
            }
        }
        onDispose {
            if (wvm != null) {
                wvm.manualFileChooserHandler = null
            }
            pendingFileChooserCb?.invoke(null)
            pendingFileChooserCb = null
        }
    }

    val onboardingRegistry = remember { OnboardingAnchorRegistry() }
    var showOnboarding by remember(uid) {
        mutableStateOf(!OnboardingPreferences.isCompleted(context))
    }
    var onboardingStep by remember(uid) { mutableIntStateOf(0) }

    LaunchedEffect(showOnboarding, onboardingStep, hasAnyActivePlan) {
        if (showOnboarding) {
            val targetTab = ONBOARDING_STEPS.getOrNull(onboardingStep)?.preferredTab ?: 0
            selectedTab = if (targetTab == 1 && !hasAnyActivePlan) 0 else targetTab
        }
    }

    LaunchedEffect(
        subState.isPlanActive,
        subState.isFamsUpPlanActive,
        subState.planStatus,
        subState.famsUpPlanStatus,
        famsUpSettings.siteMode,
        selectedTab
    ) {
        if (!hasAnyActivePlan && selectedTab == 1) {
            selectedTab = 0
        }
        val prNeedsStop = famsUpSettings.siteMode.includesPrSocial() &&
            !subState.isPlanActive &&
            (subState.planStatus == "revoked" || subState.planStatus == "blocked")
        val famsNeedsStop = famsUpSettings.siteMode.includesFamsUp() &&
            !subState.isFamsUpPlanActive &&
            (subState.famsUpPlanStatus == "revoked" || subState.famsUpPlanStatus == "blocked")
        val isBlockedAccount = subState.planStatus == "blocked" || subState.famsUpPlanStatus == "blocked"
        if (isBlockedAccount || prNeedsStop || famsNeedsStop) {
            val sharedSnap = SubscriptionRepository.sharedPlanState.value
            if (sharedSnap != null && sharedSnap.uid == uid && !sharedSnap.isFromCache &&
                (AutomationForegroundService.isServiceRunning ||
                    service?.isAnyEngineRunning() == true ||
                    AutomationForegroundService.isPersistedRunning(context))
            ) {
                val reason = if (isBlockedAccount) {
                    "Account blocked by Admin"
                } else {
                    "Subscription revoked by Admin"
                }
                val stopType = if (isBlockedAccount) {
                    AutomationForegroundService.StopReason.ACCOUNT_BANNED_OR_SESSION_REPLACED_VERIFIED
                } else {
                    AutomationForegroundService.StopReason.SUBSCRIPTION_EXPIRED_VERIFIED
                }
                onStopAutomation(reason, stopType)
            }
        }
    }
    val fallbackBoolFlow = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
    val fallbackIntFlow = remember { kotlinx.coroutines.flow.MutableStateFlow(0) }
    val overlayActive by (service?.overlayActive ?: fallbackBoolFlow).collectAsStateWithLifecycle()
    val activeLiveTab by (service?.webViewManager?.activeLiveWebTab ?: fallbackIntFlow).collectAsStateWithLifecycle()
    val viewerVersion by (service?.webViewManager?.viewerVersion ?: fallbackIntFlow).collectAsStateWithLifecycle()

    var isLifecycleInForeground by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val fgObserver = LifecycleEventObserver { _, event ->
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val interactive = pm?.isInteractive ?: true
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                    isLifecycleInForeground = interactive
                }
                Lifecycle.Event.ON_PAUSE -> {
                    if (!interactive) isLifecycleInForeground = false
                }
                Lifecycle.Event.ON_STOP -> {
                    isLifecycleInForeground = false
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(fgObserver)
        onDispose { lifecycleOwner.lifecycle.removeObserver(fgObserver) }
    }

    var allowHiddenHost by remember { mutableStateOf(false) }
    LaunchedEffect(selectedTab, overlayActive, isLifecycleInForeground) {
        if (selectedTab != 1 && !overlayActive && isLifecycleInForeground) {
            delay(240L)
            allowHiddenHost = true
        } else {
            allowHiddenHost = false
        }
    }

    // Keep 24/7 engine alive in background if user presses Back while running
    BackHandler {
        if (AutomationForegroundService.isServiceRunning ||
            service?.isAnyEngineRunning() == true ||
            AutomationForegroundService.isPersistedRunning(context)
        ) {
            onMoveToBack()
        } else if (selectedTab != 0) {
            selectedTab = 0
        } else {
            onMoveToBack()
        }
    }

    val navItems = listOf(
        Triple("Dashboard", Icons.Filled.Dashboard, "nav_dashboard"),
        Triple(
            "Automation",
            if (hasAnyActivePlan) Icons.Filled.PlayCircle else Icons.Filled.Lock,
            "nav_automation"
        ),
        Triple("Wallet", Icons.Filled.AccountBalanceWallet, "nav_wallet"),
        Triple("Stats", Icons.Filled.BarChart, "nav_stats"),
        Triple("Settings", Icons.Filled.Settings, "nav_settings")
    )
    val inAutomationFullscreen = selectedTab == 1 && isAutomationFullscreen

    Box(modifier = Modifier.fillMaxSize()) {
        if (allowHiddenHost && selectedTab != 1 && service != null && !overlayActive && isLifecycleInForeground) {
            HiddenBackgroundWebViewHost(
                service = service,
                activeTab = activeLiveTab,
                viewerVersion = viewerVersion,
                modifier = Modifier.fillMaxSize()
            )
        }

        Scaffold(
        containerColor = ObsidianBackground,
        contentWindowInsets = if (inAutomationFullscreen) {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        } else {
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        },
        topBar = {
            if (!inAutomationFullscreen) {
            Surface(color = ObsidianCardSolid) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            PrBrandBadge(size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "PR-Fams Pro",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val planLabel = when {
                                    subState.isPlanActive && subState.isFamsUpPlanActive -> "DUAL ACTIVE"
                                    subState.isPlanActive && subState.planStatus == "trial" -> "PR 4H TRIAL"
                                    subState.isPlanActive -> "PR ACTIVE"
                                    subState.isFamsUpPlanActive && subState.famsUpPlanStatus == "trial" -> "FAMSUP TRIAL"
                                    subState.isFamsUpPlanActive -> "FAMSUP ACTIVE"
                                    else -> "FREE TIER"
                                }
                                val badgeText = if (humanTouchSettings.humanTouchEnabled) {
                                    "$planLabel • HT ON"
                                } else {
                                    planLabel
                                }
                                val badgeColor = when {
                                    hasAnyActivePlan -> EmeraldActive
                                    humanTouchSettings.humanTouchEnabled -> ButtonBlueGlow
                                    else -> TextMuted
                                }
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = badgeColor,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ShimmerGradientButton(
                                text = "Sync",
                                icon = Icons.Filled.Refresh,
                                onClick = { subViewModel.refreshNow() },
                                isLoading = isSyncBusy,
                                minHeight = 38.dp,
                                testTag = "dashboard_sync_button"
                            )

                            Box {
                                IconButton(
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("top_bar_more_menu")
                                        .onboardingAnchor(onboardingRegistry, OnboardingAnchorKeys.TOP_BAR_MORE_MENU)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = "More options",
                                        tint = TextPrimary
                                    )
                                }

                                DropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false },
                                    containerColor = ObsidianCardElevated
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            val quotaText = if (humanTouchSettings.hourlyFollowLimit < 0) {
                                                "∞"
                                            } else {
                                                "${humanTouchSettings.hourlyFollowLimit}/hr"
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Human Touch & Speed",
                                                        style = MaterialTheme.typography.labelLarge.copy(color = TextPrimary)
                                                    )
                                                    Text(
                                                        text = "$quotaText • ${humanTouchSettings.speed.label}",
                                                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(
                                                            if (humanTouchSettings.humanTouchEnabled) {
                                                                ButtonBlueLight.copy(alpha = 0.22f)
                                                            } else {
                                                                ObsidianCardSolid
                                                            }
                                                        )
                                                        .border(
                                                            1.dp,
                                                            if (humanTouchSettings.humanTouchEnabled) {
                                                                ButtonBlueGlow
                                                            } else {
                                                                TextMuted.copy(alpha = 0.35f)
                                                            },
                                                            RoundedCornerShape(999.dp)
                                                        )
                                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        text = if (humanTouchSettings.humanTouchEnabled) "ON" else "OFF",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            color = if (humanTouchSettings.humanTouchEnabled) {
                                                                ButtonBlueGlow
                                                            } else {
                                                                TextMuted
                                                            },
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    )
                                                }
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.TouchApp,
                                                contentDescription = null,
                                                tint = if (humanTouchSettings.humanTouchEnabled) {
                                                    ButtonBlueGlow
                                                } else {
                                                    TextSecondary
                                                }
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            automationPrefs.refreshPrunedCount()
                                            showHumanTouchDialog = true
                                        },
                                        modifier = Modifier.testTag("menu_item_human_touch")
                                    )
                                    HorizontalDivider(color = ButtonBlueLight.copy(alpha = 0.25f))
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = "Setup Guide",
                                                    style = MaterialTheme.typography.labelLarge.copy(color = TextPrimary)
                                                )
                                                Text(
                                                    text = "Replay interactive Bangla / EN tour",
                                                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                                                )
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.Lightbulb,
                                                contentDescription = null,
                                                tint = ButtonBlueGlow
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            onboardingStep = 0
                                            showOnboarding = true
                                        },
                                        modifier = Modifier.testTag("menu_item_setup_guide")
                                    )
                                    HorizontalDivider(color = ButtonBlueLight.copy(alpha = 0.25f))
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = "Developer",
                                                    style = MaterialTheme.typography.labelLarge.copy(color = TextPrimary)
                                                )
                                                Text(
                                                    text = "Telegram, WhatsApp & Guide",
                                                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                                                )
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.SupportAgent,
                                                contentDescription = null,
                                                tint = ButtonBlueGlow
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            showDeveloperDialog = true
                                        },
                                        modifier = Modifier.testTag("menu_item_developer")
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = ButtonBlueLight.copy(alpha = 0.22f))
                }
            }
            }
        },
        bottomBar = {
            if (!inAutomationFullscreen) {
            NavigationBar(containerColor = ObsidianCard) {
                navItems.forEachIndexed { index, (label, icon, tag) ->
                    val isSelected = selectedTab == index
                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.12f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
                        label = "nav_scale_$index"
                    )
                    val pillWidth by animateDpAsState(
                        targetValue = if (isSelected) 56.dp else 24.dp,
                        animationSpec = tween(220),
                        label = "nav_pill_w_$index"
                    )
                    val pillAlpha by animateFloatAsState(
                        targetValue = if (isSelected) 1f else 0f,
                        animationSpec = tween(200),
                        label = "nav_pill_a_$index"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (isSelected) SunsetOrange else TextMuted,
                        animationSpec = tween(200),
                        label = "nav_tint_$index"
                    )
                    val labelColor by animateColorAsState(
                        targetValue = if (isSelected) TextSecondary else TextMuted,
                        animationSpec = tween(200),
                        label = "nav_lbl_$index"
                    )
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { selectedTab = index },
                        icon = {
                            Box(
                                modifier = Modifier.height(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(pillWidth)
                                        .height(30.dp)
                                        .graphicsLayer { alpha = pillAlpha }
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(SunsetOrange.copy(alpha = 0.18f))
                                )
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = iconTint,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                                )
                            }
                        },
                        label = { Text(label, color = labelColor, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = SunsetOrange,
                            selectedTextColor = TextSecondary,
                            indicatorColor = Color.Transparent,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        ),
                        modifier = Modifier
                            .testTag(tag)
                            .onboardingAnchor(onboardingRegistry, tag)
                    )
                }
            }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                        slideInVertically(animationSpec = tween(260, easing = FastOutSlowInEasing)) { it / 28 }) togetherWith
                        fadeOut(animationSpec = tween(180))
                },
                label = "main_tab_anim"
            ) { tab ->
                when (tab) {
                    0 -> DashboardScreen(
                        subViewModel = subViewModel,
                        userEmail = email,
                        userName = displayName,
                        service = service,
                        onStartRequested = { hours ->
                            val mode = famsUpSettings.siteMode
                            val canStartSelected = (mode.includesPrSocial() && subState.isPlanActive) ||
                                (mode.includesFamsUp() && subState.isFamsUpPlanActive)
                            if (canStartSelected) onStartAutomation(hours)
                        },
                        onStopRequested = {
                            onStopAutomation(
                                "Stopped by user",
                                AutomationForegroundService.StopReason.USER_MANUAL_STOP
                            )
                        },
                        onGoToAutomation = {
                            if (hasAnyActivePlan) selectedTab = 1
                        },
                        onboardingRegistry = onboardingRegistry
                    )
                    1 -> AutomationScreen(
                        service = service,
                        subViewModel = subViewModel,
                        statsRepo = statsRepo,
                        onStartRequested = onStartAutomation,
                        onStopRequested = {
                            onStopAutomation(
                                "Stopped by user",
                                AutomationForegroundService.StopReason.USER_MANUAL_STOP
                            )
                        },
                        onRequirePlan = { module ->
                            subViewModel.selectPackageModule(module)
                            selectedTab = 0
                        },
                        onFullscreenChanged = { fs ->
                            isAutomationFullscreen = fs
                        },
                        onboardingRegistry = onboardingRegistry
                    )
                    2 -> WalletScreen(walletViewModel = walletViewModel)
                    3 -> DailyStatsScreen(statsRepo = statsRepo)
                    4 -> ProxySettingsScreen(
                        service = service,
                        statsRepo = statsRepo,
                        onSignOut = onSignOut
                    )
                }
            }
        }
    }

        if (showOnboarding) {
            OnboardingGuideOverlay(
                currentStepIndex = onboardingStep,
                registry = onboardingRegistry,
                onStepChange = { next -> onboardingStep = next },
                onComplete = {
                    OnboardingPreferences.markCompleted(context)
                    showOnboarding = false
                }
            )
        }
    }

    if (showHumanTouchDialog) {
        HumanTouchSpeedDialog(
            prefs = automationPrefs,
            onDismiss = { showHumanTouchDialog = false }
        )
    }

    if (showDeveloperDialog) {
        DeveloperSupportDialog(onDismiss = { showDeveloperDialog = false })
    }
}

@Composable
private fun HiddenBackgroundWebViewHost(
    service: AutomationForegroundService,
    activeTab: Int,
    viewerVersion: Int,
    modifier: Modifier = Modifier
) {
    val webViewManager = service.webViewManager
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            FrameLayout(ctx).apply {
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        },
        update = { container ->
            if (service.overlayActive.value) return@AndroidView
            webViewManager.allWebViews().forEach { wv ->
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
            webViewManager.syncActiveTabPresentation(container)
            @Suppress("UNUSED_EXPRESSION")
            activeTab
            @Suppress("UNUSED_EXPRESSION")
            viewerVersion
        }
    )
}
