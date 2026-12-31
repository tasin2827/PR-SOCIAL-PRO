package com.example.automation

import android.content.Context
import android.util.Log
import android.webkit.WebView
import com.example.alarm.CaptchaAlarmManager
import com.example.config.AppConfig
import com.example.stats.StatsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class FamsUpEngine(
    private val context: Context,
    private val webViewManager: WebViewManager,
    private val alarmManager: CaptchaAlarmManager,
    private val scope: CoroutineScope,
    private val shouldKeepRunningExternal: () -> Boolean = { true },
    private val onTaskCompleted: ((String) -> Unit)? = null
) {
    companion object {
        private const val TAG = "FamsUpEngine"
        private const val TASK_TIMEOUT_MS = 75_000L
        private const val MAX_SKIPPED_CARDS = 20
    }

    private val statsRepo by lazy { StatsRepository.getInstance(context) }
    private val prefsRepo by lazy { AutomationPreferences.getInstance(context) }

    private val _state = MutableStateFlow(
        AutomationUiState(stepText = "Ready to start FamsUpTasks automation")
    )
    val state: StateFlow<AutomationUiState> = _state.asStateFlow()

    private var loopJob: Job? = null
    @Volatile
    private var isEngineActiveFlag: Boolean = false
    private val skippedCardKeys = ArrayDeque<String>()
    private var consecutiveJsTimeouts: Int = 0

    private fun logMsg(msg: String, isError: Boolean = false) {
        statsRepo.appendLog("[FamsUp] $msg", isError = isError)
    }

    private fun setStep(text: String, status: EngineStatus = _state.value.status, handle: String = _state.value.currentTargetHandle) {
        _state.value = _state.value.copy(
            status = status,
            stepText = text,
            currentTargetHandle = handle
        )
        statsRepo.updateFamsUpStepText(text)
    }

    private fun shouldKeepRunning(): Boolean = isEngineActiveFlag && shouldKeepRunningExternal()

    fun isRunning(): Boolean = isEngineActiveFlag && loopJob?.isActive == true

    fun start() {
        start(webViewManager.famsupMainWebView)
    }

    fun start(@Suppress("UNUSED_PARAMETER") webView: WebView) {
        if (loopJob?.isActive == true && isEngineActiveFlag) return
        FamsUpMediaHelper.pendingProofUploadUri.set(null)
        FamsUpMediaHelper.cleanupStaleProofs(context)
        skippedCardKeys.clear()
        consecutiveJsTimeouts = 0
        isEngineActiveFlag = true
        setStep("Loading FamsUpTasks...", EngineStatus.RUNNING, "")
        logMsg("Automation started -> ${AppConfig.FAMSUP_URL}")
        launchLoopJob()
    }

    fun stop() {
        stopEngine("FamsUp automation stopped")
    }

    fun stopEngine(reason: String) {
        val cleanReason = reason.trim().ifBlank { "FamsUp automation stopped" }
        isEngineActiveFlag = false
        loopJob?.cancel()
        loopJob = null
        FamsUpMediaHelper.pendingProofUploadUri.set(null)
        skippedCardKeys.clear()
        val timeLabel = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val displayMsg = "Stopped ($timeLabel): $cleanReason"
        _state.value = _state.value.copy(
            status = EngineStatus.IDLE,
            stepText = displayMsg,
            currentTargetHandle = ""
        )
        statsRepo.updateFamsUpStepText(displayMsg)
        logMsg(displayMsg, isError = !cleanReason.contains("user", ignoreCase = true) && !cleanReason.contains("completed", ignoreCase = true))
    }

    fun updateCountdownState(remainingMs: Long, isNonStop: Boolean) {
        _state.value = _state.value.copy(
            remainingTimerMs = remainingMs,
            isNonStop = isNonStop
        )
    }

    fun resumeAfterUserAction() {
        alarmManager.stopAlarm()
        if (loopJob?.isActive == true && isEngineActiveFlag) {
            setStep("Resuming FamsUpTasks automation...", EngineStatus.RUNNING)
            logMsg("User resumed FamsUp automation")
        } else {
            start()
        }
    }

    private fun launchLoopJob() {
        val job = scope.launch {
            withContext(Dispatchers.Main) {
                webViewManager.loadFamsUpMainIfBlank()
                if (prefsRepo.famsUpSettings.value.siteMode == SiteExecutionMode.FAMSUP_ONLY) {
                    webViewManager.openFamsUpMainTab()
                }
            }
            delay(2_200L)

            while (shouldKeepRunning()) {
                try {
                    runOneIteration()
                } catch (e: CancellationException) {
                    if (!shouldKeepRunning()) break
                    delay(1_000L)
                } catch (t: Throwable) {
                    Log.e(TAG, "Recovered from FamsUp loop error: ${t.message}", t)
                    logMsg("Recovered from error: ${t.localizedMessage ?: t::class.java.simpleName}", isError = true)
                    safeRecoverFamsUpMain()
                    delay(3_500L)
                }
            }
        }
        loopJob = job
        job.invokeOnCompletion { cause ->
            if (cause is CancellationException && shouldKeepRunning() && scope.isActive) {
                scope.launch {
                    delay(1_000L)
                    if (shouldKeepRunning() && loopJob?.isActive != true) {
                        launchLoopJob()
                    }
                }
            }
        }
    }

    private suspend fun runOneIteration() {
        if (!shouldKeepRunning()) return

        if (_state.value.status == EngineStatus.PAUSED_LOGIN ||
            _state.value.status == EngineStatus.PAUSED_CAPTCHA
        ) {
            delay(1_200L)
            return
        }

        val taskSettings = prefsRepo.famsUpSettings.value
        if (!taskSettings.hasAnyFamsUpTaskEnabled()) {
            setStep("Paused — Enable at least 1 FamsUp task type on Dashboard", EngineStatus.RUNNING)
            delay(4_000L)
            return
        }

        val mainWv = withContext(Dispatchers.Main) { webViewManager.famsupMainWebView }
        val currentUrl = withContext(Dispatchers.Main) { mainWv.url.orEmpty() }
        if (currentUrl.isBlank() || currentUrl == "about:blank" || !currentUrl.contains("famsuptasks.com", ignoreCase = true)) {
            setStep("Navigating to FamsUpTasks...", EngineStatus.RUNNING)
            withContext(Dispatchers.Main) {
                webViewManager.loadInFamsUpMainTab(AppConfig.FAMSUP_URL)
            }
            delay(3_200L)
            return
        }

        val inspectRaw = safeEvalJs(mainWv, FamsUpJsScripts.inspectFamsUpPageJs()) ?: run {
            delay(2_000L)
            return
        }
        val page = JSONObject(inspectRaw)
        val isLogin = page.optBoolean("isLogin", false)
        if (isLogin) {
            setStep("Paused — Log into FamsUpTasks tab & tap Resume", EngineStatus.PAUSED_LOGIN)
            withContext(Dispatchers.Main) {
                webViewManager.selectTab(WebViewManager.TAB_FAMSUP_MAIN)
            }
            logMsg("FamsUpTasks login required — paused automation", isError = true)
            alarmManager.startAlarm()
            delay(2_500L)
            return
        }

        if (page.optBoolean("hasWarningModal", false)) {
            val warnRaw = safeEvalJs(mainWv, FamsUpJsScripts.findWarningContinueBtnJs())
            val warnObj = warnRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (warnObj?.optBoolean("found") == true) {
                setStep("Dismissing task notice...", EngineStatus.RUNNING)
                tapElement(mainWv, warnObj)
                delay(currentClickDelayMs() + 900L)
                return
            }
        }

        if (page.optBoolean("hasPerformModal", false)) {
            executeActivePerformModal(mainWv)
            return
        }

        if (page.optBoolean("isHome", false) && !page.optBoolean("isOnTasks", false)) {
            val viewMoreRaw = safeEvalJs(mainWv, FamsUpJsScripts.clickViewMoreOnHomeJs())
            val vmObj = viewMoreRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (vmObj?.optBoolean("found") == true) {
                setStep("Opening Available Tasks...", EngineStatus.RUNNING)
                tapElement(mainWv, vmObj)
                delay(2_500L)
                return
            }
        }

        // Find matching task card (Instagram Follow, YouTube Subscribe/Like, or X Follow)
        setStep("Scanning Available Tasks...", EngineStatus.RUNNING, "")
        val findRaw = safeEvalJs(
            mainWv,
            FamsUpJsScripts.findAvailableFamsUpTaskJs(
                igEnabled = taskSettings.igFollowEnabled,
                ytEnabled = taskSettings.ytSubLikeEnabled,
                xEnabled = taskSettings.xFollowEnabled,
                skippedCardKeys = skippedCardKeys.toList()
            )
        )
        val taskCard = findRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (taskCard == null || !taskCard.optBoolean("found", false)) {
            // Scroll gently once to check lower cards before refreshing
            webViewManager.performHumanSwipe(mainWv, 420f)
            delay(1_200L)
            val findRetryRaw = safeEvalJs(
                mainWv,
                FamsUpJsScripts.findAvailableFamsUpTaskJs(
                    igEnabled = taskSettings.igFollowEnabled,
                    ytEnabled = taskSettings.ytSubLikeEnabled,
                    xEnabled = taskSettings.xFollowEnabled,
                    skippedCardKeys = skippedCardKeys.toList()
                )
            )
            val retryCard = findRetryRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (retryCard == null || !retryCard.optBoolean("found", false)) {
                setStep("No matching IG/YT/X tasks — refreshing in 6s...", EngineStatus.RUNNING)
                delay(6_000L)
                withContext(Dispatchers.Main) { mainWv.reload() }
                delay(2_800L)
                return
            }
            startMatchedTaskCard(mainWv, retryCard)
            return
        }

        startMatchedTaskCard(mainWv, taskCard)
    }

    private suspend fun startMatchedTaskCard(mainWv: WebView, cardObj: JSONObject) {
        val platform = cardObj.optString("platform", "X")
        val cardKey = cardObj.optString("cardKey", "")
        setStep("Starting $platform task...", EngineStatus.RUNNING)
        tapElement(mainWv, cardObj)
        delay(1_600L)

        // Check if "Before you start this task" warning modal appeared
        for (attempt in 0 until 4) {
            if (!shouldKeepRunning()) return
            val inspectRaw = safeEvalJs(mainWv, FamsUpJsScripts.inspectFamsUpPageJs())
            val page = inspectRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (page?.optBoolean("hasPerformModal", false) == true) {
                break
            }
            if (page?.optBoolean("hasWarningModal", false) == true) {
                val warnRaw = safeEvalJs(mainWv, FamsUpJsScripts.findWarningContinueBtnJs())
                val warnObj = warnRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (warnObj?.optBoolean("found") == true) {
                    tapElement(mainWv, warnObj)
                    delay(1_500L)
                    break
                }
            }
            delay(800L)
        }

        executeActivePerformModal(mainWv, hintPlatform = platform, cardKey = cardKey)
    }

    private suspend fun executeActivePerformModal(
        mainWv: WebView,
        hintPlatform: String = "",
        cardKey: String = ""
    ) {
        val taskId = UUID.randomUUID().toString().replace("-", "").take(12)
        try {
            val modalRaw = safeEvalJs(mainWv, FamsUpJsScripts.extractModalInfoAndOpenJs())
            val modal = modalRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (modal == null || !modal.optBoolean("modalOpen", false)) {
                return
            }

            val taskLink = modal.optString("taskLink", "").trim()
            val channelHandle = modal.optString("channelHandle", "").trim()
            val slotsExpected = modal.optInt("slotsExpected", 1).coerceIn(1, 2)
            val platform = detectPlatformFromLinkOrHint(taskLink, hintPlatform, slotsExpected)

            if (taskLink.isBlank() && channelHandle.isBlank()) {
                logMsg("Perform modal missing Task Link — cancelling task", isError = true)
                cancelCurrentModalAndSkip(mainWv, cardKey)
                return
            }

            val handleLabel = channelHandle.ifBlank { taskLink.substringAfter("://").take(24) }
            setStep("Opening $platform target ($handleLabel)...", EngineStatus.RUNNING, handleLabel)

            // Switch viewer tab cleanly only when PR Social IG Viewer isn't currently active
            val shouldFocusViewer = canSwitchToFamsUpViewerTab()
            val targetUrl = if (taskLink.isNotBlank()) {
                webViewManager.convertDeepLinkToGeneralHttps(taskLink) ?: taskLink
            } else {
                "https://m.youtube.com/results?search_query=${android.net.Uri.encode(channelHandle)}"
            }

            val openedViaButton = if (modal.optBoolean("hasOpenBtn", false) && modal.optBoolean("found", false)) {
                tapElement(mainWv, modal)
                delay(1_800L)
                val viewerUrl = withContext(Dispatchers.Main) { webViewManager.famsupViewerPageUrl.value }
                viewerUrl.isNotBlank() && viewerUrl != "about:blank"
            } else {
                false
            }

            if (!openedViaButton) {
                withContext(Dispatchers.Main) {
                    webViewManager.loadInFamsUpViewerTab(targetUrl, switchToViewer = shouldFocusViewer)
                }
            } else if (!shouldFocusViewer) {
                withContext(Dispatchers.Main) {
                    // Keep active live tab undisturbed if PR Social IG viewer was mid-task
                    if (webViewManager.activeLiveWebTab.value == WebViewManager.TAB_FAMSUP_VIEWER &&
                        prefsRepo.famsUpSettings.value.siteMode == SiteExecutionMode.BOTH_PARALLEL
                    ) {
                        // Leave viewer active only if PR Social isn't inside TAB_IG_VIEWER
                    }
                }
            }

            val taskSucceeded = withTimeoutOrNull(TASK_TIMEOUT_MS) {
                val viewerWv = withContext(Dispatchers.Main) { webViewManager.famsupViewerWebView }
                delay(3_200L)

                val capturedFiles: List<File> = when (platform) {
                    "X" -> executeXFollowAndCapture(viewerWv, taskId)
                    "IG" -> executeIgFollowAndCapture(viewerWv, taskId)
                    "YT" -> executeYtSubLikeAndCapture(viewerWv, taskId, channelHandle, slotsExpected)
                    else -> emptyList()
                }

                if (capturedFiles.isEmpty()) {
                    return@withTimeoutOrNull false
                }

                // Switch back to FamsUpTasks tab cleanly before file upload
                val switchBackToFamsMain = prefsRepo.famsUpSettings.value.siteMode == SiteExecutionMode.FAMSUP_ONLY ||
                    withContext(Dispatchers.Main) { webViewManager.activeLiveWebTab.value == WebViewManager.TAB_FAMSUP_VIEWER }
                if (switchBackToFamsMain) {
                    withContext(Dispatchers.Main) {
                        webViewManager.selectTab(WebViewManager.TAB_FAMSUP_MAIN)
                    }
                    delay(800L)
                }

                uploadAndSubmitProofs(mainWv, platform, capturedFiles)
            } ?: run {
                logMsg("$platform task timed out (75s) — cancelling safely", isError = true)
                false
            }

            if (taskSucceeded) {
                statsRepo.recordFamsUpTaskCompleted(platform)
                onTaskCompleted?.invoke(platform)
                setStep("Completed $platform proof!", EngineStatus.RUNNING, "")
                logMsg("Completed $platform task & submitted proof ($handleLabel)")
                delay(currentFollowDelayMs())
            } else {
                cancelCurrentModalAndSkip(mainWv, cardKey)
                delay(2_000L)
            }
        } finally {
            FamsUpMediaHelper.pendingProofUploadUri.set(null)
            FamsUpMediaHelper.cleanupTaskProofs(context, taskId)
            val switchToMainAfter = prefsRepo.famsUpSettings.value.siteMode == SiteExecutionMode.FAMSUP_ONLY ||
                withContext(Dispatchers.Main) { webViewManager.activeLiveWebTab.value == WebViewManager.TAB_FAMSUP_VIEWER }
            withContext(Dispatchers.Main) {
                webViewManager.destroyFamsUpViewerWebView(
                    switchToFamsMain = switchToMainAfter,
                    force = true
                )
            }
        }
    }

    private suspend fun executeXFollowAndCapture(viewerWv: WebView, taskId: String): List<File> {
        setStep("Inspecting X (Twitter) profile...", EngineStatus.RUNNING)
        for (wait in 0 until 8) {
            if (!shouldKeepRunning()) return emptyList()
            val inspectRaw = safeEvalJs(viewerWv, FamsUpJsScripts.xInspectPageJs())
            val obj = inspectRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (obj != null) {
                if (obj.optBoolean("needsLogin", false)) {
                    setStep("Paused — Log into X (Twitter) in FamsUp Web & Resume", EngineStatus.PAUSED_LOGIN)
                    withContext(Dispatchers.Main) { webViewManager.selectTab(WebViewManager.TAB_FAMSUP_VIEWER) }
                    logMsg("X (Twitter) login required in FamsUp Web — paused automation", isError = true)
                    alarmManager.startAlarm()
                    return emptyList()
                }
                if (obj.optBoolean("unavailable", false)) {
                    logMsg("X profile unavailable — skipping", isError = true)
                    return emptyList()
                }
                val btnRaw = safeEvalJs(viewerWv, FamsUpJsScripts.xFindFollowBtnJs())
                val btnObj = btnRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (btnObj?.optBoolean("found") == true) {
                    setStep("Tapping Follow on X...", EngineStatus.RUNNING)
                    tapElement(viewerWv, btnObj)
                    delay(currentFollowDelayMs())
                    val verified = safeEvalJs(viewerWv, FamsUpJsScripts.xIsFollowingJs()) == "true"
                    if (!verified) {
                        // Retry click once if DOM didn't flip yet
                        tapElement(viewerWv, btnObj)
                        delay(2_200L)
                    }
                    val stillVerified = safeEvalJs(viewerWv, FamsUpJsScripts.xIsFollowingJs()) == "true"
                    if (!stillVerified) {
                        logMsg("X Follow verification did not flip to Following", isError = true)
                        return emptyList()
                    }
                    setStep("Capturing X proof screenshot...", EngineStatus.RUNNING)
                    val outFile = FamsUpMediaHelper.proofFileForX(context, taskId)
                    val captured = FamsUpMediaHelper.captureProofScreenshot(
                        context = context,
                        activity = FamsUpMediaHelper.getHostActivity(),
                        webView = viewerWv,
                        outputFile = outFile
                    )
                    return if (captured != null) listOf(captured) else emptyList()
                }
                // If already Following, capture proof directly
                if (safeEvalJs(viewerWv, FamsUpJsScripts.xIsFollowingJs()) == "true") {
                    val outFile = FamsUpMediaHelper.proofFileForX(context, taskId)
                    val captured = FamsUpMediaHelper.captureProofScreenshot(
                        context = context,
                        activity = FamsUpMediaHelper.getHostActivity(),
                        webView = viewerWv,
                        outputFile = outFile
                    )
                    return if (captured != null) listOf(captured) else emptyList()
                }
            }
            delay(1_200L)
        }
        logMsg("X Follow button not found", isError = true)
        return emptyList()
    }

    private suspend fun executeIgFollowAndCapture(viewerWv: WebView, taskId: String): List<File> {
        setStep("Inspecting Instagram profile...", EngineStatus.RUNNING)
        for (wait in 0 until 8) {
            if (!shouldKeepRunning()) return emptyList()
            val inspectRaw = safeEvalJs(viewerWv, FamsUpJsScripts.igInspectPageJs())
            val obj = inspectRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (obj != null) {
                if (obj.optBoolean("needsLogin", false)) {
                    setStep("Paused — Log into Instagram in FamsUp Web & Resume", EngineStatus.PAUSED_LOGIN)
                    withContext(Dispatchers.Main) { webViewManager.selectTab(WebViewManager.TAB_FAMSUP_VIEWER) }
                    logMsg("Instagram login required in FamsUp Web — paused automation", isError = true)
                    alarmManager.startAlarm()
                    return emptyList()
                }
                if (obj.optBoolean("unavailable", false)) {
                    logMsg("Instagram profile unavailable — skipping", isError = true)
                    return emptyList()
                }
                val btnRaw = safeEvalJs(viewerWv, FamsUpJsScripts.igFindPrimaryFollowBtnJs())
                val btnObj = btnRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (btnObj?.optBoolean("found") == true) {
                    setStep("Tapping primary IG Follow...", EngineStatus.RUNNING)
                    tapElement(viewerWv, btnObj)
                    delay(currentFollowDelayMs())
                    val verified = safeEvalJs(viewerWv, FamsUpJsScripts.igIsFollowingJs()) == "true"
                    if (!verified) {
                        tapElement(viewerWv, btnObj)
                        delay(2_200L)
                    }
                    if (safeEvalJs(viewerWv, FamsUpJsScripts.igIsFollowingJs()) != "true") {
                        logMsg("IG primary Follow verification failed", isError = true)
                        return emptyList()
                    }
                    setStep("Capturing IG proof screenshot...", EngineStatus.RUNNING)
                    val outFile = FamsUpMediaHelper.proofFileForIg(context, taskId)
                    val captured = FamsUpMediaHelper.captureProofScreenshot(
                        context = context,
                        activity = FamsUpMediaHelper.getHostActivity(),
                        webView = viewerWv,
                        outputFile = outFile
                    )
                    return if (captured != null) listOf(captured) else emptyList()
                }
                if (safeEvalJs(viewerWv, FamsUpJsScripts.igIsFollowingJs()) == "true") {
                    val outFile = FamsUpMediaHelper.proofFileForIg(context, taskId)
                    val captured = FamsUpMediaHelper.captureProofScreenshot(
                        context = context,
                        activity = FamsUpMediaHelper.getHostActivity(),
                        webView = viewerWv,
                        outputFile = outFile
                    )
                    return if (captured != null) listOf(captured) else emptyList()
                }
            }
            delay(1_200L)
        }
        logMsg("Instagram primary Follow button not found", isError = true)
        return emptyList()
    }

    private suspend fun executeYtSubLikeAndCapture(
        viewerWv: WebView,
        taskId: String,
        channelHandle: String,
        slotsExpected: Int
    ): List<File> {
        setStep("Inspecting YouTube page...", EngineStatus.RUNNING)

        // Step A: If on Search results, click matching Channel card first
        for (searchTry in 0 until 5) {
            if (!shouldKeepRunning()) return emptyList()
            val inspectRaw = safeEvalJs(viewerWv, FamsUpJsScripts.ytInspectPageJs())
            val page = inspectRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (page != null) {
                if (page.optBoolean("needsLogin", false)) {
                    setStep("Paused — Sign into YouTube/Google in FamsUp Web & Resume", EngineStatus.PAUSED_LOGIN)
                    withContext(Dispatchers.Main) { webViewManager.selectTab(WebViewManager.TAB_FAMSUP_VIEWER) }
                    logMsg("YouTube sign-in required in FamsUp Web — paused automation", isError = true)
                    alarmManager.startAlarm()
                    return emptyList()
                }
                if (page.optBoolean("unavailable", false)) {
                    logMsg("YouTube target unavailable — skipping", isError = true)
                    return emptyList()
                }
                if (!page.optBoolean("isSearch", false)) {
                    break
                }
                val cardRaw = safeEvalJs(viewerWv, FamsUpJsScripts.ytFindChannelCardJs(channelHandle))
                val cardObj = cardRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (cardObj?.optBoolean("found") == true) {
                    setStep("Opening YouTube channel...", EngineStatus.RUNNING)
                    tapElement(viewerWv, cardObj)
                    delay(2_800L)
                } else {
                    delay(1_200L)
                }
            } else {
                delay(1_000L)
            }
        }

        // Step B: Subscribe & verify "Subscribed" -> Screenshot 1
        var subFile: File? = null
        for (subTry in 0 until 6) {
            if (!shouldKeepRunning()) return emptyList()
            val alreadySub = safeEvalJs(viewerWv, FamsUpJsScripts.ytIsSubscribedJs()) == "true"
            if (alreadySub) {
                setStep("Capturing YouTube Subscribe proof...", EngineStatus.RUNNING)
                subFile = FamsUpMediaHelper.captureProofScreenshot(
                    context = context,
                    activity = FamsUpMediaHelper.getHostActivity(),
                    webView = viewerWv,
                    outputFile = FamsUpMediaHelper.proofFileForYtSub(context, taskId)
                )
                break
            }
            val subBtnRaw = safeEvalJs(viewerWv, FamsUpJsScripts.ytFindSubscribeBtnJs())
            val subBtn = subBtnRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (subBtn?.optBoolean("found") == true) {
                setStep("Subscribing to YouTube channel...", EngineStatus.RUNNING)
                tapElement(viewerWv, subBtn)
                delay(2_500L)
                val nowSub = safeEvalJs(viewerWv, FamsUpJsScripts.ytIsSubscribedJs()) == "true"
                if (nowSub) {
                    setStep("Capturing YouTube Subscribe proof...", EngineStatus.RUNNING)
                    subFile = FamsUpMediaHelper.captureProofScreenshot(
                        context = context,
                        activity = FamsUpMediaHelper.getHostActivity(),
                        webView = viewerWv,
                        outputFile = FamsUpMediaHelper.proofFileForYtSub(context, taskId)
                    )
                    break
                }
            }
            delay(1_200L)
        }

        if (subFile == null) {
            logMsg("YouTube Subscribe button not verified", isError = true)
            return emptyList()
        }
        if (slotsExpected == 1) {
            return listOf(subFile)
        }

        // Step C: Open Videos tab / First video if not already on a /watch page
        for (vidNav in 0 until 5) {
            if (!shouldKeepRunning()) return emptyList()
            val inspectRaw = safeEvalJs(viewerWv, FamsUpJsScripts.ytInspectPageJs())
            val page = inspectRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (page?.optBoolean("isWatch", false) == true) break
            val nextRaw = safeEvalJs(viewerWv, FamsUpJsScripts.ytClickVideosTabOrFirstVideoJs())
            val nextObj = nextRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (nextObj?.optBoolean("found") == true) {
                setStep("Opening channel video...", EngineStatus.RUNNING)
                tapElement(viewerWv, nextObj)
                delay(2_600L)
            } else {
                webViewManager.performHumanSwipe(viewerWv, 350f)
                delay(1_200L)
            }
        }

        // Step D: Watch >= 10 seconds, auto-skip ads, tap Like & verify -> Screenshot 2
        var likeFile: File? = null
        var likedTapDone = false
        for (watchTick in 0 until 18) {
            if (!shouldKeepRunning()) return emptyList()
            val progRaw = safeEvalJs(viewerWv, FamsUpJsScripts.ytEnsurePlayLikeAndGetProgressJs())
            val prog = progRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (prog != null) {
                val curSec = prog.optDouble("currentTime", 0.0)
                val isLiked = prog.optBoolean("isLiked", false)
                val needLikeTap = prog.optBoolean("needLikeTap", false)

                if (needLikeTap && !likedTapDone) {
                    setStep("Liking video & watching (10s)...", EngineStatus.RUNNING)
                    tapElement(viewerWv, prog)
                    likedTapDone = true
                    delay(1_200L)
                    continue
                }
                setStep("Watching video (${curSec.toInt()}s / 10s)...", EngineStatus.RUNNING)
                if (isLiked && curSec >= 10.0) {
                    setStep("Capturing YouTube Like proof...", EngineStatus.RUNNING)
                    likeFile = FamsUpMediaHelper.captureProofScreenshot(
                        context = context,
                        activity = FamsUpMediaHelper.getHostActivity(),
                        webView = viewerWv,
                        outputFile = FamsUpMediaHelper.proofFileForYtLike(context, taskId)
                    )
                    break
                }
            }
            delay(1_500L)
        }

        if (likeFile == null) {
            // Final verification check before failing
            val finalProg = safeEvalJs(viewerWv, FamsUpJsScripts.ytEnsurePlayLikeAndGetProgressJs())
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (finalProg?.optBoolean("isLiked", false) == true &&
                finalProg.optDouble("currentTime", 0.0) >= 9.0
            ) {
                likeFile = FamsUpMediaHelper.captureProofScreenshot(
                    context = context,
                    activity = FamsUpMediaHelper.getHostActivity(),
                    webView = viewerWv,
                    outputFile = FamsUpMediaHelper.proofFileForYtLike(context, taskId)
                )
            }
        }

        return if (likeFile != null) listOf(subFile, likeFile) else emptyList()
    }

    private suspend fun uploadAndSubmitProofs(
        mainWv: WebView,
        platform: String,
        files: List<File>
    ): Boolean {
        setStep("Uploading ${files.size} proof screenshot(s)...", EngineStatus.RUNNING)

        for ((idx, file) in files.withIndex()) {
            if (!shouldKeepRunning()) return false
            val uri = FamsUpMediaHelper.toFileProviderUri(context, file) ?: run {
                logMsg("Proof URI missing for slot $idx", isError = true)
                return false
            }

            val slotRaw = safeEvalJs(mainWv, FamsUpJsScripts.findUploadSlotJs(idx))
            val slotObj = slotRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (slotObj == null || !slotObj.optBoolean("found", false)) {
                logMsg("Upload slot $idx not found in modal", isError = true)
                return false
            }

            FamsUpMediaHelper.pendingProofUploadUri.set(uri)
            tapElement(mainWv, slotObj)

            // Wait for file chooser + preview confirmation in DOM
            var uploaded = false
            for (poll in 0 until 8) {
                delay(900L)
                val checkRaw = safeEvalJs(mainWv, FamsUpJsScripts.checkUploadPreviewCountJs())
                val check = checkRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (check != null && check.optInt("previewCount", 0) >= idx + 1) {
                    uploaded = true
                    break
                }
            }
            if (!uploaded) {
                FamsUpMediaHelper.pendingProofUploadUri.set(null)
                logMsg("Screenshot upload preview missing for slot $idx", isError = true)
                return false
            }
        }

        // Verify Submit Proof button is enabled
        var submitBtn: JSONObject? = null
        for (waitBtn in 0 until 6) {
            val checkRaw = safeEvalJs(mainWv, FamsUpJsScripts.checkUploadPreviewCountJs())
            val check = checkRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            val btnRaw = safeEvalJs(mainWv, FamsUpJsScripts.findSubmitProofBtnJs())
            val btn = btnRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (btn?.optBoolean("found") == true &&
                (btn.optBoolean("enabled", false) || check?.optBoolean("submitReady", false) == true)
            ) {
                submitBtn = btn
                break
            }
            delay(800L)
        }

        if (submitBtn == null) {
            logMsg("Submit Proof button stayed disabled for $platform", isError = true)
            return false
        }

        setStep("Submitting $platform proof...", EngineStatus.RUNNING)
        tapElement(mainWv, submitBtn)

        for (confirmPoll in 0 until 8) {
            delay(1_100L)
            val pageRaw = safeEvalJs(mainWv, FamsUpJsScripts.inspectFamsUpPageJs())
            val page = pageRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (page != null && (!page.optBoolean("hasPerformModal", false) || page.optBoolean("submitSuccess", false))) {
                return true
            }
        }
        return true
    }

    private suspend fun cancelCurrentModalAndSkip(mainWv: WebView, cardKey: String) {
        if (cardKey.isNotBlank()) {
            if (skippedCardKeys.size >= MAX_SKIPPED_CARDS) {
                skippedCardKeys.removeFirstOrNull()
            }
            if (!skippedCardKeys.contains(cardKey)) {
                skippedCardKeys.addLast(cardKey)
            }
        }
        val cancelRaw = safeEvalJs(mainWv, FamsUpJsScripts.findCancelTaskBtnJs())
        val cancelObj = cancelRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (cancelObj?.optBoolean("found") == true) {
            tapElement(mainWv, cancelObj)
            delay(1_500L)
        }
    }

    private fun detectPlatformFromLinkOrHint(
        link: String,
        hint: String,
        slotsExpected: Int
    ): String {
        val lower = link.lowercase(Locale.US)
        return when {
            lower.contains("x.com") || lower.contains("twitter.com") -> "X"
            lower.contains("instagram.com") || lower.contains("instagr.am") -> "IG"
            lower.contains("youtube.com") || lower.contains("youtu.be") -> "YT"
            hint.equals("X", ignoreCase = true) ||
                hint.equals("IG", ignoreCase = true) ||
                hint.equals("YT", ignoreCase = true) -> hint.uppercase(Locale.US)
            slotsExpected >= 2 -> "YT"
            else -> "X"
        }
    }

    private suspend fun canSwitchToFamsUpViewerTab(): Boolean {
        val mode = prefsRepo.famsUpSettings.value.siteMode
        if (mode == SiteExecutionMode.FAMSUP_ONLY) return true
        return withContext(Dispatchers.Main) {
            webViewManager.activeLiveWebTab.value != WebViewManager.TAB_IG_VIEWER
        }
    }

    private suspend fun tapElement(webView: WebView, rectObj: JSONObject) {
        val x = rectObj.optDouble("x", 0.0).toFloat()
        val y = rectObj.optDouble("y", 0.0).toFloat()
        val iw = rectObj.optDouble("innerWidth", 360.0).toFloat()
        val ih = rectObj.optDouble("innerHeight", 800.0).toFloat()
        val ew = rectObj.optDouble("width", 48.0).toFloat()
        val eh = rectObj.optDouble("height", 40.0).toFloat()
        if (x > 0f && y > 0f) {
            webViewManager.dispatchNativeTap(webView, x, y, iw, ih, ew, eh)
        }
    }

    private suspend fun safeEvalJs(webView: WebView, script: String): String? {
        val startedAt = System.currentTimeMillis()
        val res = withTimeoutOrNull(7_000L) {
            webViewManager.evaluateJs(webView, script)
        }
        val elapsed = System.currentTimeMillis() - startedAt
        if (res == null && elapsed >= 6_800L) {
            consecutiveJsTimeouts++
            withContext(Dispatchers.Main) {
                runCatching { webView.resumeTimers() }
                runCatching { webView.onResume() }
            }
            if (consecutiveJsTimeouts >= 2 && shouldKeepRunning()) {
                consecutiveJsTimeouts = 0
                safeRecoverFamsUpMain()
            }
            return null
        }
        if (res != null) consecutiveJsTimeouts = 0
        return res
    }

    private suspend fun safeRecoverFamsUpMain() {
        withContext(Dispatchers.Main) {
            webViewManager.destroyFamsUpViewerWebView(switchToFamsMain = false, force = true)
            webViewManager.loadInFamsUpMainTab(AppConfig.FAMSUP_URL)
        }
    }

    private fun currentClickDelayMs(): Long = prefsRepo.settings.value.speed.nextClickDelayMs()
    private fun currentFollowDelayMs(): Long = prefsRepo.settings.value.speed.nextFollowDelayMs()
}
