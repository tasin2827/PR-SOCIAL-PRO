package com.example.clone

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
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.alarm.CaptchaAlarmManager
import com.example.automation.AutomationSpeed
import com.example.automation.CloneEngineHooks
import com.example.automation.EngineStatus
import com.example.automation.PrSocialEngine
import com.example.automation.WebViewManager
import com.example.config.FirebaseBootstrap
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

abstract class BaseCloneWorkerService : Service() {

    abstract val slotId: Int

    inner class LocalBinder : Binder() {
        fun getService(): BaseCloneWorkerService = this@BaseCloneWorkerService
    }

    private val binder = LocalBinder()
    private val serviceJob = SupervisorJob()
    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("CloneWorker", "Unhandled coroutine exception shielded (slot=$slotId): ${throwable.message}", throwable)
    }
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.Default + serviceExceptionHandler)
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var lastNotificationUpdateMs = 0L
    @Volatile
    private var lastNotificationText = ""

    lateinit var proxyController: CloneProxyController
        private set
    lateinit var webViewManager: WebViewManager
        private set
    lateinit var alarmManager: CaptchaAlarmManager
        private set
    lateinit var engine: PrSocialEngine
        private set

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _followsDone = MutableStateFlow(0)
    val followsDone: StateFlow<Int> = _followsDone.asStateFlow()

    private val _balanceText = MutableStateFlow("$0.0000")
    val balanceText: StateFlow<String> = _balanceText.asStateFlow()

    private val _overlayActive = MutableStateFlow(false)
    val overlayActive: StateFlow<Boolean> = _overlayActive.asStateFlow()

    private val _cloneName = MutableStateFlow("Clone")
    val cloneName: StateFlow<String> = _cloneName.asStateFlow()

    @Volatile
    private var isAppInForeground = true
    @Volatile
    private var isProxyMonitorPausedEngine = false

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiHighPerfLock: WifiManager.WifiLock? = null
    private var wifiLowLatencyLock: WifiManager.WifiLock? = null
    private var overlayRoot: FrameLayout? = null
    private var overlayViewport: FrameLayout? = null
    private var overlayWindowManager: WindowManager? = null
    private var overlayScreenW = 0
    private var overlayScreenH = 0

    private var mediaSession: MediaSession? = null
    private var mediaSessionStartMs = 0L
    private var silentAudioTrack: AudioTrack? = null
    private var audioKeepAliveJob: Job? = null
    private var screenStateReceiver: BroadcastReceiver? = null
    private var countdownJob: Job? = null
    private var timerKeepAliveJob: Job? = null
    private var statusPublishJob: Job? = null
    private var previewCaptureJob: Job? = null
    private var proxyWatchJob: Job? = null
    private var subscriptionListener: ListenerRegistration? = null
    private var expiryCheckJob: Job? = null
    @Volatile
    private var serverTimeOffsetMs = 0L
    @Volatile
    private var hasVerifiedServerTime = false
    @Volatile
    private var verifiedExpiresAtMs = 0L

    private val runtimeLock = Any()
    private var followTimestamps = mutableListOf<Long>()

    companion object {
        const val ACTION_START = "com.tasin.prsocialpro.CLONE_START"
        const val ACTION_STOP = "com.tasin.prsocialpro.CLONE_STOP"
        const val EXTRA_HOURS = "extra_hours"
        const val EXTRA_STOP_REASON = "extra_stop_reason"
        const val CHANNEL_ID = "pr_social_pro_clones"
        private const val ONE_HOUR_MS = 3_600_000L

        @Volatile
        private var suffixInitialized = false

        @Volatile
        var isCloneServiceRunning = false
            private set

        fun ensureWebViewSuffix(slotId: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !suffixInitialized) {
                runCatching {
                    WebView.setDataDirectorySuffix("pr_clone_$slotId")
                    suffixInitialized = true
                }
            }
        }

        fun previewFile(context: Context, slotId: Int): File =
            File(context.applicationContext.filesDir, "clone_preview_${slotId}.jpg")

        fun renderWebViewPreviewBytes(webView: WebView?, targetWidthPx: Int = 360, quality: Int = 45): ByteArray? {
            if (webView == null) return null
            var bmp: Bitmap? = null
            return try {
                val w = webView.width
                val h = webView.height
                if (!webView.isAttachedToWindow || !webView.isLaidOut || w < 200 || h < 200 || webView.alpha < 0.5f) {
                    return null
                }
                val scale = targetWidthPx.toFloat() / w.toFloat()
                val targetH = (h.toFloat() * scale).toInt().coerceIn(220, 720)
                bmp = Bitmap.createBitmap(targetWidthPx, targetH, Bitmap.Config.RGB_565)
                val canvas = Canvas(bmp)
                canvas.drawColor(Color.WHITE)
                canvas.save()
                canvas.scale(scale, scale)
                webView.draw(canvas)
                canvas.restore()
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                baos.toByteArray()
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { bmp?.recycle() }
            }
        }

        fun writePreviewAtomic(context: Context, slotId: Int, bytes: ByteArray) {
            try {
                val dst = previewFile(context, slotId)
                val tmp = File(dst.parentFile, "${dst.name}.tmp")
                FileOutputStream(tmp).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
                if (dst.exists()) dst.delete()
                tmp.renameTo(dst)
            } catch (_: Throwable) {
            }
        }
    }

    private fun notificationId(): Int = 8100 + slotId

    override fun onCreate() {
        // Process-first init guard BEFORE creating ANY WebView
        ensureWebViewSuffix(slotId)
        super.onCreate()
        createNotificationChannel()
        promoteToForeground("[Clone #$slotId] Ready")

        val profile = CloneProfileRepository.getProfile(this, slotId)
        _cloneName.value = profile?.name ?: "Clone #$slotId"
        val rt = CloneProfileRepository.readRuntime(this, slotId)
        _followsDone.value = rt.followsDone
        _balanceText.value = rt.balanceText
        synchronized(runtimeLock) {
            followTimestamps = rt.followTimestampsMs.toMutableList()
        }

        // Bind ProxyController FIRST so zero direct traffic can leave :cloneN
        proxyController = CloneProxyController(this, slotId)
        alarmManager = CaptchaAlarmManager(this)
        webViewManager = WebViewManager(
            context = this,
            autoLoadInitialUrl = false,
            customUserAgentProvider = {
                val p = CloneProfileRepository.getProfile(this, slotId)
                UserAgentPresets.resolveUserAgent(
                    this,
                    p?.settings?.userAgentPresetId ?: UserAgentPresets.ID_DEVICE_DEFAULT,
                    p?.settings?.customUserAgent.orEmpty()
                )
            },
            keepAwakeProvider = {
                isCloneServiceRunning || CloneProfileRepository.isPersistedRunning(this, slotId)
            },
            onLogCallback = { msg, err -> appendCloneLog(msg, err) }
        )

        engine = PrSocialEngine(
            context = this,
            webViewManager = webViewManager,
            alarmManager = alarmManager,
            scope = serviceScope,
            shouldKeepRunningExternal = { CloneProfileRepository.isPersistedRunning(this, slotId) },
            cloneHooks = buildEngineHooks()
        )

        registerScreenStateReceiver()
        startWebViewTimerKeepAlive()
        startStatusPublisher()
        startPreviewPublisher()
        setupSubscriptionSecurityMonitor()

        serviceScope.launch(Dispatchers.Main) {
            webViewManager.activeLiveWebTab.collectLatest {
                val vp = overlayViewport
                if (overlayRoot != null && vp != null) {
                    webViewManager.syncActiveTabPresentation(vp)
                }
            }
        }
        serviceScope.launch(Dispatchers.Main) {
            webViewManager.viewerVersion.collectLatest {
                val vp = overlayViewport
                if (overlayRoot != null && vp != null) {
                    webViewManager.attachToOverlayViewport(vp, overlayScreenW, overlayScreenH)
                }
            }
        }

        // Apply saved proxy immediately (if configured) before loading pr.social
        serviceScope.launch {
            val ok = proxyController.applySavedProxy(verifyExitIp = true)
            if (ok) {
                webViewManager.loadInitialTargetIfBlank()
            }
            publishLiveStatus()
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promoteToForeground("${_cloneName.value} Active")
        when (intent?.action) {
            ACTION_STOP -> {
                val reason = intent.getStringExtra(EXTRA_STOP_REASON) ?: "Stopped by user"
                stopCloneAndService(reason)
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val hours = intent.getIntExtra(
                    EXTRA_HOURS,
                    CloneProfileRepository.readRuntime(this, slotId).selectedHours
                )
                val isNonStop = hours <= 0
                val endAtMs = if (isNonStop) 0L else System.currentTimeMillis() + hours * 3_600_000L
                val cur = CloneProfileRepository.readRuntime(this, slotId)
                CloneProfileRepository.writeRuntime(
                    this,
                    cur.copy(
                        shouldBeRunning = true,
                        isNonStop = isNonStop,
                        endAtMs = endAtMs,
                        selectedHours = hours
                    )
                )
                launchCloneRunPipeline(isNonStop = isNonStop, endAtMs = endAtMs)
            }
            else -> {
                val rt = CloneProfileRepository.readRuntime(this, slotId)
                val timerOk = rt.isNonStop || rt.endAtMs == 0L || rt.endAtMs > System.currentTimeMillis()
                if (rt.shouldBeRunning && timerOk) {
                    appendCloneLog("Service restarted — resuming ${_cloneName.value}")
                    launchCloneRunPipeline(isNonStop = rt.isNonStop, endAtMs = rt.endAtMs)
                } else if (rt.shouldBeRunning) {
                    stopCloneAndService("Selected run timer completed")
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    private fun launchCloneRunPipeline(isNonStop: Boolean, endAtMs: Long) {
        isCloneServiceRunning = true
        promoteToForeground("Starting ${_cloneName.value}...")
        acquireWakeLocks()
        startSilentMediaKeepAlive()

        proxyWatchJob?.cancel()
        proxyWatchJob = serviceScope.launch {
            // Optional Proxy Gate: Proceed immediately on Direct IP when proxyEnabled is OFF;
            // enforce strict no-leak retry loop when proxyEnabled is ON.
            while (isActive && CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)) {
                val proxyCfg = CloneProxyRepository.loadProxy(this@BaseCloneWorkerService, slotId)
                val ok = proxyController.applySavedProxy(verifyExitIp = proxyCfg.proxyEnabled)
                if (!proxyCfg.proxyEnabled || ok) {
                    isProxyMonitorPausedEngine = false
                    webViewManager.loadInitialTargetIfBlank()
                    break
                }
                val msg = if (!proxyCfg.isConfigured()) {
                    "Proxy Incomplete — finish proxy setup in Settings"
                } else {
                    "Proxy Down — Traffic Blocked (Retrying in 10s...)"
                }
                appendCloneLog(msg, isError = true)
                updateNotification("[Clone #$slotId] $msg")
                publishLiveStatus()
                delay(10_000L)
            }

            if (!CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)) return@launch

            startHourCountdownUntil(isNonStop = isNonStop, endAtMs = endAtMs)
            launch(Dispatchers.Main) {
                if (!CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)) return@launch
                engine.start()
                if (!isAppInForeground || !isScreenInteractive()) {
                    attachFullViewport1PxOverlayHost()
                }
            }

            // Periodic proxy health monitor (only active when Proxy is enabled for this clone)
            while (isActive && CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)) {
                delay(30_000L)
                val proxyCfg = CloneProxyRepository.loadProxy(this@BaseCloneWorkerService, slotId)
                if (!proxyCfg.proxyEnabled) {
                    if (isProxyMonitorPausedEngine) {
                        isProxyMonitorPausedEngine = false
                    }
                    continue
                }
                val healthy = proxyController.healthCheckActiveBridge()
                if (!healthy) {
                    isProxyMonitorPausedEngine = true
                    appendCloneLog("Proxy Down — Traffic Blocked (Retrying every 10s)", isError = true)
                    launch(Dispatchers.Main) {
                        engine.stopEngine("Proxy Down — paused to prevent IP leak")
                    }
                    // Retry every 10s until proxy recovers or user disables proxy
                    while (isActive && CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)) {
                        delay(10_000L)
                        val latestCfg = CloneProxyRepository.loadProxy(this@BaseCloneWorkerService, slotId)
                        if (!latestCfg.proxyEnabled) {
                            proxyController.applySavedProxy(verifyExitIp = false)
                            isProxyMonitorPausedEngine = false
                            appendCloneLog("Proxy disabled — resuming on Direct IP")
                            launch(Dispatchers.Main) {
                                webViewManager.loadInitialTargetIfBlank()
                                engine.start()
                            }
                            break
                        }
                        if (proxyController.applySavedProxy(verifyExitIp = true)) {
                            appendCloneLog("Proxy recovered — resuming automation")
                            isProxyMonitorPausedEngine = false
                            launch(Dispatchers.Main) {
                                webViewManager.loadInitialTargetIfBlank()
                                engine.start()
                            }
                            break
                        }
                    }
                }
            }
        }
    }

    fun refreshProfileAndUserAgent() {
        val profile = CloneProfileRepository.getProfile(this, slotId)
        _cloneName.value = profile?.name ?: "Clone #$slotId"
        val ua = UserAgentPresets.resolveUserAgent(
            this,
            profile?.settings?.userAgentPresetId ?: UserAgentPresets.ID_DEVICE_DEFAULT,
            profile?.settings?.customUserAgent.orEmpty()
        )
        webViewManager.applyUserAgent(ua)
        publishLiveStatus()
    }

    fun reloadProxyNow(onResult: ((Boolean) -> Unit)? = null) {
        serviceScope.launch {
            val ok = proxyController.applySavedProxy(verifyExitIp = true)
            if (ok) {
                webViewManager.loadInitialTargetIfBlank()
            }
            publishLiveStatus()
            mainHandler.post { onResult?.invoke(ok) }
        }
    }

    fun stopCloneAndService(reason: String) {
        CloneProfileRepository.recordStopReason(this, slotId, reason)
        proxyWatchJob?.cancel()
        countdownJob?.cancel()
        stopSilentMediaKeepAlive()
        engine.stopEngine(reason)
        removeOverlayHost()
        releaseWakeLocks()
        isCloneServiceRunning = false
        publishLiveStatus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    fun setAppForegroundState(inForeground: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { setAppForegroundState(inForeground) }
            return
        }
        isAppInForeground = inForeground
        if (inForeground && isScreenInteractive()) {
            removeOverlayHost()
        } else if (engine.isRunning() || isCloneServiceRunning || CloneProfileRepository.isPersistedRunning(this, slotId)) {
            acquireWakeLocks()
            startSilentMediaKeepAlive()
            attachFullViewport1PxOverlayHost()
        }
    }

    private fun buildEngineHooks(): CloneEngineHooks = object : CloneEngineHooks {
        override fun onLog(message: String, isError: Boolean) {
            appendCloneLog(message, isError)
        }

        override fun onBalanceUpdated(balanceText: String) {
            _balanceText.value = balanceText
            val cur = CloneProfileRepository.readRuntime(this@BaseCloneWorkerService, slotId)
            CloneProfileRepository.writeRuntime(this@BaseCloneWorkerService, cur.copy(balanceText = balanceText))
        }

        override fun onTaskCompleted(rewardUsd: Double, latestBalance: String?) {
            val nextCount = _followsDone.value + 1
            _followsDone.value = nextCount
            val bal = latestBalance?.takeIf { it.isNotBlank() } ?: _balanceText.value
            _balanceText.value = bal
            val cur = CloneProfileRepository.readRuntime(this@BaseCloneWorkerService, slotId)
            CloneProfileRepository.writeRuntime(
                this@BaseCloneWorkerService,
                cur.copy(followsDone = nextCount, balanceText = bal)
            )
            publishLiveStatus()
        }

        override fun onSaveStopDiag(reason: String, timeLabel: String) {
            if (!isProxyMonitorPausedEngine) {
                val cur = CloneProfileRepository.readRuntime(this@BaseCloneWorkerService, slotId)
                CloneProfileRepository.writeRuntime(
                    this@BaseCloneWorkerService,
                    cur.copy(lastStopReason = reason, lastStopTimeLabel = timeLabel)
                )
            }
        }

        override fun readLastStopDiag(): Pair<String, String> {
            val cur = CloneProfileRepository.readRuntime(this@BaseCloneWorkerService, slotId)
            return cur.lastStopReason to cur.lastStopTimeLabel
        }

        override fun isHumanTouchEnabled(): Boolean =
            CloneProfileRepository.getProfile(this@BaseCloneWorkerService, slotId)?.settings?.humanTouchEnabled ?: true

        override fun hourlyFollowLimit(): Int =
            CloneProfileRepository.getProfile(this@BaseCloneWorkerService, slotId)?.settings?.hourlyFollowLimit ?: 30

        override fun isSmartIgCooldownEnabled(): Boolean =
            CloneProfileRepository.getProfile(this@BaseCloneWorkerService, slotId)?.settings?.smartIgCooldownEnabled ?: true

        override fun speed(): AutomationSpeed =
            CloneProfileRepository.getProfile(this@BaseCloneWorkerService, slotId)?.settings?.speed() ?: AutomationSpeed.FAST

        override fun hourlyCooldownWaitMs(): Long {
            val limit = hourlyFollowLimit()
            if (limit <= 0) return 0L
            val now = System.currentTimeMillis()
            val cutoff = now - ONE_HOUR_MS
            synchronized(runtimeLock) {
                followTimestamps.removeAll { it <= cutoff }
                if (followTimestamps.size < limit) return 0L
                val oldest = followTimestamps.firstOrNull() ?: return 0L
                return ((oldest + ONE_HOUR_MS) - now).coerceAtLeast(1_000L)
            }
        }

        override fun onRecordFollowCompleted() {
            val now = System.currentTimeMillis()
            val cutoff = now - ONE_HOUR_MS
            val copy = synchronized(runtimeLock) {
                followTimestamps.removeAll { it <= cutoff }
                followTimestamps.add(now)
                followTimestamps.toList()
            }
            val cur = CloneProfileRepository.readRuntime(this@BaseCloneWorkerService, slotId)
            CloneProfileRepository.writeRuntime(this@BaseCloneWorkerService, cur.copy(followTimestampsMs = copy))
        }

        override fun onClearHourlyWindow() {
            synchronized(runtimeLock) { followTimestamps.clear() }
            val cur = CloneProfileRepository.readRuntime(this@BaseCloneWorkerService, slotId)
            CloneProfileRepository.writeRuntime(this@BaseCloneWorkerService, cur.copy(followTimestampsMs = emptyList()))
        }

        override fun onRefreshPrunedCount() {
            val cutoff = System.currentTimeMillis() - ONE_HOUR_MS
            synchronized(runtimeLock) { followTimestamps.removeAll { it <= cutoff } }
        }
    }

    private fun appendCloneLog(msg: String, isError: Boolean = false) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val prefix = if (isError) "[$ts] !" else "[$ts]"
        val next = (listOf("$prefix $msg") + _logs.value).take(40)
        _logs.value = next
    }

    private fun startHourCountdownUntil(isNonStop: Boolean, endAtMs: Long) {
        countdownJob?.cancel()
        if (isNonStop) {
            engine.updateCountdownState(0L, isNonStop = true)
            updateNotification("${_cloneName.value} • 24/7 ∞ • IG: ${_followsDone.value}")
            countdownJob = serviceScope.launch {
                while (isActive && CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)) {
                    delay(5_000L)
                    updateNotification("${_cloneName.value} • 24/7 ∞ • IG: ${_followsDone.value}")
                }
            }
            return
        }
        countdownJob = serviceScope.launch {
            while (isActive && CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)) {
                val now = System.currentTimeMillis()
                val left = (endAtMs - now).coerceAtLeast(0L)
                engine.updateCountdownState(left, isNonStop = false)
                updateNotification("${_cloneName.value} • ${formatDuration(left)} • IG: ${_followsDone.value}")
                if (endAtMs > 0L && now >= endAtMs) {
                    launch(Dispatchers.Main) { stopCloneAndService("Selected run timer completed") }
                    break
                }
                delay(1_000L)
            }
        }
    }

    private fun startStatusPublisher() {
        statusPublishJob?.cancel()
        statusPublishJob = serviceScope.launch {
            while (isActive) {
                publishLiveStatus()
                delay(2_000L)
            }
        }
    }

    private fun startPreviewPublisher() {
        previewCaptureJob?.cancel()
        previewCaptureJob = serviceScope.launch {
            delay(1_200L)
            while (isActive) {
                val shouldCapture = isAppInForeground ||
                    engine.isRunning() ||
                    isCloneServiceRunning ||
                    CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)
                if (shouldCapture) {
                    capturePreviewNow()
                }
                delay(2_000L)
            }
        }
    }

    fun capturePreviewNow() {
        if (!::webViewManager.isInitialized) return
        val captureTask = Runnable {
            val activeTab = webViewManager.activeLiveWebTab.value
            val viewer = webViewManager.viewerWebView
            val viewerUrl = viewer.url.orEmpty()
            val targetView = if (activeTab == 1 && viewerUrl.isNotBlank() && viewerUrl != "about:blank") {
                viewer
            } else {
                webViewManager.mainWebView
            }
            val bytes = renderWebViewPreviewBytes(targetView, targetWidthPx = 360, quality = 45)
                ?: return@Runnable
            serviceScope.launch(Dispatchers.IO) {
                writePreviewAtomic(this@BaseCloneWorkerService, slotId, bytes)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            captureTask.run()
        } else {
            mainHandler.post(captureTask)
        }
    }

    private fun publishLiveStatus() {
        runCatching {
            val ps = proxyController.state.value
            val es = engine.state.value
            val rt = CloneProfileRepository.readRuntime(this, slotId)
            val running = engine.isRunning() || isCloneServiceRunning || rt.shouldBeRunning
            val proxyDown = ps.proxyEnabled && ps.isProxyDown
            val stateLabel = when {
                proxyDown -> "Proxy Down"
                running -> "Running"
                else -> "Stopped"
            }
            CloneProfileRepository.writeStatus(
                this,
                CloneLiveStatus(
                    slotId = slotId,
                    isRunning = running,
                    isProxyRequired = false,
                    isProxyDown = proxyDown,
                    stateLabel = stateLabel,
                    stepText = if (proxyDown) ps.statusText else es.stepText,
                    followsDone = _followsDone.value,
                    balanceText = _balanceText.value,
                    verifiedIp = if (ps.proxyEnabled) ps.verifiedIp else "",
                    countryCode = if (ps.proxyEnabled) ps.countryCode else "",
                    countryFlag = if (ps.proxyEnabled) ps.countryFlag else "",
                    lastStopReason = rt.lastStopReason,
                    lastStopTimeLabel = rt.lastStopTimeLabel,
                    remainingTimerMs = es.remainingTimerMs,
                    isNonStop = es.isNonStop,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun setupSubscriptionSecurityMonitor() {
        FirebaseBootstrap.ensureInitialized(applicationContext)
        val uid = runCatching { FirebaseBootstrap.auth(this)?.currentUser?.uid }.getOrNull() ?: return
        val db = FirebaseBootstrap.firestore(this) ?: return
        val docRef = db.collection("users").document(uid)

        serviceScope.launch { syncVerifiedServerOffset(uid) }

        subscriptionListener = docRef.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
            if (err != null || snap == null || !snap.exists() || snap.metadata.isFromCache) return@addSnapshotListener
            val isBlocked = (snap.getBoolean("isBlocked") == true) || (snap.getBoolean("banned") == true)
            if (isBlocked) {
                mainHandler.post { stopCloneAndService("Account blocked by Admin") }
                return@addSnapshotListener
            }
            val expMs = parseFlexibleTimeMs(snap.get("planExpiresAt"))
                ?: parseFlexibleTimeMs(snap.get("expiresAt")) ?: 0L
            verifiedExpiresAtMs = expMs
            val now = if (hasVerifiedServerTime) System.currentTimeMillis() + serverTimeOffsetMs else 0L
            if (now > 0L && expMs > 0L && now >= expMs && isCloneServiceRunning) {
                serviceScope.launch { verifyWithServerBeforeStopping(uid, docRef) }
            }
        }

        expiryCheckJob = serviceScope.launch {
            while (isActive) {
                delay(45_000L)
                if (!isCloneServiceRunning) continue
                if (!hasVerifiedServerTime) syncVerifiedServerOffset(uid)
                val now = if (hasVerifiedServerTime) System.currentTimeMillis() + serverTimeOffsetMs else 0L
                val exp = verifiedExpiresAtMs
                if (now > 0L && exp > 0L && now >= exp) {
                    verifyWithServerBeforeStopping(uid, docRef)
                }
            }
        }
    }

    private suspend fun syncVerifiedServerOffset(uid: String) {
        val db = FirebaseBootstrap.firestore(this) ?: return
        try {
            val pingRef = db.collection("users").document(uid).collection("meta").document("time")
            val before = System.currentTimeMillis()
            pingRef.set(mapOf("serverPing" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
            val snap = pingRef.get(Source.SERVER).await()
            val after = System.currentTimeMillis()
            val serverMs = snap.getTimestamp("serverPing")?.toDate()?.time ?: return
            serverTimeOffsetMs = serverMs - ((before + after) / 2L)
            hasVerifiedServerTime = true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
        }
    }

    private suspend fun verifyWithServerBeforeStopping(
        uid: String,
        docRef: com.google.firebase.firestore.DocumentReference
    ) {
        try {
            val fresh = docRef.get(Source.SERVER).await()
            if (!fresh.exists()) return
            if (fresh.getBoolean("isBlocked") == true || fresh.getBoolean("banned") == true) {
                mainHandler.post { stopCloneAndService("Account blocked by Admin") }
                return
            }
            if (!hasVerifiedServerTime) syncVerifiedServerOffset(uid)
            val now = if (hasVerifiedServerTime) System.currentTimeMillis() + serverTimeOffsetMs else 0L
            val expMs = parseFlexibleTimeMs(fresh.get("planExpiresAt"))
                ?: parseFlexibleTimeMs(fresh.get("expiresAt")) ?: 0L
            if (now > 0L && expMs > 0L && now >= expMs) {
                mainHandler.post { stopCloneAndService("Subscription expired (server verified)") }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
        }
    }

    private fun parseFlexibleTimeMs(raw: Any?): Long? = when (raw) {
        is Timestamp -> raw.toDate().time
        is Number -> raw.toLong().let { if (it in 1L..9_999_999_999L) it * 1000L else it }
        is String -> raw.trim().toLongOrNull()?.let { if (it in 1L..9_999_999_999L) it * 1000L else it }
        else -> null
    }

    private fun startWebViewTimerKeepAlive() {
        timerKeepAliveJob?.cancel()
        timerKeepAliveJob = serviceScope.launch(Dispatchers.Main) {
            while (isActive) {
                try {
                    if (engine.isRunning() || isCloneServiceRunning || CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)) {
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
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.w("CloneWorker", "Keep-alive tick recovered (slot=$slotId): ${t.message}")
                }
                delay(1_500L)
            }
        }
    }

    private fun isScreenInteractive(): Boolean = try {
        (getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
    } catch (_: Exception) {
        true
    }

    private fun registerScreenStateReceiver() {
        if (screenStateReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val active = engine.isRunning() || isCloneServiceRunning ||
                    CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId)
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> if (active) {
                        acquireWakeLocks()
                        mainHandler.post {
                            attachFullViewport1PxOverlayHost()
                            webViewManager.keepWebViewsAwake()
                        }
                    }
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                        if (isAppInForeground && isScreenInteractive()) {
                            mainHandler.post { removeOverlayHost() }
                        } else if (active) {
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
        runCatching {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenStateReceiver = receiver
        }
    }

    private fun startSilentMediaKeepAlive() {
        if (mediaSessionStartMs <= 0L) mediaSessionStartMs = SystemClock.elapsedRealtime()
        val pos = (SystemClock.elapsedRealtime() - mediaSessionStartMs).coerceAtLeast(0L)
        if (mediaSession == null) {
            runCatching {
                mediaSession = MediaSession(this, "PRSocialClone$slotId").apply {
                    @Suppress("DEPRECATION")
                    setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
                    setPlaybackState(
                        PlaybackState.Builder()
                            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE)
                            .setState(PlaybackState.STATE_PLAYING, pos, 1.0f)
                            .build()
                    )
                    isActive = true
                }
            }
        }
        if (silentAudioTrack == null) {
            silentAudioTrack = createSilentAudioTrack()
        }
        if (audioKeepAliveJob?.isActive != true) {
            audioKeepAliveJob = serviceScope.launch(Dispatchers.IO) {
                val chunk = ByteArray(1600)
                while (isActive && (isCloneServiceRunning || CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId))) {
                    try {
                        var tr = silentAudioTrack ?: createSilentAudioTrack().also { silentAudioTrack = it }
                        if (tr != null) {
                            if (tr.playState != AudioTrack.PLAYSTATE_PLAYING) tr.play()
                            if (tr.write(chunk, 0, chunk.size, AudioTrack.WRITE_BLOCKING) < 0) {
                                releaseAudioTrack(tr)
                                silentAudioTrack = createSilentAudioTrack()
                                delay(250L)
                            }
                        } else {
                            delay(500L)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        releaseAudioTrack(silentAudioTrack)
                        silentAudioTrack = createSilentAudioTrack()
                        delay(500L)
                    }
                }
            }
        }
    }

    private fun createSilentAudioTrack(): AudioTrack? = try {
        val rate = 8000
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(3200)
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(min * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also {
                it.setVolume(0.001f)
                it.play()
            }
    } catch (_: Throwable) {
        null
    }

    private fun releaseAudioTrack(track: AudioTrack?) {
        if (track == null) return
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause()
            track.stop()
            track.release()
        }
    }

    private fun stopSilentMediaKeepAlive() {
        audioKeepAliveJob?.cancel()
        audioKeepAliveJob = null
        releaseAudioTrack(silentAudioTrack)
        silentAudioTrack = null
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PRSocialPro::Clone${slotId}Wake").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) wakeLock?.acquire()
        }
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (wifiHighPerfLock == null) {
                @Suppress("DEPRECATION")
                wifiHighPerfLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "PRSocialPro::Clone${slotId}Wifi").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiHighPerfLock?.isHeld == false) wifiHighPerfLock?.acquire()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (wifiLowLatencyLock == null) {
                    wifiLowLatencyLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "PRSocialPro::Clone${slotId}WifiLL").apply {
                        setReferenceCounted(false)
                    }
                }
                if (wifiLowLatencyLock?.isHeld == false) wifiLowLatencyLock?.acquire()
            }
        }
    }

    private fun releaseWakeLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiHighPerfLock?.isHeld == true) wifiHighPerfLock?.release() }
        runCatching { if (wifiLowLatencyLock?.isHeld == true) wifiLowLatencyLock?.release() }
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
        val m = resources.displayMetrics
        val pw = minOf(m.widthPixels, m.heightPixels).coerceAtLeast(720)
        val ph = maxOf(m.widthPixels, m.heightPixels).coerceAtLeast(1280)
        overlayScreenW = pw
        overlayScreenH = ph

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val outer = object : FrameLayout(this) {
            override fun onConfigurationChanged(newConfig: Configuration?) {}
        }.apply {
            alpha = 0.01f
            clipChildren = false
            clipToPadding = false
        }
        val inner = object : FrameLayout(this) {
            override fun onConfigurationChanged(newConfig: Configuration?) {}
            override fun onMeasure(w: Int, h: Int) {
                super.onMeasure(
                    MeasureSpec.makeMeasureSpec(pw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ph, MeasureSpec.EXACTLY)
                )
            }
        }.apply {
            layoutParams = FrameLayout.LayoutParams(pw, ph)
        }
        try {
            webViewManager.attachToOverlayViewport(inner, pw, ph)
            outer.addView(inner)
            val lp = WindowManager.LayoutParams(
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
            }
            wm.addView(outer, lp)
            overlayWindowManager = wm
            overlayRoot = outer
            overlayViewport = inner
            _overlayActive.value = true

            val reclaimIfNeeded = Runnable {
                val vp = overlayViewport
                if (vp != null && (!isAppInForeground || !isScreenInteractive()) &&
                    (isCloneServiceRunning || CloneProfileRepository.isPersistedRunning(this@BaseCloneWorkerService, slotId))
                ) {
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
            webViewManager.detachFromOverlayViewport(inner)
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
        val vp = overlayViewport
        val wm = overlayWindowManager ?: (getSystemService(Context.WINDOW_SERVICE) as WindowManager)
        if (root != null) {
            runCatching { webViewManager.detachFromOverlayViewport(vp) }
            runCatching { wm.removeViewImmediate(root) }.onFailure { runCatching { wm.removeView(root) } }
        }
        overlayRoot = null
        overlayViewport = null
        _overlayActive.value = false
    }

    private fun promoteToForeground(content: String, mediaPlaybackOnly: Boolean = false) {
        try {
            val n = buildNotification(content)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val type = if (mediaPlaybackOnly) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                }
                try {
                    startForeground(notificationId(), n, type)
                } catch (_: Exception) {
                    startForeground(notificationId(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                }
            } else {
                startForeground(notificationId(), n)
            }
        } catch (_: Exception) {
        }
    }

    private fun updateNotification(content: String, force: Boolean = false) {
        runCatching {
            val now = SystemClock.elapsedRealtime()
            if (!force) {
                if (content == lastNotificationText) return
                if (now - lastNotificationUpdateMs < 3_000L) return
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(notificationId(), buildNotification(content))
            lastNotificationUpdateMs = now
            lastNotificationText = content
        }
    }

    private fun buildNotification(content: String): Notification {
        val openIntent = Intent(this, CloneSlotsRegistry.workspaceClass(slotId)).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            notificationId(),
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = Intent(this, CloneSlotsRegistry.workerClass(slotId)).apply {
            action = ACTION_STOP
            putExtra(EXTRA_STOP_REASON, "Stopped via notification Stop")
        }
        val stopPi = PendingIntent.getService(
            this,
            notificationId() + 1000,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("[Clone #$slotId] ${_cloneName.value}")
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPi)
            .build()
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(
            CHANNEL_ID,
            "PR Social Pro Clones",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps isolated clone automation slots running 24/7"
        }
        nm.createNotificationChannel(ch)
    }

    private fun formatDuration(ms: Long): String {
        val s = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600L, (s % 3600L) / 60L, s % 60L)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (isCloneServiceRunning || CloneProfileRepository.isPersistedRunning(this, slotId)) {
            acquireWakeLocks()
            startSilentMediaKeepAlive()
            setAppForegroundState(false)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        if (isCloneServiceRunning || CloneProfileRepository.isPersistedRunning(this, slotId)) {
            promoteToForeground("${_cloneName.value} Active", mediaPlaybackOnly = true)
            return
        }
        super.onTimeout(startId, fgsType)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        val vp = overlayViewport
        if (vp != null && overlayScreenW > 0 && overlayScreenH > 0) {
            mainHandler.post {
                webViewManager.enforcePortraitSizeOnOverlay(
                    vp,
                    minOf(overlayScreenW, overlayScreenH),
                    maxOf(overlayScreenW, overlayScreenH)
                )
            }
        }
        super.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { screenStateReceiver?.let { unregisterReceiver(it) } }
        screenStateReceiver = null
        subscriptionListener?.remove()
        expiryCheckJob?.cancel()
        proxyWatchJob?.cancel()
        statusPublishJob?.cancel()
        previewCaptureJob?.cancel()
        countdownJob?.cancel()
        timerKeepAliveJob?.cancel()
        stopSilentMediaKeepAlive()
        removeOverlayHost()
        releaseWakeLocks()
        proxyController.shutdown()
        webViewManager.destroy()
        serviceJob.cancel()
        isCloneServiceRunning = false
    }
}
