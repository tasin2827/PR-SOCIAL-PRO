package com.example.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.net.wifi.WifiManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.alarm.CaptchaAlarmManager
import com.example.automation.PrSocialEngine
import com.example.automation.WebViewManager
import com.example.config.FirebaseBootstrap
import com.example.proxy.ProxyManager
import com.example.stats.StatsRepository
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class AutomationForegroundService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): AutomationForegroundService = this@AutomationForegroundService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var webViewManager: WebViewManager
        private set
    lateinit var proxyManager: ProxyManager
        private set
    lateinit var alarmManager: CaptchaAlarmManager
        private set
    lateinit var engine: PrSocialEngine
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
    private var virtualDisplay: VirtualDisplay? = null
    private var virtualImageReader: ImageReader? = null
    private var screenStateReceiver: BroadcastReceiver? = null
    private val runPrefs by lazy { getSharedPreferences("pr_social_service_run", Context.MODE_PRIVATE) }
    @Volatile
    private var isAppInForeground = true

    private var countdownJob: Job? = null
    private var timerKeepAliveJob: Job? = null
    private var expiryCheckJob: Job? = null
    private var subscriptionListener: ListenerRegistration? = null
    private var monitoredUid: String? = null
    @Volatile
    private var serverTimeOffsetMs: Long = 0L
    @Volatile
    private var hasVerifiedServerTime: Boolean = false
    @Volatile
    private var verifiedExpiresAtMs: Long = 0L
    @Volatile
    private var verifiedStatus: String? = null
    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val uid = firebaseAuth.currentUser?.uid
        if (uid != monitoredUid) {
            startSubscriptionMonitor(uid)
        }
    }

    private val _overlayActive = MutableStateFlow(false)
    val overlayActive: StateFlow<Boolean> = _overlayActive.asStateFlow()

    companion object {
        const val CHANNEL_ID = "pr_social_pro_24_7"
        const val NOTIFICATION_ID = 7021
        const val ACTION_START = "com.tasin.prsocialpro.START"
        const val ACTION_STOP = "com.tasin.prsocialpro.STOP"
        const val EXTRA_HOURS = "extra_hours"

        @Volatile
        var isServiceRunning: Boolean = false
            private set
    }

    override fun onCreate() {
        super.onCreate()
        ensureFirebaseInitialized()
        createNotificationChannel()
        webViewManager = WebViewManager(this)
        proxyManager = ProxyManager(this)
        alarmManager = CaptchaAlarmManager(this)
        engine = PrSocialEngine(this, webViewManager, alarmManager, serviceScope)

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
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAutomationAndService()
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
                val wasActive = runPrefs.getBoolean("is_active", false)
                val wasNonStop = runPrefs.getBoolean("is_non_stop", false)
                val savedEndAtMs = runPrefs.getLong("end_at_ms", 0L)
                val remaining = savedEndAtMs - System.currentTimeMillis()
                if (wasActive && (wasNonStop || remaining > 5_000L)) {
                    launchRunPipeline(isNonStop = wasNonStop, endAtMs = savedEndAtMs)
                } else {
                    if (wasActive) clearActiveRunState()
                    startForegroundNotification("PR Social Pro 24/7 Host Ready")
                }
            }
        }
        return START_STICKY
    }

    private fun launchRunPipeline(isNonStop: Boolean, endAtMs: Long) {
        startForegroundNotification("Starting PR Social Pro...")
        acquireWakeLocks()
        val activeUid = safeFirebaseAuth()?.currentUser?.uid
        if (activeUid != monitoredUid || subscriptionListener == null) {
            startSubscriptionMonitor(activeUid)
        }
        serviceScope.launch {
            val proxyOk = proxyManager.applyProxy()
            if (!proxyOk && proxyManager.state.value.isFailSafeBlocked) {
                StatsRepository.getInstance(this@AutomationForegroundService)
                    .appendLog("Proxy Fail-Safe blocked start: fix proxy in Settings", isError = true)
                launch(Dispatchers.Main) {
                    engine.stop("Proxy Fail-Safe blocked start: fix proxy in Settings")
                    stopAutomationAndService()
                }
                return@launch
            }
            startHourCountdownUntil(isNonStop = isNonStop, endAtMs = endAtMs)
            launch(Dispatchers.Main) {
                engine.start()
                if (!isAppInForeground || !isScreenInteractive()) {
                    attachFullViewport1PxOverlayHost()
                }
            }
        }
    }

    fun setAppForegroundState(inForeground: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { setAppForegroundState(inForeground) }
            return
        }
        isAppInForeground = inForeground
        val screenOn = isScreenInteractive()
        if (inForeground && screenOn) {
            removeOverlayHost()
        } else if (engine.isRunning() || isServiceRunning) {
            acquireWakeLocks()
            attachFullViewport1PxOverlayHost()
        }
    }

    fun stopAutomationAndService() {
        clearActiveRunState()
        countdownJob?.cancel()
        engine.stop("Automation stopped")
        removeOverlayHost()
        releaseWakeLocks()
        isServiceRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startHourCountdownUntil(isNonStop: Boolean, endAtMs: Long) {
        countdownJob?.cancel()
        if (isNonStop) {
            engine.updateCountdownState(0L, isNonStop = true)
            updateNotification("Running 24/7 Non-Stop • ${engine.state.value.stepText}")
            countdownJob = serviceScope.launch {
                while (true) {
                    delay(5_000L)
                    if (!isServiceRunning) break
                    updateNotification("Running 24/7 Non-Stop • ${engine.state.value.stepText}")
                }
            }
            return
        }

        countdownJob = serviceScope.launch {
            while (true) {
                val left = (endAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
                engine.updateCountdownState(left, isNonStop = false)
                val status = engine.state.value
                updateNotification("${formatDuration(left)} left • ${status.stepText}")
                if (left <= 0L) {
                    launch(Dispatchers.Main) {
                        stopAutomationAndService()
                    }
                    break
                }
                delay(1000L)
            }
        }
    }

    private fun saveActiveRunState(isActive: Boolean, isNonStop: Boolean, endAtMs: Long) {
        runPrefs.edit()
            .putBoolean("is_active", isActive)
            .putBoolean("is_non_stop", isNonStop)
            .putLong("end_at_ms", endAtMs)
            .apply()
    }

    private fun clearActiveRunState() {
        runPrefs.edit()
            .putBoolean("is_active", false)
            .putBoolean("is_non_stop", false)
            .putLong("end_at_ms", 0L)
            .apply()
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
                        if (engine.isRunning() || isServiceRunning) {
                            acquireWakeLocks()
                            mainHandler.post {
                                attachFullViewport1PxOverlayHost()
                                webViewManager.keepWebViewsAwake()
                            }
                        }
                    }
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                        if (isAppInForeground && isScreenInteractive()) {
                            mainHandler.post { removeOverlayHost() }
                        } else if (engine.isRunning() || isServiceRunning) {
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
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Never stop or fail on transient Firestore offline/timeout errors
        }
    }

    private fun startSubscriptionMonitor(uid: String? = safeFirebaseAuth()?.currentUser?.uid) {
        subscriptionListener?.remove()
        subscriptionListener = null
        expiryCheckJob?.cancel()
        expiryCheckJob = null
        monitoredUid = uid
        verifiedExpiresAtMs = 0L
        verifiedStatus = null
        if (uid.isNullOrBlank()) return
        val db = FirebaseBootstrap.firestore(this) ?: return
        val docRef = db.collection("users").document(uid)

        serviceScope.launch {
            syncVerifiedServerOffset(uid)
        }

        subscriptionListener = docRef.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
            // NEVER stop on Firestore offline/timeout errors
            if (err != null) return@addSnapshotListener
            if (snap == null || !snap.exists()) return@addSnapshotListener
            // NEVER stop based on stale local cache snapshots
            if (snap.metadata.isFromCache) return@addSnapshotListener

            val (status, expMs) = parsePlanFromSnap(snap)
            verifiedStatus = status
            if (expMs > 0L) verifiedExpiresAtMs = expMs

            if (!engine.isRunning()) return@addSnapshotListener
            val isPlanClaimedActive = status == "active" || status == "trial"
            val currentServerNow = trueServerNowMs()
            val possiblyExpired = !isPlanClaimedActive || (currentServerNow > 0L && expMs in 1L..currentServerNow)
            if (!possiblyExpired) return@addSnapshotListener

            serviceScope.launch {
                verifyWithServerBeforeStopping(uid, docRef)
            }
        }

        expiryCheckJob = serviceScope.launch {
            while (true) {
                delay(30_000L)
                if (!engine.isRunning()) continue
                if (!hasVerifiedServerTime) {
                    syncVerifiedServerOffset(uid)
                }
                val serverNow = trueServerNowMs()
                val expMs = verifiedExpiresAtMs
                // Guard: NEVER stop if trueServerNowMs == 0L or no verified expiresAt
                if (serverNow <= 0L || expMs <= 0L) continue
                if (serverNow >= expMs) {
                    syncVerifiedServerOffset(uid)
                    val refreshedNow = trueServerNowMs()
                    if (refreshedNow > 0L && refreshedNow >= expMs) {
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
            if (!hasVerifiedServerTime) {
                syncVerifiedServerOffset(uid)
            }
            val serverNow = trueServerNowMs()
            // NEVER stop when trueServerNowMs == 0L
            if (serverNow <= 0L) return

            val freshSnap = docRef.get(Source.SERVER).await()
            if (!freshSnap.exists()) return
            val (status, expMs) = parsePlanFromSnap(freshSnap)
            verifiedStatus = status
            if (expMs > 0L) verifiedExpiresAtMs = expMs

            val stillActive = (status == "active" || status == "trial") && (expMs <= 0L || expMs > serverNow)
            if (!stillActive && engine.isRunning()) {
                serviceScope.launch(Dispatchers.Main) {
                    StatsRepository.getInstance(this@AutomationForegroundService)
                        .appendLog("Subscription expired — automation stopped", isError = true)
                    stopAutomationAndService()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Transient offline/timeout error — NEVER stop the running engine
        }
    }

    private fun parsePlanFromSnap(snap: DocumentSnapshot): Pair<String, Long> {
        val status = (snap.getString("planStatus") ?: snap.getString("planType"))?.lowercase() ?: "free"
        val expMs = parseFlexibleTimeMs(snap.get("planExpiresAt"))
            ?: parseFlexibleTimeMs(snap.get("expiresAt"))
            ?: 0L
        return status to expMs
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
            while (true) {
                try {
                    if (engine.isRunning() || isServiceRunning) {
                        acquireWakeLocks()
                        if ((!isAppInForeground || !isScreenInteractive()) && overlayRoot == null) {
                            attachFullViewport1PxOverlayHost()
                        }
                        webViewManager.keepWebViewsAwake()
                    }
                } catch (_: Exception) {
                }
                delay(2_000L)
            }
        }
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
            webViewManager.ensureSizedIfDetached()
            webViewManager.keepWebViewsAwake()
            return
        }

        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(720)
        val screenH = dm.heightPixels.coerceAtLeast(1280)
        val densityDpi = dm.densityDpi.coerceAtLeast(160)
        overlayScreenW = screenW
        overlayScreenH = screenH

        // Path A: Private STATE_ON VirtualDisplay keeps WebView compositor & rAF ticking even when physical screen is OFF
        if (tryAttachOnVirtualDisplay(screenW, screenH, densityDpi)) {
            return
        }

        // Path B: Fallback to hardware-accelerated 1px overlay window on default display
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val outer = FrameLayout(this).apply {
            alpha = 0.01f
            clipChildren = false
            clipToPadding = false
        }
        val innerViewport = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(screenW, screenH)
        }

        try {
            webViewManager.attachToOverlayViewport(innerViewport, screenW, screenH)
            outer.addView(innerViewport)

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
        } catch (_: Exception) {
            webViewManager.detachFromOverlayViewport()
            overlayWindowManager = null
            overlayRoot = null
            overlayViewport = null
            _overlayActive.value = false
        }
    }

    private fun tryAttachOnVirtualDisplay(screenW: Int, screenH: Int, densityDpi: Int): Boolean {
        var reader: ImageReader? = null
        var vd: VirtualDisplay? = null
        return try {
            val displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            reader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2).apply {
                setOnImageAvailableListener({ r ->
                    try {
                        r.acquireLatestImage()?.close()
                    } catch (_: Exception) {
                    }
                }, mainHandler)
            }
            vd = displayManager.createVirtualDisplay(
                "PRSocialProVirtualHost",
                screenW,
                screenH,
                densityDpi,
                reader.surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
            )
            val display = vd?.display ?: return false
            val baseDisplayCtx = createDisplayContext(display)
            val windowCtx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                baseDisplayCtx.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            } else {
                baseDisplayCtx
            }
            val displayWm = windowCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager

            val hostContainer = FrameLayout(windowCtx).apply {
                layoutParams = ViewGroup.LayoutParams(screenW, screenH)
            }
            val params = WindowManager.LayoutParams(
                screenW,
                screenH,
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

            displayWm.addView(hostContainer, params)
            webViewManager.attachToOverlayViewport(hostContainer, screenW, screenH)

            virtualImageReader = reader
            virtualDisplay = vd
            overlayWindowManager = displayWm
            overlayRoot = hostContainer
            overlayViewport = hostContainer
            _overlayActive.value = true
            true
        } catch (_: Throwable) {
            try {
                webViewManager.detachFromOverlayViewport()
            } catch (_: Exception) {
            }
            try {
                vd?.release()
            } catch (_: Exception) {
            }
            try {
                reader?.close()
            } catch (_: Exception) {
            }
            false
        }
    }

    private fun removeOverlayHost() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { removeOverlayHost() }
            return
        }
        val root = overlayRoot
        val wm = overlayWindowManager ?: (getSystemService(Context.WINDOW_SERVICE) as WindowManager)
        if (root != null) {
            try {
                webViewManager.detachFromOverlayViewport()
                wm.removeViewImmediate(root)
            } catch (_: Exception) {
                try {
                    wm.removeView(root)
                } catch (_: Exception) {
                }
            }
        }
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        try {
            virtualImageReader?.close()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        virtualImageReader = null
        overlayWindowManager = null
        overlayRoot = null
        overlayViewport = null
        _overlayActive.value = false
    }

    private fun startForegroundNotification(content: String) {
        isServiceRunning = true
        try {
            val notification = buildNotification(content)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            isServiceRunning = false
        }
    }

    private fun updateNotification(content: String) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(content))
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
        }
        val stopPi = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("PR Social Pro • Active")
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPi)
            .build()
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(
            CHANNEL_ID,
            "PR Social Pro 24/7 Engine",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps PR Social Instagram automation running 24/7"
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

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Never stop active timer or service on task removal; keep 1px overlay host alive
        if (isServiceRunning || engine.isRunning()) {
            setAppForegroundState(false)
            val status = engine.state.value
            val label = if (status.isNonStop) "Running 24/7 Non-Stop • ${status.stepText}"
            else "${formatDuration(status.remainingTimerMs)} left • ${status.stepText}"
            updateNotification(label)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        try {
            StatsRepository.getInstance(this)
                .appendLog("Android foreground time limit reached — stopping cleanly")
            stopAutomationAndService()
        } catch (_: Exception) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            screenStateReceiver?.let { unregisterReceiver(it) }
        } catch (_: Exception) {
        }
        screenStateReceiver = null
        try { safeFirebaseAuth()?.removeAuthStateListener(authStateListener) } catch (_: Exception) {}
        subscriptionListener?.remove()
        expiryCheckJob?.cancel()
        countdownJob?.cancel()
        timerKeepAliveJob?.cancel()
        removeOverlayHost()
        releaseWakeLocks()
        proxyManager.shutdown()
        webViewManager.destroy()
        serviceScope.cancel()
        isServiceRunning = false
    }
}
