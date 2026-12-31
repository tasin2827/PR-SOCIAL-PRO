package com.example.service

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.wifi.WifiManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.alarm.CaptchaAlarmManager
import com.example.automation.AutomationPreferences
import com.example.automation.FamsUpEngine
import com.example.automation.FamsUpMediaHelper
import com.example.automation.PrSocialEngine
import com.example.automation.SiteExecutionMode
import com.example.automation.WebViewManager
import com.example.config.FirebaseBootstrap
import com.example.proxy.ProxyManager
import com.example.stats.StatsRepository
import com.example.subscription.SubscriptionRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean

class AutomationForegroundService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): AutomationForegroundService = this@AutomationForegroundService
    }

    private val binder = LocalBinder()
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(
        serviceJob + Dispatchers.Default + CoroutineExceptionHandler { _, throwable ->
            Log.e("PRSocialService", "Caught unhandled coroutine exception: ${throwable.message}", throwable)
            // NEVER stop the engine here!
        }
    )

    lateinit var webViewManager: WebViewManager
        private set
    lateinit var proxyManager: ProxyManager
        private set
    lateinit var alarmManager: CaptchaAlarmManager
        private set
    lateinit var engine: PrSocialEngine
        private set
    lateinit var famsUpEngine: FamsUpEngine
        private set

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiHighPerfLock: WifiManager.WifiLock? = null
    private var wifiLowLatencyLock: WifiManager.WifiLock? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayRoot: FrameLayout? = null
    private var overlayViewport: FrameLayout? = null
    private var overlayScreenW: Int = 0
    private var overlayScreenH: Int = 0
    private var overlayWindowManager: WindowManager? = null
    private var mediaSession: MediaSession? = null
    private var mediaSessionStartMs: Long = 0L
    private var silentAudioTrack: AudioTrack? = null
    private var audioKeepAliveJob: Job? = null
    private var screenStateReceiver: BroadcastReceiver? = null
    private val runPrefs by lazy { getSharedPreferences(PREFS_RUN, Context.MODE_PRIVATE) }
    private val diagPrefs by lazy { getSharedPreferences("pr_social_engine_diag", Context.MODE_PRIVATE) }
    @Volatile
    private var isAppInForeground = true

    private var countdownJob: Job? = null
    private var timerKeepAliveJob: Job? = null
    private var expiryCheckJob: Job? = null
    private var subscriptionMonitorJob: Job? = null
    private var monitoredUid: String? = null
    @Volatile
    private var serverTimeOffsetMs: Long = 0L
    @Volatile
    private var hasVerifiedServerTime: Boolean = false
    @Volatile
    private var verifiedExpiresAtMs: Long = 0L
    @Volatile
    private var verifiedStatus: String? = null
    @Volatile
    private var verifiedFamsUpExpiresAtMs: Long = 0L
    @Volatile
    private var verifiedFamsUpStatus: String? = null
    @Volatile
    private var lastNotificationUpdateMs: Long = 0L
    @Volatile
    private var lastNotificationText: String = ""
    @Volatile
    private var lastWatchdogAlarmRefreshMs: Long = 0L
    @Volatile
    private var lastTrimLogMs: Long = 0L
    private val autoResumeGuard = AtomicBoolean(false)
    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val uid = firebaseAuth.currentUser?.uid
        if (uid != monitoredUid) {
            startSubscriptionMonitor(uid)
        }
    }

    private val _overlayActive = MutableStateFlow(false)
    val overlayActive: StateFlow<Boolean> = _overlayActive.asStateFlow()

    enum class StopReason {
        USER_MANUAL_STOP,
        HOUR_TIMER_EXPIRED,
        SUBSCRIPTION_EXPIRED_VERIFIED,
        ACCOUNT_BANNED_OR_SESSION_REPLACED_VERIFIED
    }

    companion object {
        const val CHANNEL_ID = "pr_social_pro_24_7"
        const val NOTIFICATION_ID = 7021
        const val ACTION_START = "com.tasin.prsocialpro.START"
        const val ACTION_STOP = "com.tasin.prsocialpro.STOP"
        const val EXTRA_HOURS = "extra_hours"
        const val EXTRA_STOP_REASON = "extra_stop_reason"
        const val EXTRA_STOP_TYPE = "extra_stop_type"

        const val PREFS_RUN = "pr_social_service_run"
        const val KEY_SHOULD_BE_RUNNING = "should_be_running"
        const val KEY_IS_NON_STOP = "is_non_stop"
        const val KEY_HOUR_END_TIME_MS = "hour_end_time_ms"
        private const val NOTIFICATION_UPDATE_INTERVAL_MS = 3_000L

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        fun isPersistedRunning(context: Context): Boolean {
            return try {
                val prefs = context.getSharedPreferences(PREFS_RUN, Context.MODE_PRIVATE)
                prefs.getBoolean(KEY_SHOULD_BE_RUNNING, prefs.getBoolean("is_active", false))
            } catch (_: Exception) {
                false
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        StopDiagnostics.recordEvent(this, "SERVICE_CREATE")
        acquireWakeLocks()
        createNotificationChannel()
        promoteToForeground("PR-Fams Pro 24/7 Host Ready")
        ensureFirebaseInitialized()
        webViewManager = WebViewManager(this)
        proxyManager = ProxyManager(this)
        alarmManager = CaptchaAlarmManager(this)
        engine = PrSocialEngine(
            context = this,
            webViewManager = webViewManager,
            alarmManager = alarmManager,
            scope = serviceScope,
            shouldKeepRunningExternal = { isPersistedRunning(this) }
        )
        famsUpEngine = FamsUpEngine(
            context = this,
            webViewManager = webViewManager,
            alarmManager = alarmManager,
            scope = serviceScope,
            shouldKeepRunningExternal = { isPersistedRunning(this) }
        )

        val firebaseAuth = safeFirebaseAuth()
        firebaseAuth?.addAuthStateListener(authStateListener)
        startSubscriptionMonitor(firebaseAuth?.currentUser?.uid)
        registerScreenStateReceiver()
        startWebViewTimerKeepAlive()

        serviceScope.launch(Dispatchers.Main) {
            webViewManager.activeLiveWebTab.collectLatest {
                val viewport = overlayViewport
                if (overlayRoot != null && viewport != null) {
                    webViewManager.syncActiveTabPresentation(viewport)
                }
            }
        }
        serviceScope.launch(Dispatchers.Main) {
            webViewManager.viewerVersion.collectLatest {
                val viewport = overlayViewport
                if (overlayRoot != null && viewport != null) {
                    webViewManager.attachToOverlayViewport(viewport, overlayScreenW, overlayScreenH)
                }
            }
        }

        serviceScope.launch {
            proxyManager.refreshNordCountries()
            proxyManager.applyProxy()
        }

        // Handle OS restart where service is recreated (SERVICE_CREATE) without ACTION_START
        mainHandler.post {
            maybeAutoResumeIfPersisted("onCreate")
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        StopDiagnostics.recordEvent(
            this,
            "START_CMD",
            if (intent != null) "action=${intent.action ?: "none"}" else "intent=null (STICKY)"
        )
        promoteToForeground("PR Social Pro 24/7 Active")
        when (intent?.action) {
            ACTION_STOP -> {
                val reason = intent.getStringExtra(EXTRA_STOP_REASON) ?: "Stopped via notification Stop button"
                val stopTypeRaw = intent.getStringExtra(EXTRA_STOP_TYPE)
                val stopReason = StopReason.entries.firstOrNull { it.name == stopTypeRaw }
                    ?: StopReason.USER_MANUAL_STOP
                stopAutomationAndService(reason, stopReason)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val hours = intent.getIntExtra(
                    EXTRA_HOURS,
                    StatsRepository.getInstance(this).stats.value.selectedHours
                )
                val endAtMs = if (hours > 0) System.currentTimeMillis() + hours * 3_600_000L else 0L
                saveActiveRunState(isActive = true, isNonStop = hours <= 0, endAtMs = endAtMs)
                launchRunPipeline(isNonStop = hours <= 0, endAtMs = endAtMs)
            }
            else -> {
                val handled = maybeAutoResumeIfPersisted(
                    "onStartCommand(${if (intent == null) "null" else intent.action ?: "none"})"
                )
                if (handled == AutoResumeResult.EXPIRED) {
                    return START_NOT_STICKY
                } else if (handled == AutoResumeResult.NOT_PERSISTED) {
                    promoteToForeground("PR Social Pro 24/7 Host Ready")
                }
            }
        }
        return START_STICKY
    }

    private enum class AutoResumeResult {
        RESUMED,
        ALREADY_RUNNING,
        EXPIRED,
        NOT_PERSISTED
    }

    private fun maybeAutoResumeIfPersisted(trigger: String): AutoResumeResult {
        val shouldBeRunning = runPrefs.getBoolean(
            KEY_SHOULD_BE_RUNNING,
            runPrefs.getBoolean("is_active", false)
        )
        if (!shouldBeRunning) return AutoResumeResult.NOT_PERSISTED
        val isNonStop = runPrefs.getBoolean(KEY_IS_NON_STOP, false)
        val savedEndAtMs = runPrefs.getLong(
            KEY_HOUR_END_TIME_MS,
            runPrefs.getLong("end_at_ms", 0L)
        )
        val timerNotExpired = isNonStop || savedEndAtMs == 0L || savedEndAtMs > System.currentTimeMillis()
        if (!timerNotExpired) {
            stopAutomationAndService(
                reason = "Selected run timer expired while service restarted",
                stopReason = StopReason.HOUR_TIMER_EXPIRED
            )
            return AutoResumeResult.EXPIRED
        }
        if (isAnyEngineRunning() || !autoResumeGuard.compareAndSet(false, true)) {
            return AutoResumeResult.ALREADY_RUNNING
        }
        promoteToForeground("PR-Fams Pro 24/7 Active")
        acquireWakeLocks()
        StopDiagnostics.recordEvent(this, "AUTO_RESUME_AFTER_OS_KILL", "$trigger isNonStop=$isNonStop")
        StatsRepository.getInstance(this)
            .appendLog("Service restarted by system ($trigger) — resuming 24/7 automation")
        launchRunPipeline(isNonStop = isNonStop, endAtMs = savedEndAtMs)
        return AutoResumeResult.RESUMED
    }

    private fun launchRunPipeline(isNonStop: Boolean, endAtMs: Long) {
        autoResumeGuard.set(true)
        startForegroundNotification("Starting PR-Fams Pro...")
        acquireWakeLocks()
        startSilentMediaKeepAlive()
        webViewManager.setLowMemoryAutomationMode(true)
        webViewManager.setMainBackgroundMode(!isAppInForeground || !isScreenInteractive())
        scheduleResurrectionAlarm(delayMs = 90_000L, logEvent = false)
        val activeUid = safeFirebaseAuth()?.currentUser?.uid
        if (activeUid != monitoredUid || subscriptionMonitorJob == null) {
            startSubscriptionMonitor(activeUid)
        }
        val selectedSiteMode = AutomationPreferences.getInstance(this).famsUpSettings.value.siteMode
        serviceScope.launch {
            var proxyReady = false
            while (isActive && isPersistedRunning(this@AutomationForegroundService)) {
                val proxyOk = proxyManager.applyProxy()
                if (proxyOk || !proxyManager.state.value.isFailSafeBlocked) {
                    proxyReady = true
                    break
                }
                val msg = "Proxy Fail-Safe active — retrying in 10s (automation kept ON)"
                StatsRepository.getInstance(this@AutomationForegroundService)
                    .appendLog(msg, isError = true)
                updateNotification(msg)
                delay(10_000L)
            }
            if (!proxyReady || !isPersistedRunning(this@AutomationForegroundService)) {
                autoResumeGuard.set(false)
                return@launch
            }
            startHourCountdownUntil(isNonStop = isNonStop, endAtMs = endAtMs)
            launch(Dispatchers.Main) {
                if (!isPersistedRunning(this@AutomationForegroundService)) {
                    autoResumeGuard.set(false)
                    return@launch
                }
                val snap = SubscriptionRepository.sharedPlanState.value
                val now = trueServerNowMs().takeIf { it > 0L } ?: System.currentTimeMillis()
                val allowPr = snap == null || !snap.exists || snap.isFromCache || snap.isPrSocialActive(now)
                val allowFams = snap == null || !snap.exists || snap.isFromCache || snap.isFamsUpActive(now)

                if (selectedSiteMode.includesPrSocial() && allowPr) {
                    engine.start()
                }
                if (selectedSiteMode.includesFamsUp() && allowFams) {
                    famsUpEngine.start()
                }
                autoResumeGuard.set(false)
                if (!isAppInForeground || !isScreenInteractive()) {
                    attachFullViewport1PxOverlayHost()
                }
            }
        }
    }

    fun isAnyEngineRunning(): Boolean = engine.isRunning() || famsUpEngine.isRunning()

    fun setAppForegroundState(inForeground: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { setAppForegroundState(inForeground) }
            return
        }
        isAppInForeground = inForeground
        val screenOn = isScreenInteractive()
        if (::webViewManager.isInitialized) {
            webViewManager.setMainBackgroundMode(!inForeground || !screenOn)
        }
        if (inForeground && screenOn) {
            removeOverlayHost()
        } else if (isAnyEngineRunning() || isServiceRunning || isPersistedRunning(this)) {
            acquireWakeLocks()
            startSilentMediaKeepAlive()
            attachFullViewport1PxOverlayHost()
        }
    }

    fun stopAutomationAndService(reason: String, stopReason: StopReason? = null) {
        val resolvedReason = stopReason ?: inferAllowedStopReason(reason)
        if (resolvedReason == null) {
            val ignoredMsg = "Ignored unauthorized auto-stop request: $reason"
            StatsRepository.getInstance(this).appendLog(ignoredMsg, isError = true)
            return
        }

        val cleanReason = reason.trim().ifBlank { resolvedReason.name }
        val timeLabel = SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date())
        diagPrefs.edit()
            .putString("last_stop_reason", "[${resolvedReason.name}] $cleanReason")
            .putString("last_stop_time_label", timeLabel)
            .putLong("last_stop_timestamp_ms", System.currentTimeMillis())
            .commit()

        val isExpectedStop = resolvedReason == StopReason.USER_MANUAL_STOP ||
            resolvedReason == StopReason.HOUR_TIMER_EXPIRED
        StopDiagnostics.recordStopCalled(
            this,
            "[${resolvedReason.name}] $cleanReason",
            isExpected = isExpectedStop
        )
        autoResumeGuard.set(false)
        clearActiveRunState()
        cancelResurrectionAlarm()
        countdownJob?.cancel()
        stopSilentMediaKeepAlive()
        FamsUpMediaHelper.pendingProofUploadUri.set(null)
        if (::webViewManager.isInitialized) {
            webViewManager.setLowMemoryAutomationMode(false)
            webViewManager.setMainBackgroundMode(false)
        }
        if (::engine.isInitialized) engine.stopEngine(cleanReason)
        if (::famsUpEngine.isInitialized) famsUpEngine.stopEngine(cleanReason)
        removeOverlayHost()
        releaseWakeLocks()
        isServiceRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun inferAllowedStopReason(reason: String): StopReason? {
        val lower = reason.lowercase(Locale.US)
        return when {
            lower.contains("user") || lower.contains("notification stop") || lower.contains("signed out") ->
                StopReason.USER_MANUAL_STOP
            lower.contains("timer completed") || lower.contains("timer expired") ->
                StopReason.HOUR_TIMER_EXPIRED
            lower.contains("subscription expired") ->
                StopReason.SUBSCRIPTION_EXPIRED_VERIFIED
            lower.contains("blocked by admin") || lower.contains("session logged out remotely") ||
                lower.contains("device mismatch") || lower.contains("account suspended") ->
                StopReason.ACCOUNT_BANNED_OR_SESSION_REPLACED_VERIFIED
            else -> null
        }
    }

    private fun buildCombinedStatusLine(): String {
        val snap = StatsRepository.getInstance(this).stats.value
        val prOn = ::engine.isInitialized && engine.isRunning()
        val famsOn = ::famsUpEngine.isInitialized && famsUpEngine.isRunning()
        return when {
            prOn && famsOn -> "PR: ${snap.todayIgTasks} | FamsUp: ${snap.todayFamsUpTotalTasks}"
            famsOn -> "FamsUp: ${snap.todayFamsUpTotalTasks} | ${famsUpEngine.state.value.stepText}"
            else -> "IG: ${snap.todayIgTasks} | ${engine.state.value.stepText}"
        }
    }

    private fun startHourCountdownUntil(isNonStop: Boolean, endAtMs: Long) {
        countdownJob?.cancel()
        if (isNonStop) {
            engine.updateCountdownState(0L, isNonStop = true)
            famsUpEngine.updateCountdownState(0L, isNonStop = true)
            updateNotification("Running 24/7 Non-Stop • ${buildCombinedStatusLine()}")
            countdownJob = serviceScope.launch {
                while (isActive) {
                    delay(5_000L)
                    if (!isPersistedRunning(this@AutomationForegroundService)) break
                    updateNotification("Running 24/7 Non-Stop • ${buildCombinedStatusLine()}")
                }
            }
            return
        }

        countdownJob = serviceScope.launch {
            while (isActive && isPersistedRunning(this@AutomationForegroundService)) {
                val now = System.currentTimeMillis()
                val left = (endAtMs - now).coerceAtLeast(0L)
                engine.updateCountdownState(left, isNonStop = false)
                famsUpEngine.updateCountdownState(left, isNonStop = false)
                updateNotification("${formatDuration(left)} left • ${buildCombinedStatusLine()}")
                if (endAtMs > 0L && now >= endAtMs) {
                    launch(Dispatchers.Main) {
                        stopAutomationAndService(
                            reason = "Selected run timer completed",
                            stopReason = StopReason.HOUR_TIMER_EXPIRED
                        )
                    }
                    break
                }
                delay(1000L)
            }
        }
    }

    private fun saveActiveRunState(isActive: Boolean, isNonStop: Boolean, endAtMs: Long) {
        runPrefs.edit()
            .putBoolean(KEY_SHOULD_BE_RUNNING, isActive)
            .putBoolean("is_active", isActive)
            .putBoolean(KEY_IS_NON_STOP, isNonStop)
            .putLong(KEY_HOUR_END_TIME_MS, endAtMs)
            .putLong("end_at_ms", endAtMs)
            .commit()
    }

    private fun clearActiveRunState() {
        runPrefs.edit()
            .putBoolean(KEY_SHOULD_BE_RUNNING, false)
            .putBoolean("is_active", false)
            .putBoolean(KEY_IS_NON_STOP, false)
            .putLong(KEY_HOUR_END_TIME_MS, 0L)
            .putLong("end_at_ms", 0L)
            .commit()
    }

    private fun isScreenInteractive(): Boolean {
        return try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isInteractive
        } catch (_: Exception) {
            true
        }
    }

    private fun registerScreenStateReceiver() {
        if (screenStateReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        if (::webViewManager.isInitialized) {
                            webViewManager.setMainBackgroundMode(true)
                        }
                        if (isAnyEngineRunning() || isServiceRunning || isPersistedRunning(this@AutomationForegroundService)) {
                            acquireWakeLocks()
                            mainHandler.post {
                                attachFullViewport1PxOverlayHost()
                                webViewManager.keepWebViewsAwake()
                            }
                        }
                    }
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                        val screenOn = isScreenInteractive()
                        if (::webViewManager.isInitialized) {
                            webViewManager.setMainBackgroundMode(!isAppInForeground || !screenOn)
                        }
                        if (isAppInForeground && screenOn) {
                            mainHandler.post { removeOverlayHost() }
                        } else if (isAnyEngineRunning() || isServiceRunning || isPersistedRunning(this@AutomationForegroundService)) {
                            acquireWakeLocks()
                            mainHandler.post {
                                attachFullViewport1PxOverlayHost()
                                webViewManager.keepWebViewsAwake()
                            }
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenStateReceiver = receiver
        } catch (_: Exception) {
        }
    }

    private fun ensureFirebaseInitialized() {
        FirebaseBootstrap.ensureInitialized(applicationContext)
    }

    private fun safeFirebaseAuth(): FirebaseAuth? = FirebaseBootstrap.auth(this)

    private fun safeFirebaseFirestore(@Suppress("UNUSED_PARAMETER") dbId: String): FirebaseFirestore? =
        FirebaseBootstrap.firestore(this)

    private fun trueServerNowMs(): Long =
        if (hasVerifiedServerTime) System.currentTimeMillis() + serverTimeOffsetMs else 0L

    private suspend fun syncVerifiedServerOffset(uid: String) {
        val db = safeFirebaseFirestore("default") ?: return
        try {
            val pingRef = db.collection("users")
                .document(uid)
                .collection("meta")
                .document("time")
            val before = System.currentTimeMillis()
            pingRef.set(
                mapOf("serverPing" to FieldValue.serverTimestamp()),
                SetOptions.merge()
            ).await()
            val snap = pingRef.get(Source.SERVER).await()
            val after = System.currentTimeMillis()
            val serverMs = snap.getTimestamp("serverPing")?.toDate()?.time ?: return
            val localMid = (before + after) / 2L
            serverTimeOffsetMs = serverMs - localMid
            hasVerifiedServerTime = true
            SubscriptionRepository.updateSharedServerTimeOffset(serverTimeOffsetMs)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Never stop or fail on transient Firestore offline/timeout errors
        }
    }

    private fun startSubscriptionMonitor(uid: String? = safeFirebaseAuth()?.currentUser?.uid) {
        subscriptionMonitorJob?.cancel()
        subscriptionMonitorJob = null
        expiryCheckJob?.cancel()
        expiryCheckJob = null
        monitoredUid = uid
        verifiedExpiresAtMs = 0L
        verifiedStatus = null
        verifiedFamsUpExpiresAtMs = 0L
        verifiedFamsUpStatus = null
        if (uid.isNullOrBlank()) {
            SubscriptionRepository.stopSharedUserListener()
            return
        }
        val db = FirebaseBootstrap.firestore(this) ?: return
        val docRef = db.collection("users").document(uid)

        SubscriptionRepository.startSharedUserListener(this, uid)

        serviceScope.launch {
            syncVerifiedServerOffset(uid)
        }

        subscriptionMonitorJob = serviceScope.launch {
            SubscriptionRepository.sharedPlanState.collect { snap ->
                if (snap == null || snap.uid != uid || !snap.exists) return@collect

                // NEVER stop automation based on stale local cache snapshots
                if (snap.isFromCache) return@collect

                if (snap.isBlocked) {
                    if (isAnyEngineRunning() || isServiceRunning || isPersistedRunning(this@AutomationForegroundService)) {
                        mainHandler.post {
                            StatsRepository.getInstance(this@AutomationForegroundService)
                                .appendLog("Account blocked by Admin — automation stopped", isError = true)
                            stopAutomationAndService(
                                reason = "Account blocked by Admin",
                                stopReason = StopReason.ACCOUNT_BANNED_OR_SESSION_REPLACED_VERIFIED
                            )
                        }
                    }
                    return@collect
                }

                verifiedStatus = snap.planStatus
                verifiedExpiresAtMs = snap.expiresAtMs
                verifiedFamsUpStatus = snap.planStatusFamsUp
                verifiedFamsUpExpiresAtMs = if (snap.planType.equals("combo", true) && snap.expiresAtMs > snap.expiresAtFamsUpMs) {
                    snap.expiresAtMs
                } else {
                    snap.expiresAtFamsUpMs
                }

                if (!isAnyEngineRunning() && !isServiceRunning && !isPersistedRunning(this@AutomationForegroundService)) {
                    return@collect
                }

                val siteMode = AutomationPreferences.getInstance(this@AutomationForegroundService).famsUpSettings.value.siteMode
                val prInUse = engine.isRunning() || siteMode.includesPrSocial()
                val famsInUse = famsUpEngine.isRunning() || siteMode.includesFamsUp()

                val prExplicitlyOff = snap.isRevoked || snap.planType == "none"
                val famsComboOk = !snap.isRevoked && snap.planType.equals("combo", true)
                val famsExplicitlyOff = !famsComboOk && (snap.isFamsUpRevoked || snap.planTypeFamsUp == "none")

                val currentServerNow = trueServerNowMs()
                val prExpired = currentServerNow > 0L && snap.expiresAtMs > 0L && currentServerNow >= snap.expiresAtMs
                val famsEffectiveExp = if (famsComboOk) maxOf(snap.expiresAtMs, snap.expiresAtFamsUpMs) else snap.expiresAtFamsUpMs
                val famsExpired = currentServerNow > 0L && famsEffectiveExp > 0L && currentServerNow >= famsEffectiveExp

                val needServerVerify = (prInUse && (prExplicitlyOff || prExpired)) ||
                    (famsInUse && (famsExplicitlyOff || famsExpired))

                if (needServerVerify) {
                    serviceScope.launch {
                        verifyWithServerBeforeStopping(uid, docRef)
                    }
                }
            }
        }

        expiryCheckJob = serviceScope.launch {
            while (isActive) {
                delay(30_000L)
                if (!isAnyEngineRunning() && !isPersistedRunning(this@AutomationForegroundService)) continue
                if (!hasVerifiedServerTime) {
                    syncVerifiedServerOffset(uid)
                }
                val serverNow = trueServerNowMs()
                if (serverNow <= 0L) continue

                val siteMode = AutomationPreferences.getInstance(this@AutomationForegroundService).famsUpSettings.value.siteMode
                val prExp = verifiedExpiresAtMs
                val famsExp = verifiedFamsUpExpiresAtMs
                val prCheckDue = (engine.isRunning() || siteMode.includesPrSocial()) && prExp > 0L && serverNow >= prExp
                val famsCheckDue = (famsUpEngine.isRunning() || siteMode.includesFamsUp()) && famsExp > 0L && serverNow >= famsExp

                if (prCheckDue || famsCheckDue) {
                    syncVerifiedServerOffset(uid)
                    val refreshedNow = trueServerNowMs()
                    val recheckPr = (engine.isRunning() || siteMode.includesPrSocial()) && prExp > 0L && refreshedNow >= prExp
                    val recheckFams = (famsUpEngine.isRunning() || siteMode.includesFamsUp()) && famsExp > 0L && refreshedNow >= famsExp
                    if (refreshedNow > 0L && (recheckPr || recheckFams)) {
                        verifyWithServerBeforeStopping(uid, docRef)
                    }
                }
            }
        }
    }

    private suspend fun verifyWithServerBeforeStopping(
        uid: String,
        docRef: com.google.firebase.firestore.DocumentReference
    ) {
        try {
            val freshSnap = docRef.get(Source.SERVER).await()
            if (!freshSnap.exists()) return

            // Publish verified server state to shared StateFlow so MainActivity & Dashboard sync instantly
            SubscriptionRepository.publishUserSnapshot(uid, freshSnap)
            val parsed = SubscriptionRepository.parseAuthoritativePlan(uid, freshSnap)

            if (parsed.isBlocked) {
                if (isAnyEngineRunning() || isServiceRunning || isPersistedRunning(this)) {
                    mainHandler.post {
                        StatsRepository.getInstance(this@AutomationForegroundService)
                            .appendLog("Account blocked by Admin — automation stopped", isError = true)
                        stopAutomationAndService(
                            reason = "Account blocked by Admin",
                            stopReason = StopReason.ACCOUNT_BANNED_OR_SESSION_REPLACED_VERIFIED
                        )
                    }
                }
                return
            }

            verifiedStatus = parsed.planStatus
            verifiedExpiresAtMs = parsed.expiresAtMs
            verifiedFamsUpStatus = parsed.planStatusFamsUp
            verifiedFamsUpExpiresAtMs = if (parsed.planType.equals("combo", true) && parsed.expiresAtMs > parsed.expiresAtFamsUpMs) {
                parsed.expiresAtMs
            } else {
                parsed.expiresAtFamsUpMs
            }

            if (!hasVerifiedServerTime) {
                syncVerifiedServerOffset(uid)
            }
            val serverNow = trueServerNowMs().takeIf { it > 0L } ?: return

            val siteMode = AutomationPreferences.getInstance(this).famsUpSettings.value.siteMode
            val prActive = parsed.isPrSocialActive(serverNow)
            val famsActive = parsed.isFamsUpActive(serverNow)

            mainHandler.post {
                val prWasRunning = engine.isRunning()
                val famsWasRunning = famsUpEngine.isRunning()

                if (prWasRunning && !prActive) {
                    engine.stopEngine("PR Social subscription expired/revoked (server verified)")
                    StatsRepository.getInstance(this@AutomationForegroundService)
                        .appendLog("PR Social plan inactive — stopped PR Social engine", isError = true)
                }
                if (famsWasRunning && !famsActive) {
                    famsUpEngine.stopEngine("FamsUpTasks subscription expired/revoked (server verified)")
                    StatsRepository.getInstance(this@AutomationForegroundService)
                        .appendLog("FamsUpTasks plan inactive — stopped FamsUp engine", isError = true)
                }

                val canKeepPr = siteMode.includesPrSocial() && prActive
                val canKeepFams = siteMode.includesFamsUp() && famsActive
                if (!canKeepPr && !canKeepFams && (isServiceRunning || isPersistedRunning(this@AutomationForegroundService))) {
                    val reason = "Subscription expired or revoked (server verified)"
                    StatsRepository.getInstance(this@AutomationForegroundService)
                        .appendLog("$reason — automation stopped", isError = true)
                    stopAutomationAndService(
                        reason = reason,
                        stopReason = StopReason.SUBSCRIPTION_EXPIRED_VERIFIED
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Transient offline/timeout error — NEVER stop the running engine
        }
    }

    private fun parsePlanFromSnap(snap: DocumentSnapshot): Pair<String, Long> {
        val parsed = SubscriptionRepository.parseAuthoritativePlan(monitoredUid.orEmpty(), snap)
        return parsed.planStatus to parsed.expiresAtMs
    }

    private fun parseFlexibleTimeMs(raw: Any?): Long? {
        return when (raw) {
            is Timestamp -> raw.toDate().time
            is Number -> {
                val v = raw.toLong()
                if (v in 1L..9_999_999_999L) v * 1000L else v
            }
            is String -> {
                val trimmed = raw.trim()
                trimmed.toLongOrNull()?.let { v ->
                    return if (v in 1L..9_999_999_999L) v * 1000L else v
                }
                val patterns = listOf(
                    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                    "yyyy-MM-dd'T'HH:mm:ss'Z'",
                    "yyyy-MM-dd HH:mm:ss",
                    "yyyy-MM-dd"
                )
                for (p in patterns) {
                    try {
                        val sdf = SimpleDateFormat(p, Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }
                        sdf.parse(trimmed)?.let { return it.time }
                    } catch (_: Exception) {
                    }
                }
                null
            }
            else -> null
        }
    }

    private fun startWebViewTimerKeepAlive() {
        timerKeepAliveJob?.cancel()
        timerKeepAliveJob = serviceScope.launch(Dispatchers.Main) {
            while (isActive) {
                try {
                    if (isAnyEngineRunning() || isServiceRunning || isPersistedRunning(this@AutomationForegroundService)) {
                        acquireWakeLocks()
                        startSilentMediaKeepAlive()
                        if (!isAppInForeground || !isScreenInteractive()) {
                            val vp = overlayViewport
                            if (overlayRoot == null || vp == null) {
                                attachFullViewport1PxOverlayHost()
                            } else if (webViewManager.allWebViews().any { it.parent !== vp }) {
                                webViewManager.attachToOverlayViewport(vp, overlayScreenW, overlayScreenH)
                            }
                        }
                        webViewManager.keepWebViewsAwake()
                        val nowElapsed = SystemClock.elapsedRealtime()
                        if (nowElapsed - lastWatchdogAlarmRefreshMs >= 45_000L) {
                            lastWatchdogAlarmRefreshMs = nowElapsed
                            scheduleResurrectionAlarm(delayMs = 90_000L, logEvent = false)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w("PRSocialService", "Keep-alive tick recovered: ${t.message}")
                }
                delay(2_000L)
            }
        }
    }

    private fun startSilentMediaKeepAlive() {
        if (mediaSessionStartMs <= 0L) {
            mediaSessionStartMs = SystemClock.elapsedRealtime()
        }
        val playbackPos = (SystemClock.elapsedRealtime() - mediaSessionStartMs).coerceAtLeast(0L)
        if (mediaSession == null) {
            try {
                val session = MediaSession(this, "PRSocialProKeepAlive").apply {
                    @Suppress("DEPRECATION")
                    setFlags(
                        MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                            MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
                    )
                    val playbackState = PlaybackState.Builder()
                        .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE)
                        .setState(PlaybackState.STATE_PLAYING, playbackPos, 1.0f)
                        .build()
                    setPlaybackState(playbackState)
                    isActive = true
                }
                mediaSession = session
            } catch (_: Exception) {
            }
        } else {
            try {
                val playbackState = PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE)
                    .setState(PlaybackState.STATE_PLAYING, playbackPos, 1.0f)
                    .build()
                mediaSession?.setPlaybackState(playbackState)
                mediaSession?.isActive = true
            } catch (_: Exception) {
            }
        }

        if (silentAudioTrack == null) {
            silentAudioTrack = createSilentAudioTrack()
        }

        if (audioKeepAliveJob?.isActive != true) {
            audioKeepAliveJob = serviceScope.launch(Dispatchers.IO) {
                val silentChunk = ByteArray(1600) // ~100ms of 8kHz 16-bit mono PCM silence
                var tickCount = 0
                while (isActive && (isServiceRunning || isAnyEngineRunning() || isPersistedRunning(this@AutomationForegroundService))) {
                    try {
                        var tr = silentAudioTrack
                        if (tr == null) {
                            tr = createSilentAudioTrack()
                            silentAudioTrack = tr
                        }
                        if (tr != null) {
                            if (tr.playState != AudioTrack.PLAYSTATE_PLAYING) {
                                tr.play()
                            }
                            val written = tr.write(silentChunk, 0, silentChunk.size, AudioTrack.WRITE_BLOCKING)
                            if (written < 0) {
                                releaseSilentAudioTrack(tr)
                                silentAudioTrack = createSilentAudioTrack()
                                delay(250L)
                            }
                        } else {
                            delay(500L)
                        }
                        tickCount++
                        if (tickCount % 40 == 0) {
                            val pos = (SystemClock.elapsedRealtime() - mediaSessionStartMs).coerceAtLeast(0L)
                            val st = PlaybackState.Builder()
                                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE)
                                .setState(PlaybackState.STATE_PLAYING, pos, 1.0f)
                                .build()
                            mediaSession?.setPlaybackState(st)
                            mediaSession?.isActive = true
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        releaseSilentAudioTrack(silentAudioTrack)
                        silentAudioTrack = createSilentAudioTrack()
                        delay(500L)
                    }
                }
            }
        }
    }

    private fun createSilentAudioTrack(): AudioTrack? {
        return try {
            val sampleRate = 8000
            val minBytes = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(minBytes * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also {
                    it.setVolume(0.001f)
                    it.play()
                }
        } catch (_: Throwable) {
            null
        }
    }

    private fun releaseSilentAudioTrack(track: AudioTrack?) {
        if (track == null) return
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
            }
            track.stop()
            track.release()
        } catch (_: Exception) {
        }
    }

    private fun stopSilentMediaKeepAlive() {
        audioKeepAliveJob?.cancel()
        audioKeepAliveJob = null
        try {
            silentAudioTrack?.apply {
                if (playState == AudioTrack.PLAYSTATE_PLAYING) {
                    pause()
                }
                stop()
                release()
            }
        } catch (_: Exception) {
        }
        silentAudioTrack = null
        try {
            mediaSession?.apply {
                isActive = false
                release()
            }
        } catch (_: Exception) {
        }
        mediaSession = null
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLocks() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PRSocialPro::EngineWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire()
            }
        } catch (_: Exception) {
        }

        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (wifiHighPerfLock == null) {
                @Suppress("DEPRECATION")
                wifiHighPerfLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "PRSocialPro::WifiHighPerfLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiHighPerfLock?.isHeld == false) {
                wifiHighPerfLock?.acquire()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (wifiLowLatencyLock == null) {
                    wifiLowLatencyLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "PRSocialPro::WifiLowLatencyLock").apply {
                        setReferenceCounted(false)
                    }
                }
                if (wifiLowLatencyLock?.isHeld == false) {
                    wifiLowLatencyLock?.acquire()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        try {
            if (wifiHighPerfLock?.isHeld == true) wifiHighPerfLock?.release()
        } catch (_: Exception) {
        }
        try {
            if (wifiLowLatencyLock?.isHeld == true) wifiLowLatencyLock?.release()
        } catch (_: Exception) {
        }
    }

    private fun attachFullViewport1PxOverlayHost() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { attachFullViewport1PxOverlayHost() }
            return
        }
        if (overlayRoot != null) {
            webViewManager.keepWebViewsAwake()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            // Do NOT detach WebViewContainer into nowhere when overlay permission is missing; keep safely attached
            webViewManager.ensureSizedIfDetached()
            webViewManager.keepWebViewsAwake()
            return
        }

        val metrics = resources.displayMetrics
        val portraitWidthPx = minOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(720)
        val portraitHeightPx = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1280)
        overlayScreenW = portraitWidthPx
        overlayScreenH = portraitHeightPx

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val outer = object : FrameLayout(this) {
            override fun onConfigurationChanged(newConfig: Configuration?) {
                // Intentionally ignore rotation/config changes so background WebViews never resize to landscape
            }
        }.apply {
            alpha = 0.01f
            clipChildren = false
            clipToPadding = false
        }
        val innerViewport = object : FrameLayout(this) {
            override fun onConfigurationChanged(newConfig: Configuration?) {
                // Keep inner WebView container permanently locked to portrait dimensions
            }

            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(
                    MeasureSpec.makeMeasureSpec(portraitWidthPx, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(portraitHeightPx, MeasureSpec.EXACTLY)
                )
            }
        }.apply {
            layoutParams = FrameLayout.LayoutParams(portraitWidthPx, portraitHeightPx)
        }

        try {
            webViewManager.attachToOverlayViewport(innerViewport, portraitWidthPx, portraitHeightPx)
            outer.addView(innerViewport)

            // Leave params.screenOrientation unset/UNSPECIFIED so user can freely rotate other foreground apps
            val params = WindowManager.LayoutParams(
                1,
                1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
            }

            wm.addView(outer, params)
            overlayWindowManager = wm
            overlayRoot = outer
            overlayViewport = innerViewport
            _overlayActive.value = true

            // Guard against Activity Compose update stealing WebViews back on ON_PAUSE/ON_STOP frame
            val reclaimIfNeeded = Runnable {
                val vp = overlayViewport
                if (vp != null && (!isAppInForeground || !isScreenInteractive()) && (isServiceRunning || isAnyEngineRunning())) {
                    if (webViewManager.allWebViews().any { it.parent !== vp }) {
                        webViewManager.attachToOverlayViewport(vp, overlayScreenW, overlayScreenH)
                    } else {
                        webViewManager.keepWebViewsAwake()
                    }
                }
            }
            mainHandler.postDelayed(reclaimIfNeeded, 150L)
            mainHandler.postDelayed(reclaimIfNeeded, 450L)
        } catch (_: Exception) {
            webViewManager.detachFromOverlayViewport(innerViewport)
            overlayWindowManager = null
            overlayRoot = null
            overlayViewport = null
            _overlayActive.value = false
        }
    }

    private fun removeOverlayHost() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { removeOverlayHost() }
            return
        }
        val root = overlayRoot
        val viewport = overlayViewport
        val wm = overlayWindowManager ?: (getSystemService(Context.WINDOW_SERVICE) as WindowManager)
        if (root != null) {
            try {
                webViewManager.detachFromOverlayViewport(viewport)
                wm.removeViewImmediate(root)
            } catch (_: Exception) {
                try {
                    wm.removeView(root)
                } catch (_: Exception) {
                }
            }
        }
        overlayWindowManager = null
        overlayRoot = null
        overlayViewport = null
        _overlayActive.value = false
    }

    private fun promoteToForeground(content: String, mediaPlaybackOnly: Boolean = false) {
        try {
            val notification = buildNotification(content)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (mediaPlaybackOnly) {
                    try {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                        )
                    } catch (e: Exception) {
                        StopDiagnostics.recordEvent(this, "FGS_FALLBACK", "mediaPlayback failed: ${e::class.java.simpleName}")
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } else {
                    val combinedType =
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    try {
                        startForeground(NOTIFICATION_ID, notification, combinedType)
                    } catch (e1: Exception) {
                        StopDiagnostics.recordEvent(this, "FGS_FALLBACK", "dataSync|mediaPlayback failed: ${e1::class.java.simpleName}")
                        try {
                            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                        } catch (e2: Exception) {
                            StopDiagnostics.recordEvent(this, "FGS_FALLBACK", "dataSync failed: ${e2::class.java.simpleName}")
                            try {
                                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                            } catch (e3: Exception) {
                                StopDiagnostics.recordEvent(this, "FGS_FALLBACK", "mediaPlayback failed: ${e3::class.java.simpleName}")
                                startForeground(NOTIFICATION_ID, notification)
                            }
                        }
                    }
                }
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            lastNotificationUpdateMs = SystemClock.elapsedRealtime()
            lastNotificationText = content
        } catch (e: Exception) {
            StopDiagnostics.recordEvent(this, "FGS_ERROR", "${e::class.java.simpleName}: ${e.message.orEmpty().take(100)}")
        }
    }

    private fun startForegroundNotification(content: String) {
        isServiceRunning = true
        try {
            promoteToForeground(content)
        } catch (_: Exception) {
            if (!isPersistedRunning(this)) {
                isServiceRunning = false
            }
        }
    }

    private fun updateNotification(content: String, force: Boolean = false) {
        try {
            val now = SystemClock.elapsedRealtime()
            if (!force) {
                if (content == lastNotificationText) return
                if (now - lastNotificationUpdateMs < NOTIFICATION_UPDATE_INTERVAL_MS) return
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(content))
            lastNotificationUpdateMs = now
            lastNotificationText = content
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, AutomationForegroundService::class.java).apply {
            action = ACTION_STOP
            putExtra(EXTRA_STOP_REASON, "Stopped via notification Stop button")
            putExtra(EXTRA_STOP_TYPE, StopReason.USER_MANUAL_STOP.name)
        }
        val stopPi = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("PR-Fams Pro • Active")
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(pi)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPi)
            .build()
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(
            CHANNEL_ID,
            "PR-Fams Pro 24/7 Engine",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps PR Social & FamsUpTasks automation running 24/7"
        }
        nm.createNotificationChannel(ch)
    }

    private fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    private fun scheduleResurrectionAlarm(delayMs: Long = 2_500L, logEvent: Boolean = true) {
        try {
            val shouldBeRunning = runPrefs.getBoolean(
                KEY_SHOULD_BE_RUNNING,
                runPrefs.getBoolean("is_active", false)
            )
            if (!shouldBeRunning) return
            val isNonStop = runPrefs.getBoolean(KEY_IS_NON_STOP, false)
            val savedEndAtMs = runPrefs.getLong(
                KEY_HOUR_END_TIME_MS,
                runPrefs.getLong("end_at_ms", 0L)
            )
            if (!isNonStop && savedEndAtMs > 0L && System.currentTimeMillis() >= savedEndAtMs) {
                return
            }
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val restartIntent = Intent(this, ServiceRestartReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                this,
                7029,
                restartIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            am.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + delayMs,
                pi
            )
            lastWatchdogAlarmRefreshMs = SystemClock.elapsedRealtime()
            if (logEvent) {
                StopDiagnostics.recordEvent(this, "RESTART_SCHEDULED", "${delayMs / 1000L}s AlarmManager wake")
            }
        } catch (e: Exception) {
            StopDiagnostics.recordEvent(this, "RESTART_ALARM_ERR", "${e::class.java.simpleName}: ${e.message.orEmpty().take(100)}")
        }
    }

    private fun cancelResurrectionAlarm() {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val restartIntent = Intent(this, ServiceRestartReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                this,
                7029,
                restartIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        } catch (_: Exception) {
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::webViewManager.isInitialized) return
        val aggressive = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        val shouldTrim = aggressive ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        if (shouldTrim) {
            webViewManager.trimMemory(aggressive = aggressive)
            val now = SystemClock.elapsedRealtime()
            if (aggressive && now - lastTrimLogMs >= 60_000L) {
                lastTrimLogMs = now
                StopDiagnostics.recordEvent(this, "TRIM_MEMORY", "level=$level aggressive=$aggressive")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        super.onLowMemory()
        if (::webViewManager.isInitialized) {
            webViewManager.trimMemory(aggressive = true)
            val now = SystemClock.elapsedRealtime()
            if (now - lastTrimLogMs >= 60_000L) {
                lastTrimLogMs = now
                StopDiagnostics.recordEvent(this, "LOW_MEMORY", "trimmed caches")
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // NEVER stop active timer or service on task removal; keep 1px overlay host alive
        if (isServiceRunning || isAnyEngineRunning() || isPersistedRunning(this)) {
            StopDiagnostics.recordEvent(this, "TASK_REMOVED", "Keeping alive + scheduling resurrection guard")
            acquireWakeLocks()
            setAppForegroundState(false)
            scheduleResurrectionAlarm()
            val status = engine.state.value
            val isNonStop = status.isNonStop || runPrefs.getBoolean(KEY_IS_NON_STOP, false)
            val remaining = status.remainingTimerMs
            val line = buildCombinedStatusLine()
            val label = if (isNonStop) "Running 24/7 Non-Stop • $line"
            else "${formatDuration(remaining)} left • $line"
            updateNotification(label)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        StopDiagnostics.recordEvent(this, "ON_TIMEOUT", "fgsType=$fgsType")
        if (isPersistedRunning(this) || isServiceRunning || isAnyEngineRunning()) {
            // Re-promote to mediaPlayback only to bypass Android 15 6h dataSync limit — NEVER stop automation
            promoteToForeground("PR Social Pro 24/7 Active", mediaPlaybackOnly = true)
            StatsRepository.getInstance(this)
                .appendLog("Android timeout (fgsType=$fgsType) — re-promoted to mediaPlayback, keeping automation ON")
            return
        }
        super.onTimeout(startId, fgsType)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        // Keep background overlay WebViews strictly locked to portrait dimensions on system rotation
        val vp = overlayViewport
        if (vp != null && overlayScreenW > 0 && overlayScreenH > 0) {
            mainHandler.post {
                val pw = minOf(overlayScreenW, overlayScreenH)
                val ph = maxOf(overlayScreenW, overlayScreenH)
                webViewManager.enforcePortraitSizeOnOverlay(vp, pw, ph)
            }
        }
        super.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        val shouldResurrect = isPersistedRunning(this)
        StopDiagnostics.recordEvent(this, "SERVICE_DESTROY", "shouldBeRunning=$shouldResurrect")
        if (shouldResurrect) {
            scheduleResurrectionAlarm()
        }
        super.onDestroy()
        try {
            screenStateReceiver?.let { unregisterReceiver(it) }
        } catch (_: Exception) {
        }
        screenStateReceiver = null
        try { safeFirebaseAuth()?.removeAuthStateListener(authStateListener) } catch (_: Exception) {}
        subscriptionMonitorJob?.cancel()
        subscriptionMonitorJob = null
        expiryCheckJob?.cancel()
        countdownJob?.cancel()
        timerKeepAliveJob?.cancel()
        stopSilentMediaKeepAlive()
        removeOverlayHost()
        releaseWakeLocks()
        proxyManager.shutdown()
        webViewManager.destroy()
        serviceJob.cancel()
        isServiceRunning = false
    }
}
