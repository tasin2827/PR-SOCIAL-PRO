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
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

enum class EngineStatus(val label: String) {
    IDLE("Idle"),
    RUNNING("Running"),
    PAUSED_LOGIN("Paused — Login Required"),
    PAUSED_CAPTCHA("Paused — Captcha / Block Alert")
}

data class AutomationUiState(
    val status: EngineStatus = EngineStatus.IDLE,
    val stepText: String = "Ready to start PR Social automation",
    val currentTargetHandle: String = "",
    val remainingTimerMs: Long = 0L,
    val isNonStop: Boolean = false
)

interface CloneEngineHooks {
    fun onLog(message: String, isError: Boolean)
    fun onBalanceUpdated(balanceText: String)
    fun onTaskCompleted(rewardUsd: Double, latestBalance: String?)
    fun onSaveStopDiag(reason: String, timeLabel: String)
    fun readLastStopDiag(): Pair<String, String>
    fun isHumanTouchEnabled(): Boolean
    fun hourlyFollowLimit(): Int
    fun isSmartIgCooldownEnabled(): Boolean
    fun speed(): AutomationSpeed
    fun hourlyCooldownWaitMs(): Long
    fun onRecordFollowCompleted()
    fun onClearHourlyWindow()
    fun onRefreshPrunedCount()
}

class PrSocialEngine(
    private val context: Context,
    private val webViewManager: WebViewManager,
    private val alarmManager: CaptchaAlarmManager,
    private val scope: CoroutineScope,
    private val shouldKeepRunningExternal: () -> Boolean = { true },
    private val cloneHooks: CloneEngineHooks? = null
) {
    companion object {
        private val STRICT_FOLLOW_REGEX = Regex("""\bfollow on instagram\b""", RegexOption.IGNORE_CASE)
        private val FORBIDDEN_TASK_REGEX = Regex("""\b(comment|custom comment|like|коммент|лайк)\b""", RegexOption.IGNORE_CASE)
    }

    private val statsRepo by lazy { StatsRepository.getInstance(context) }
    private val prefsRepo by lazy { AutomationPreferences.getInstance(context) }
    private val diagPrefs by lazy { context.getSharedPreferences("pr_social_engine_diag", Context.MODE_PRIVATE) }

    private fun logMsg(msg: String, isError: Boolean = false) {
        if (cloneHooks != null) cloneHooks.onLog(msg, isError)
        else statsRepo.appendLog(msg, isError = isError)
    }

    private fun isHumanTouchOn(): Boolean =
        cloneHooks?.isHumanTouchEnabled() ?: prefsRepo.settings.value.humanTouchEnabled

    private fun currentSpeed(): AutomationSpeed =
        cloneHooks?.speed() ?: prefsRepo.settings.value.speed

    private fun currentHourlyLimit(): Int =
        cloneHooks?.hourlyFollowLimit() ?: prefsRepo.settings.value.hourlyFollowLimit

    private fun isSmartCooldownOn(): Boolean =
        cloneHooks?.isSmartIgCooldownEnabled() ?: prefsRepo.settings.value.smartIgCooldownEnabled

    private fun getCooldownWaitMs(): Long =
        cloneHooks?.hourlyCooldownWaitMs() ?: prefsRepo.getHourlyCooldownWaitMs()

    private fun recordFollowDone(rewardUsd: Double, latestBalance: String?) {
        if (cloneHooks != null) {
            cloneHooks.onTaskCompleted(rewardUsd, latestBalance)
            cloneHooks.onRecordFollowCompleted()
        } else {
            statsRepo.recordTaskCompleted(rewardUsd, latestBalance)
            prefsRepo.recordFollowCompleted()
        }
    }

    private fun updateSiteBalanceValue(balance: String) {
        if (cloneHooks != null) cloneHooks.onBalanceUpdated(balance)
        else statsRepo.updateSiteBalance(balance)
    }

    private fun clearHourlyWindowSafe() {
        if (cloneHooks != null) cloneHooks.onClearHourlyWindow()
        else prefsRepo.clearHourlyFollowWindow()
    }

    private fun refreshPrunedCountSafe() {
        if (cloneHooks != null) cloneHooks.onRefreshPrunedCount()
        else prefsRepo.refreshPrunedCount()
    }

    private val _state = MutableStateFlow(AutomationUiState())
    val state: StateFlow<AutomationUiState> = _state.asStateFlow()

    private var loopJob: Job? = null
    @Volatile
    private var isEngineActiveFlag: Boolean = false
    private var lastActivityMs: Long = System.currentTimeMillis()
    private val skippedUsernames = mutableMapOf<String, Long>()
    private val recentFollowedUsernames = mutableMapOf<String, Long>()
    private var takenNextAttempts: Int = 0
    private var consecutiveTakenCount: Int = 0
    private var justCompletedTask: Boolean = false
    private var completedBurstCount: Int = 0
    private var sessionFollowsForCoffeeBreak: Int = 0
    private var tasksPausedBackoffLevel: Int = 0
    private val wrongCategoryIndices = mutableSetOf<Int>()
    private var categoryMissStreak: Int = 0
    private var consecutiveStartNoProgressCount: Int = 0
    private var consecutiveBlankOrNullMainCount: Int = 0
    private var tasksSinceViewerRecycle: Int = 0

    init {
        val (lastReason, lastTime) = cloneHooks?.readLastStopDiag() ?: (
            diagPrefs.getString("last_stop_reason", "").orEmpty() to
                diagPrefs.getString("last_stop_time_label", "").orEmpty()
            )
        if (lastReason.isNotBlank()) {
            val summary = if (lastTime.isNotBlank()) {
                "Last stop ($lastTime): $lastReason"
            } else {
                "Last stop: $lastReason"
            }
            _state.value = _state.value.copy(stepText = summary)
            logMsg(summary)
        }
    }

    private fun shouldKeepRunning(): Boolean = isEngineActiveFlag && shouldKeepRunningExternal()

    fun isRunning(): Boolean = isEngineActiveFlag && loopJob?.isActive == true

    fun start() {
        if (loopJob?.isActive == true && isEngineActiveFlag) return
        alarmManager.stopAlarm()
        skippedUsernames.clear()
        recentFollowedUsernames.clear()
        takenNextAttempts = 0
        consecutiveTakenCount = 0
        justCompletedTask = false
        completedBurstCount = 0
        sessionFollowsForCoffeeBreak = 0
        tasksPausedBackoffLevel = 0
        wrongCategoryIndices.clear()
        categoryMissStreak = 0
        consecutiveStartNoProgressCount = 0
        consecutiveBlankOrNullMainCount = 0
        tasksSinceViewerRecycle = 0
        refreshPrunedCountSafe()
        lastActivityMs = System.currentTimeMillis()
        isEngineActiveFlag = true
        _state.value = _state.value.copy(
            status = EngineStatus.RUNNING,
            stepText = "State 1: Loading pr.social..."
        )
        logMsg("Automation started -> ${AppConfig.TARGET_URL}")

        launchLoopJob()
    }

    private fun launchLoopJob() {
        val job = scope.launch {
            while (shouldKeepRunning()) {
                try {
                    runAutomationLoop()
                } catch (e: CancellationException) {
                    if (!shouldKeepRunning()) break
                    Log.w("PrSocialEngine", "Transient cancellation ignored while automation should stay active")
                    logMsg("Transient cancellation ignored while automation should stay active")
                    if (!isActive) break
                    delay(1000L)
                } catch (t: Throwable) {
                    Log.e("PrSocialEngine", "Transient error caught in background loop: ${t.message}", t)
                    logMsg(
                        "Engine recovered from error: ${t.localizedMessage ?: t::class.java.simpleName}",
                        isError = true
                    )
                    recoverToTasksPage()
                    delay(5000L)
                }
            }
        }
        loopJob = job
        job.invokeOnCompletion { cause ->
            if (cause is CancellationException && shouldKeepRunning() && scope.isActive) {
                Log.w("PrSocialEngine", "Loop job cancelled while running — recreating self-healing loop")
                scope.launch {
                    delay(1000L)
                    if (shouldKeepRunning() && loopJob?.isActive != true) {
                        launchLoopJob()
                    }
                }
            }
        }
    }

    @Volatile
    private var consecutiveJsTimeouts: Int = 0

    private suspend fun safeEvalJs(webView: WebView, script: String): String? {
        val startedAt = System.currentTimeMillis()
        val result = withTimeoutOrNull(7_000L) {
            webViewManager.evaluateJs(webView, script)
        }
        val elapsedMs = System.currentTimeMillis() - startedAt
        if (result == null && elapsedMs >= 6_800L) {
            consecutiveJsTimeouts++
            Log.w("PrSocialEngine", "JS evaluation timed out (screen off throttle, count=$consecutiveJsTimeouts). Waking WebViews...")
            try {
                withContext(Dispatchers.Main) {
                    runCatching { webView.resumeTimers() }
                    runCatching { webView.onResume() }
                }
            } catch (_: Throwable) {
            }
            if (consecutiveJsTimeouts >= 2 && shouldKeepRunning()) {
                consecutiveJsTimeouts = 0
                logMsg("Repeated JS timeout in background -> reloading pr.social/tasks & continuing", isError = true)
                recoverToTasksPage()
                delay(3_000L)
            }
            return null
        }
        if (result != null) {
            consecutiveJsTimeouts = 0
        }
        return result
    }

    private suspend fun recoverToTasksPage() {
        try {
            withContext(Dispatchers.Main) {
                webViewManager.activeLiveWebTab.value = 0
                webViewManager.clearViewerTab()
                webViewManager.mainWebView.loadUrl(AppConfig.TASKS_URL)
            }
        } catch (_: Throwable) {
        }
        lastActivityMs = System.currentTimeMillis()
    }

    fun stopEngine(reason: String) {
        val cleanReason = reason.trim().ifBlank { "Stopped (unspecified)" }
        val lower = cleanReason.lowercase(Locale.US)
        val isExpected = lower.contains("user") || lower.contains("notification stop") ||
            lower.contains("timer completed") || lower.contains("timer expired") ||
            lower.contains("signed out")
        com.example.service.StopDiagnostics.recordStopCalled(
            context = context,
            reason = cleanReason,
            isExpected = isExpected
        )
        val timeLabel = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        isEngineActiveFlag = false
        loopJob?.cancel()
        loopJob = null
        recentFollowedUsernames.clear()
        takenNextAttempts = 0
        consecutiveTakenCount = 0
        justCompletedTask = false
        completedBurstCount = 0
        sessionFollowsForCoffeeBreak = 0
        tasksPausedBackoffLevel = 0
        wrongCategoryIndices.clear()
        categoryMissStreak = 0
        consecutiveStartNoProgressCount = 0
        consecutiveBlankOrNullMainCount = 0
        tasksSinceViewerRecycle = 0
        alarmManager.stopAlarm()
        webViewManager.activeLiveWebTab.value = 0

        if (cloneHooks != null) {
            cloneHooks.onSaveStopDiag(cleanReason, timeLabel)
        } else {
            diagPrefs.edit()
                .putString("last_stop_reason", cleanReason)
                .putString("last_stop_time_label", timeLabel)
                .putLong("last_stop_timestamp_ms", System.currentTimeMillis())
                .commit()
        }

        val displayMsg = "Stopped ($timeLabel): $cleanReason"
        _state.value = _state.value.copy(
            status = EngineStatus.IDLE,
            stepText = displayMsg,
            currentTargetHandle = ""
        )
        logMsg(displayMsg, isError = !cleanReason.contains("user", ignoreCase = true) && !cleanReason.contains("completed", ignoreCase = true))
    }

    fun stop(reason: String) = stopEngine(reason)

    fun updateCountdownState(remainingMs: Long, isNonStop: Boolean) {
        _state.value = _state.value.copy(
            remainingTimerMs = remainingMs,
            isNonStop = isNonStop
        )
    }

    fun resumeAfterUserAction() {
        alarmManager.stopAlarm()
        if (loopJob?.isActive == true && isEngineActiveFlag) {
            lastActivityMs = System.currentTimeMillis()
            _state.value = _state.value.copy(
                status = EngineStatus.RUNNING,
                stepText = "Resuming PR Social automation..."
            )
            logMsg("User resumed automation")
        } else {
            start()
        }
    }

    private suspend fun runAutomationLoop() {
        webViewManager.activeLiveWebTab.value = 0
        val currentMain = webViewManager.mainPageUrl.value
        if (!currentMain.contains("pr.social", ignoreCase = true)) {
            webViewManager.loadInMainTab(AppConfig.TARGET_URL)
            delay(2500L)
        }

        while (scope.isActive && shouldKeepRunning()) {
            try {
                // If paused for login or captcha, freeze watchdog and wait cleanly
                if (_state.value.status == EngineStatus.PAUSED_CAPTCHA ||
                    _state.value.status == EngineStatus.PAUSED_LOGIN
                ) {
                    lastActivityMs = System.currentTimeMillis()
                    delay(1000L)
                    continue
                }

                // Per-task 45s watchdog check
                if (System.currentTimeMillis() - lastActivityMs > AppConfig.TASK_WATCHDOG_MS) {
                    logMsg("Watchdog 45s recovery -> reloading pr.social/tasks", isError = true)
                    takenNextAttempts = 0
                    consecutiveTakenCount = 0
                    webViewManager.activeLiveWebTab.value = 0
                    webViewManager.clearViewerTab()
                    webViewManager.loadInMainTab(AppConfig.TASKS_URL)
                    lastActivityMs = System.currentTimeMillis()
                    delay(3000L)
                    continue
                }

                // STATE 1: Inspect mainWebView and navigate to /tasks -> Instagram
                var mainInfo = inspectMain()
                if (mainInfo == null) {
                    consecutiveBlankOrNullMainCount++
                    if (consecutiveBlankOrNullMainCount >= 4) {
                        logMsg("PR Social page unresponsive/blank -> refreshing once", isError = true)
                        performFullTaskListReload("Blank/unresponsive page -> refreshing pr.social/tasks...")
                        continue
                    }
                    delay(400L)
                    continue
                }

                if (!mainInfo.isOnTasks &&
                    !mainInfo.isLogin &&
                    !mainInfo.isCaptcha &&
                    !mainInfo.isTasksPaused &&
                    !mainInfo.isFollowsChecking &&
                    mainInfo.modalState == "none" &&
                    mainInfo.taskCount == 0 &&
                    mainInfo.balance.isBlank()
                ) {
                    if (isMainDomBlank()) {
                        consecutiveBlankOrNullMainCount++
                        if (consecutiveBlankOrNullMainCount >= 2) {
                            logMsg("PR Social blank white screen detected -> refreshing once", isError = true)
                            performFullTaskListReload("Blank screen detected -> refreshing pr.social/tasks...")
                            continue
                        }
                        delay(800L)
                        continue
                    }
                }
                consecutiveBlankOrNullMainCount = 0

                if (mainInfo.isCaptcha) {
                    triggerAlertPause("Captcha detected on pr.social! Solve in Live Web -> Tab 1.")
                    continue
                }

                if (mainInfo.isLogin) {
                    triggerLoginPause("Please log into pr.social in Live Web -> Tab 1")
                    continue
                }

                if (mainInfo.isTasksPaused) {
                    performTasksPausedBackoff()
                    continue
                }

                if (mainInfo.isFollowsChecking || mainInfo.modalState == "follows_checking") {
                    performFollowsBeingCheckedCooldown(hasOpenModal = mainInfo.modalState == "follows_checking")
                    continue
                }

                if (mainInfo.taskCount > 0) {
                    tasksPausedBackoffLevel = 0
                }

                if (mainInfo.balance.isNotBlank()) {
                    updateSiteBalanceValue(mainInfo.balance)
                }
                if (mainInfo.pendingBalance.isNotBlank() && cloneHooks == null) {
                    statsRepo.updatePendingBalance(mainInfo.pendingBalance)
                }

                // Jump straight into modal if already open
                when (mainInfo.modalState) {
                    "follows_checking" -> {
                        performFollowsBeingCheckedCooldown(hasOpenModal = true)
                        continue
                    }
                    "another_in_progress" -> {
                        handleAnotherTaskInProgressModal()
                        continue
                    }
                    "start_ready", "all_taken" -> {
                        handleOpenModalState(mainInfo)
                        continue
                    }
                    "in_progress" -> {
                        handleInProgressTask(mainInfo)
                        continue
                    }
                    "on_review" -> {
                        handleOnReviewState(mainInfo)
                        continue
                    }
                }

                // Navigate Dashboard -> Bottom Nav "Tasks" (proportional native tap + JS click + URL fallback)
                if (!mainInfo.isOnTasks) {
                    updateStep("State 1: Tapping bottom Tasks tab...")
                    val tappedNav = tapElementViaJsCoords(
                        webViewManager.mainWebView,
                        PrSocialJsScripts.FIND_TASKS_NAV_COORDS
                    )
                    lastActivityMs = System.currentTimeMillis()
                    var reachedViaTap = if (tappedNav) {
                        pollUntil(1500L, 150L) { inspectMain()?.isOnTasks == true }
                    } else {
                        false
                    }
                    if (!reachedViaTap && tappedNav) {
                        safeEvalJs(
                            webViewManager.mainWebView,
                            PrSocialJsScripts.CLICK_TASKS_NAV_FALLBACK
                        )
                        lastActivityMs = System.currentTimeMillis()
                        reachedViaTap = pollUntil(1200L, 150L) { inspectMain()?.isOnTasks == true }
                    }
                    if (!reachedViaTap) {
                        updateStep("State 1: Loading pr.social/tasks...")
                        webViewManager.loadInMainTab(AppConfig.TASKS_URL)
                        lastActivityMs = System.currentTimeMillis()
                        pollUntil(4000L, 250L) { inspectMain()?.isOnTasks == true }
                    }
                    delay(postClickDelayMs())
                    continue
                }

                // Handle "Task in progress" top banner -> tap Continue ONCE -> finish or verify
                if (mainInfo.hasTaskInProgressBanner) {
                    handleTaskInProgressBanner()
                    continue
                }

                // Identify & select Instagram pill by logo/attributes + verify "Instagram" header (NEVER assume slot position)
                if (!mainInfo.isInstagramSelected) {
                    selectAndVerifyInstagramCategory()
                    continue
                }
                wrongCategoryIndices.clear()
                categoryMissStreak = 0

                // Enforce hourly follow quota BEFORE opening next task (keeps service & timer alive)
                val cooldownWaitMs = getCooldownWaitMs()
                if (cooldownWaitMs > 0L) {
                    val limit = currentHourlyLimit()
                    if (isSmartCooldownOn()) {
                        performSmartIgSafetyCooldown(remainingWindowMs = cooldownWaitMs, limit = limit)
                    } else {
                        val waitMin = ((cooldownWaitMs + 59_999L) / 60_000L).coerceAtLeast(1L)
                        updateStep("Hourly limit ($limit/hr) reached — resuming in ${waitMin}m")
                        lastActivityMs = System.currentTimeMillis()
                        delay(minOf(5_000L, cooldownWaitMs.coerceAtLeast(1_000L)))
                    }
                    continue
                }

                // If "This is the end of the list." or 0 rows found, try pagination '>' or reload from top
                if (mainInfo.isEndOfList || mainInfo.taskCount == 0) {
                    if (!mainInfo.isEndOfList) {
                        updateStep("Revealing Instagram task list (${mainInfo.headerTaskCount} listed)...")
                        webViewManager.performHumanSwipe(
                            webViewManager.mainWebView,
                            Random.nextInt(180, 290).toFloat()
                        )
                        delay(Random.nextLong(350L, 650L))
                        safeEvalJs(webViewManager.mainWebView, PrSocialJsScripts.REVEAL_TASKS_LIST)
                        var foundAfterScroll: MainPageInfo? = null
                        pollUntil(4000L, 200L) {
                            val check = inspectMain()
                            if (check != null && check.taskCount > 0 && !check.isEndOfList) {
                                foundAfterScroll = check
                                true
                            } else false
                        }
                        if (foundAfterScroll != null) {
                            mainInfo = foundAfterScroll!!
                        }
                    }

                    if (mainInfo.isEndOfList || mainInfo.taskCount == 0) {
                        if (tryAdvancePaginationNext()) {
                            continue
                        }
                        val recheck = inspectMain()
                        val onlyNonFollowOnPage = mainInfo.skippedNonFollowCount > 0 || (recheck?.skippedNonFollowCount ?: 0) > 0
                        if (!onlyNonFollowOnPage && (mainInfo.isEndOfList || (recheck != null && recheck.isEndOfList))) {
                            performFullTaskListReload("End of list reached -> refreshing pr.social/tasks...")
                            continue
                        }
                        val waitMsg = if (onlyNonFollowOnPage) {
                            "Only Comment/Like tasks on page — waiting 45s to reload..."
                        } else {
                            "No Instagram Follow tasks available — waiting 45s to reload..."
                        }
                        waitEmptyListReloadDelay(waitMsg, onlyNonFollowOnPage)
                        continue
                    }
                }

                // Preventive check: if "task in progress" exists anywhere in DOM, scroll to top and click Continue first
                val bannerScrollCheck = safeEvalJs(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.scrollToTopForContinueScript(onlyIfBannerPresent = true)
                )
                if (bannerScrollCheck == "has_banner") {
                    delay(150L)
                    if (handleTaskInProgressBanner()) {
                        continue
                    }
                }

                // STATE 2: Scroll first -> wait 150ms -> measure rect -> proportional MotionEvent tap (with JS fallback)
                updateStep("State 2: Locating first Follow on Instagram task...")
                val skippedJson = JSONArray(pruneAndGetSkippedUsernames()).toString()
                val scrollRaw = safeEvalJs(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.scrollToFirstFollowTaskScript(skippedJson)
                )
                val scrollJson = scrollRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (scrollJson?.optBoolean("found", false) != true) {
                    if (tryAdvancePaginationNext()) {
                        continue
                    }
                    if (scrollJson?.optBoolean("allSkipped", false) == true) {
                        performFullTaskListReload("All page tasks skipped -> refreshing pr.social/tasks...")
                        continue
                    }
                    val skippedBad = scrollJson?.optInt("skippedNonFollowRows", 0) ?: 0
                    if (skippedBad > 0 || mainInfo.skippedNonFollowCount > 0) {
                        waitEmptyListReloadDelay("Only Comment/Like tasks on page — waiting 45s to reload...", true)
                        continue
                    }
                    delay(400L)
                    continue
                }

                // Wait 150ms for layout scroll to settle before reading getBoundingClientRect()
                delay(if (prefsRepo.settings.value.humanTouchEnabled) Random.nextLong(150L, 260L) else 150L)

                val measureRaw = safeEvalJs(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.MEASURE_FIRST_FOLLOW_TASK
                )
                val measureJson = measureRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (measureJson?.optBoolean("found", false) != true) {
                    delay(300L)
                    continue
                }

                val cx = measureJson.optDouble("x", 0.0).toFloat()
                val cy = measureJson.optDouble("y", 0.0).toFloat()
                val elW = measureJson.optDouble("width", 0.0).toFloat()
                val elH = measureJson.optDouble("height", 0.0).toFloat()
                val innerW = measureJson.optDouble("innerWidth", 0.0).toFloat()
                val innerH = measureJson.optDouble("innerHeight", 0.0).toFloat()
                val rowText = measureJson.optString("text", "")
                if (!STRICT_FOLLOW_REGEX.containsMatchIn(rowText) ||
                    FORBIDDEN_TASK_REGEX.containsMatchIn(rowText) ||
                    rowText.contains("comment", ignoreCase = true) ||
                    rowText.contains("like", ignoreCase = true)
                ) {
                    logMsg("[PR SKIP] Blocked non-Follow task row: $rowText")
                    continue
                }

                val foundMsg = "[PR] Found task: $rowText at (${cx.toInt()}, ${cy.toInt()})"
                Log.d("PrSocialEngine", foundMsg)
                logMsg(foundMsg)

                if (cx > 0f && cy > 0f) {
                    webViewManager.dispatchNativeTap(
                        webView = webViewManager.mainWebView,
                        cssX = cx,
                        cssY = cy,
                        innerWidth = innerW,
                        innerHeight = innerH,
                        elementWidth = elW,
                        elementHeight = elH
                    )
                }
                lastActivityMs = System.currentTimeMillis()
                delay(postClickDelayMs())

                // Readiness check for modal to open; fire synthetic JS click fallback if still closed after 400ms
                var modalInfo: MainPageInfo? = null
                var jsFallbackSent = false
                val waitStartMs = System.currentTimeMillis()
                pollUntil(3500L, 200L) {
                    val snap = inspectMain()
                    if (snap != null && snap.modalState != "none") {
                        modalInfo = snap
                        true
                    } else {
                        if (!jsFallbackSent && System.currentTimeMillis() - waitStartMs >= 400L) {
                            jsFallbackSent = true
                            safeEvalJs(
                                webViewManager.mainWebView,
                                PrSocialJsScripts.CLICK_FIRST_FOLLOW_TASK_FALLBACK
                            )
                        }
                        false
                    }
                }

                val opened = modalInfo ?: run {
                    logMsg("[PR WARN] Task tap did not open modal: $rowText")
                    continue
                }
                if (opened.isFollowsChecking || opened.modalState == "follows_checking") {
                    performFollowsBeingCheckedCooldown(hasOpenModal = opened.modalState == "follows_checking")
                    continue
                }
                when (opened.modalState) {
                    "another_in_progress" -> handleAnotherTaskInProgressModal()
                    "start_ready", "all_taken" -> handleOpenModalState(opened)
                    "in_progress" -> handleInProgressTask(opened)
                    "on_review" -> handleOnReviewState(opened)
                }
            } catch (e: CancellationException) {
                if (!shouldKeepRunning()) throw e
                if (!scope.isActive) break
                delay(1000L)
            } catch (t: Throwable) {
                Log.e("PrSocialEngine", "Transient error caught in background loop: ${t.message}", t)
                logMsg(
                    "Loop iteration recovered: ${t.localizedMessage ?: t::class.java.simpleName}",
                    isError = true
                )
                recoverToTasksPage()
                delay(5000L)
            }
        }
    }

    // STATE 3: Tap Start • $... or close top-right × if "All places are taken"
    private suspend fun handleOpenModalState(initialInfo: MainPageInfo) {
        var current = initialInfo
        var safetySkipCount = 0

        while (scope.isActive && safetySkipCount < 15) {
            lastActivityMs = System.currentTimeMillis()
            if (current.isFollowsChecking || current.modalState == "follows_checking") {
                takenNextAttempts = 0
                performFollowsBeingCheckedCooldown(hasOpenModal = current.modalState == "follows_checking")
                return
            }
            if (current.modalState == "another_in_progress") {
                takenNextAttempts = 0
                handleAnotherTaskInProgressModal()
                return
            }
            if (current.isForbiddenTask && (current.modalState == "start_ready" || current.modalState == "in_progress")) {
                takenNextAttempts = 0
                autoCancelForbiddenTaskModal(current.modalUsername, "non-Follow (Like/Comment)")
                return
            }
            if (current.modalState == "all_taken") {
                if (takenNextAttempts < 2) {
                    takenNextAttempts++
                    val attemptNo = takenNextAttempts
                    updateStep("State 3: All places taken -> Next task ($attemptNo/2)...")
                    logMsg("All places taken (${current.modalUsername.ifBlank { "task" }}) -> Next task ($attemptNo/2)")
                    delay(allTakenRetryDelayMs())
                    val prevUser = current.modalUsername
                    val clickedNext = tapElementViaJsCoords(
                        webViewManager.mainWebView,
                        PrSocialJsScripts.FIND_NEXT_TASK_BUTTON_COORDS
                    )
                    if (clickedNext) {
                        delay(allTakenRetryDelayMs())
                        val nextModal = waitForModalChange(prevUsername = prevUser, timeoutMs = 4000L)
                            ?: inspectMain()
                        if (nextModal != null && (nextModal.modalState != "none" || nextModal.isFollowsChecking)) {
                            current = nextModal
                            safetySkipCount++
                            continue
                        }
                        takenNextAttempts = 0
                        return
                    }
                }

                takenNextAttempts = 0
                if (current.modalUsername.isNotBlank()) {
                    markUsernameSkipped(current.modalUsername)
                }
                updateStep("State 3: All places taken -> closing modal ×...")
                logMsg("All places taken (${current.modalUsername.ifBlank { "task" }}) -> closing ×")
                delay(allTakenRetryDelayMs())
                tapElementViaJsCoords(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS
                )
                delay(postClickDelayMs())
                val checkAfterClose = inspectMain()
                if (checkAfterClose != null && checkAfterClose.modalState != "none") {
                    safeEvalJs(
                        webViewManager.mainWebView,
                        PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK
                    )
                    delay(postClickDelayMs())
                    pollUntil(1600L, 200L) {
                        val snap = inspectMain()
                        snap != null && snap.modalState == "none"
                    }
                }
                consecutiveTakenCount++
                logMsg("Consecutive all-taken count: $consecutiveTakenCount/4")
                if (consecutiveTakenCount >= 4) {
                    performAllTakenCooldownAndReload()
                }
                return
            }

            if (current.modalState == "start_ready") {
                if (justCompletedTask) {
                    if (isFastMode()) {
                        val preStartWaitMs = Random.nextLong(1100L, 1401L)
                        updateStep("Fast Mode: Next Start in ~1.2s (${current.modalUsername})...")
                        lastActivityMs = System.currentTimeMillis()
                        delay(preStartWaitMs)
                    } else {
                        val preStartWaitMs = Random.nextLong(4500L, 6501L)
                        val waitEnd = System.currentTimeMillis() + preStartWaitMs
                        while (scope.isActive && _state.value.status == EngineStatus.RUNNING && System.currentTimeMillis() < waitEnd) {
                            val remSec = ((waitEnd - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(1L)
                            updateStep("Waiting ${remSec}s before Start (${current.modalUsername})...")
                            lastActivityMs = System.currentTimeMillis()
                            delay(minOf(500L, (waitEnd - System.currentTimeMillis()).coerceAtLeast(100L)))
                        }
                    }
                    justCompletedTask = false
                    if (_state.value.status != EngineStatus.RUNNING) return
                }

                updateStep("State 3: Tapping Start ${current.modalReward} (${current.modalUsername})...")
                webViewManager.clearViewerTab()
                tapElementViaJsCoords(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.FIND_START_BUTTON_COORDS
                )
                delay(postClickDelayMs())

                var updated: MainPageInfo? = null
                pollUntil(3500L, 200L) {
                    val snap = inspectMain()
                    if (snap != null && (snap.modalState == "in_progress" || snap.modalState == "all_taken" || snap.modalState == "another_in_progress" || snap.modalState == "follows_checking" || snap.isFollowsChecking)) {
                        updated = snap
                        true
                    } else false
                }
                val afterStart = updated
                if (afterStart == null) {
                    val blankNow = isMainDomBlank()
                    consecutiveStartNoProgressCount++
                    if (blankNow || consecutiveStartNoProgressCount >= 2) {
                        logMsg("Stuck at Start / blank screen -> refreshing pr.social/tasks once", isError = true)
                        performFullTaskListReload("Stuck at Start -> refreshing pr.social/tasks...")
                    }
                    return
                }
                consecutiveStartNoProgressCount = 0
                if (afterStart.isFollowsChecking || afterStart.modalState == "follows_checking") {
                    takenNextAttempts = 0
                    performFollowsBeingCheckedCooldown(hasOpenModal = afterStart.modalState == "follows_checking")
                    return
                }
                if (afterStart.modalState == "another_in_progress") {
                    takenNextAttempts = 0
                    handleAnotherTaskInProgressModal()
                    return
                }
                if (afterStart.modalState == "all_taken") {
                    current = afterStart
                    safetySkipCount++
                    continue
                }
                if (afterStart.modalState == "in_progress") {
                    takenNextAttempts = 0
                    handleInProgressTask(afterStart)
                    return
                }
                return
            }

            if (current.modalState == "in_progress") {
                takenNextAttempts = 0
                handleInProgressTask(current)
                return
            }
            if (current.modalState == "on_review") {
                takenNextAttempts = 0
                handleOnReviewState(current)
                return
            }
            return
        }
        takenNextAttempts = 0
    }

    // STATE 4 & STATE 5: Follow on Tab 2 -> Return to Tab 1 -> Check my follow -> Next task
    private suspend fun handleInProgressTask(info: MainPageInfo, fromContinueBanner: Boolean = false) {
        if (info.isForbiddenTask) {
            autoCancelForbiddenTaskModal(info.modalUsername, "in-progress non-Follow (Like/Comment)")
            return
        }
        takenNextAttempts = 0
        val handle = info.modalUsername.ifBlank { "Instagram user" }
        _state.value = _state.value.copy(currentTargetHandle = handle)
        lastActivityMs = System.currentTimeMillis()

        var profileActionResult = "ok"
        var pausedInState4 = false
        if (fromContinueBanner && isRecentlyFollowed(handle)) {
            updateStep("State 5: $handle already followed -> verifying follow...")
            logMsg("Continue banner -> $handle already followed; skipping Tab 2 -> Check my follow")
            webViewManager.activeLiveWebTab.value = 0
            webViewManager.clearViewerTab()
            lastActivityMs = System.currentTimeMillis()
        } else {
        try {
            webViewManager.activeLiveWebTab.value = 1
            updateStep("State 4: Opening Instagram profile $handle...")
            val loadDeadlineMs = System.currentTimeMillis() + 12_000L

            // 2.5s URL load check + fallback directly from Tab 1 modal
            var viewerStarted = pollUntil(2500L, 250L) {
                val urlNow = webViewManager.getViewerCurrentUrl()
                urlNow.isNotBlank() &&
                    urlNow != "about:blank" &&
                    (urlNow.contains("instagram.com", ignoreCase = true) || urlNow.contains("instagr.am", ignoreCase = true))
            }

            if (!viewerStarted) {
                val freshModal = if (info.modalIgUrl.isBlank() && !info.modalUsername.startsWith("@")) {
                    inspectMain() ?: info
                } else {
                    info
                }
                val fallbackUrl = buildInstagramFallbackUrl(freshModal)
                if (fallbackUrl.isNotBlank()) {
                    logMsg("Tab 2 blank after 2.5s -> loading $fallbackUrl directly")
                    webViewManager.loadInViewerTab(fallbackUrl)
                    delay(350L)
                }
            }

            // Strict remaining time within the 12-second total load timeout
            var igInfo: InstagramProfileInfo? = null
            val remainingLoadMs = (loadDeadlineMs - System.currentTimeMillis()).coerceAtLeast(1500L)
            pollUntil(remainingLoadMs, 250L) {
                lastActivityMs = System.currentTimeMillis()
                val snap = inspectInstagram()
                if (snap != null && (snap.isLogin || snap.isRateLimited || snap.isUnavailable || snap.followState != "loading")) {
                    igInfo = snap
                    true
                } else false
            }

            val profile = igInfo
            if (profile == null) {
                logMsg("Tab 2 stayed blank/unloaded after 12s ($handle) -> recovering", isError = true)
                profileActionResult = "stalled"
            } else if (profile.isLogin) {
                pausedInState4 = true
                triggerLoginPause("Please log into Instagram in Live Web -> Tab 2")
                return
            } else if (profile.isRateLimited) {
                pausedInState4 = true
                triggerAlertPause("Instagram Action Blocked / Try Again Later detected!")
                return
            } else if (profile.isUnavailable) {
                logMsg("Instagram profile unavailable ($handle) -> reporting broken")
                profileActionResult = "broken"
            } else if (profile.followState == "following") {
                markUsernameFollowed(handle)
                if (isFastMode()) {
                    logMsg("Already following $handle -> fast verify")
                    delay(postClickDelayMs())
                } else {
                    logMsg("Already following $handle -> glancing profile before verify")
                    if (Random.nextBoolean()) {
                        webViewManager.performHumanSwipe(
                            webViewManager.viewerWebView,
                            Random.nextInt(120, 241).toFloat()
                        )
                    }
                    delay(Random.nextLong(1200L, 2201L))
                }
            } else if (profile.followState == "follow") {
                updateStep("State 4: Tapping Follow on $handle...")
                val tappedNative = tapElementViaJsCoords(
                    webViewManager.viewerWebView,
                    PrSocialJsScripts.FIND_INSTAGRAM_FOLLOW_COORDS
                )

                var confirmed = pollUntil(1500L, 200L) {
                    val s = inspectInstagram()
                    if (s != null && s.isRateLimited) {
                        triggerAlertPause("Instagram Action Blocked / Try Again Later detected!")
                        return@pollUntil true
                    }
                    s != null && s.followState == "following"
                }

                if (!confirmed && _state.value.status == EngineStatus.RUNNING) {
                    if (!tappedNative) {
                        tapElementViaJsCoords(
                            webViewManager.viewerWebView,
                            PrSocialJsScripts.FIND_INSTAGRAM_FOLLOW_COORDS
                        )
                    } else {
                        safeEvalJs(
                            webViewManager.viewerWebView,
                            PrSocialJsScripts.FALLBACK_CLICK_INSTAGRAM_FOLLOW
                        )
                    }
                    confirmed = pollUntil(2500L, 200L) {
                        val s = inspectInstagram()
                        if (s != null && s.isRateLimited) {
                            triggerAlertPause("Instagram Action Blocked / Try Again Later detected!")
                            return@pollUntil true
                        }
                        s != null && s.followState == "following"
                    }
                }

                if (_state.value.status == EngineStatus.PAUSED_CAPTCHA) {
                    pausedInState4 = true
                    return
                }

                if (confirmed || tappedNative) {
                    markUsernameFollowed(handle)
                }

                val postFollowWaitMs = if (isFastMode()) {
                    Random.nextLong(2800L, 3301L)
                } else {
                    val baseFollowDwellMs = Random.nextLong(4800L, 6801L)
                    val speedFollowMs = prefsRepo.settings.value.speed.nextFollowDelayMs()
                    maxOf(baseFollowDwellMs, speedFollowMs)
                }
                val dwellStartMs = System.currentTimeMillis()
                updateStep("State 4: Dwelling ${String.format(Locale.US, "%.1fs", postFollowWaitMs / 1000.0)} on $handle...")
                if (confirmed) {
                    logMsg("Followed $handle successfully -> dwelling ${postFollowWaitMs}ms")
                } else {
                    logMsg("Follow tap sent for $handle -> dwelling ${postFollowWaitMs}ms")
                }

                // ~40% of tasks: small natural thumb swipe down (110-190px) INSIDE the 4s wait (0 extra seconds!)
                if (Random.nextFloat() < 0.40f) {
                    delay(Random.nextLong(700L, 1250L))
                    if (scope.isActive && _state.value.status == EngineStatus.RUNNING) {
                        webViewManager.performHumanSwipe(
                            webViewManager.viewerWebView,
                            Random.nextInt(110, 191).toFloat()
                        )
                    }
                }

                val elapsedDwell = System.currentTimeMillis() - dwellStartMs
                val remainingDwell = (postFollowWaitMs - elapsedDwell).coerceAtLeast(0L)
                if (remainingDwell > 0L && scope.isActive && _state.value.status == EngineStatus.RUNNING) {
                    lastActivityMs = System.currentTimeMillis()
                    delay(remainingDwell)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            logMsg("State 4 error recovered ($handle): ${t.localizedMessage ?: "error"}", isError = true)
            profileActionResult = "stalled"
        } finally {
            webViewManager.activeLiveWebTab.value = 0
        }
        }

        if (pausedInState4 || _state.value.status != EngineStatus.RUNNING) return

        webViewManager.clearViewerTab()
        lastActivityMs = System.currentTimeMillis()

        if (profileActionResult == "stalled" || profileActionResult == "broken") {
            updateStep("Recovering stalled task on PR Social...")
            var cleared = false
            if (profileActionResult == "broken") {
                tapElementViaJsCoords(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.FIND_CANCEL_OR_BROKEN_COORDS
                )
                delay(postClickDelayMs())
                cleared = pollUntil(2000L, 200L) {
                    val snap = inspectMain()
                    snap != null && snap.modalState == "none"
                }
            }
            if (!cleared) {
                tapElementViaJsCoords(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS
                )
                delay(postClickDelayMs())
                val snapAfterX = inspectMain()
                if (snapAfterX != null && snapAfterX.modalState != "none") {
                    safeEvalJs(
                        webViewManager.mainWebView,
                        PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK
                    )
                }
            }
            if (handle.startsWith("@")) {
                markUsernameSkipped(handle)
            }
            delay(1000L)
            val finalCheck = inspectMain()
            if (finalCheck != null && finalCheck.modalState != "none") {
                webViewManager.loadInMainTab(AppConfig.TASKS_URL)
                delay(2000L)
            }
            return
        }

        // Pre-Check my follow transition pause after returning to Tab 1
        delay(if (isFastMode()) Random.nextLong(550L, 801L) else Random.nextLong(1500L, 2601L))

        // STATE 5: Tap Check my follow ONCE -> wait -> tap Next task
        updateStep("State 5: Tapping Check my follow...")
        var checkClicked = false
        pollUntil(5500L, 200L) {
            if (tapElementViaJsCoords(webViewManager.mainWebView, PrSocialJsScripts.FIND_CHECK_FOLLOW_COORDS)) {
                checkClicked = true
                true
            } else false
        }

        if (!checkClicked) {
            logMsg("Check my follow button not found -> recovering", isError = true)
            return
        }

        delay(postClickDelayMs())

        var reviewInfo: MainPageInfo? = null
        pollUntil(5500L, 200L) {
            val snap = inspectMain()
            if (snap != null && (snap.modalState == "on_review" || snap.modalState == "none" || snap.modalState == "follows_checking" || snap.isFollowsChecking)) {
                reviewInfo = snap
                true
            } else false
        }

        consecutiveTakenCount = 0
        tasksPausedBackoffLevel = 0
        justCompletedTask = true
        completedBurstCount++
        sessionFollowsForCoffeeBreak++
        tasksSinceViewerRecycle++
        val rewardUsd = parseUsdReward(info.modalReward)
        val latestBalance = reviewInfo?.balance?.takeIf { it.isNotBlank() }
        recordFollowDone(rewardUsd, latestBalance)
        logMsg("Task verified ($handle) +$${String.format(Locale.US, "%.4f", rewardUsd)} [$completedBurstCount/5 | $sessionFollowsForCoffeeBreak/20]")
        lastActivityMs = System.currentTimeMillis()
        if (tasksSinceViewerRecycle >= 10 && reviewInfo?.modalState != "another_in_progress") {
            tasksSinceViewerRecycle = 0
            webViewManager.recycleViewerWebView()
        }

        if (reviewInfo?.isFollowsChecking == true || reviewInfo?.modalState == "follows_checking") {
            performFollowsBeingCheckedCooldown(hasOpenModal = reviewInfo?.modalState == "follows_checking")
            return
        }

        if (!isFastMode() && sessionFollowsForCoffeeBreak >= 20) {
            completedBurstCount = 0
            performExtendedSafeBreak()
            if (_state.value.status != EngineStatus.RUNNING) return
        } else if (completedBurstCount >= 5) {
            performHumanBurstRest()
            if (_state.value.status != EngineStatus.RUNNING) return
        }
        if (isFastMode() && sessionFollowsForCoffeeBreak >= 20) {
            sessionFollowsForCoffeeBreak = 0
        }

        if (reviewInfo?.modalState == "on_review") {
            handleOnReviewState(reviewInfo!!)
        }
    }

    private suspend fun handleOnReviewState(info: MainPageInfo) {
        updateStep("State 5: Tapping Next task ->")
        tapElementViaJsCoords(
            webViewManager.mainWebView,
            PrSocialJsScripts.FIND_NEXT_TASK_BUTTON_COORDS
        )
        delay(postClickDelayMs())
        val nextModal = waitForModalChange(prevUsername = info.modalUsername, timeoutMs = 4000L)
        if (nextModal != null) {
            if (nextModal.isFollowsChecking || nextModal.modalState == "follows_checking") {
                performFollowsBeingCheckedCooldown(hasOpenModal = nextModal.modalState == "follows_checking")
            } else if (nextModal.modalState == "another_in_progress") {
                handleAnotherTaskInProgressModal()
            } else if (nextModal.modalState == "start_ready" || nextModal.modalState == "all_taken") {
                handleOpenModalState(nextModal)
            } else if (nextModal.modalState == "in_progress") {
                handleInProgressTask(nextModal)
            }
        }
    }

    private suspend fun selectAndVerifyInstagramCategory() {
        updateStep("State 1: Matching Instagram category by logo...")
        val excludedJson = JSONArray(wrongCategoryIndices.toList()).toString()
        val raw = safeEvalJs(
            webViewManager.mainWebView,
            PrSocialJsScripts.findInstagramCategoryCoordsScript(excludedJson)
        )
        val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (json?.optBoolean("alreadySelected", false) == true) {
            wrongCategoryIndices.clear()
            categoryMissStreak = 0
            revealTasksIfNeeded()
            return
        }
        var activeJson = json
        var score = activeJson?.optInt("score", -1) ?: -1
        var matchedIndex = activeJson?.optInt("matchedIndex", -1) ?: -1
        if (activeJson?.optBoolean("found", false) == true && score >= 30) {
            if (activeJson.optBoolean("scrolled", false)) {
                delay(180L)
                val reRaw = safeEvalJs(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.findInstagramCategoryCoordsScript(excludedJson)
                )
                val reJson = reRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (reJson?.optBoolean("alreadySelected", false) == true) {
                    wrongCategoryIndices.clear()
                    categoryMissStreak = 0
                    revealTasksIfNeeded()
                    return
                }
                if (reJson?.optBoolean("found", false) == true) {
                    activeJson = reJson
                    score = reJson.optInt("score", score)
                    matchedIndex = reJson.optInt("matchedIndex", matchedIndex)
                }
            }
            val cx = activeJson.optDouble("x", 0.0).toFloat()
            val cy = activeJson.optDouble("y", 0.0).toFloat()
            val w = activeJson.optDouble("width", 0.0).toFloat()
            val h = activeJson.optDouble("height", 0.0).toFloat()
            val innerW = activeJson.optDouble("innerWidth", 0.0).toFloat()
            val innerH = activeJson.optDouble("innerHeight", 0.0).toFloat()
            if (cx > 0f && cy > 0f) {
                webViewManager.dispatchNativeTap(
                    webView = webViewManager.mainWebView,
                    cssX = cx,
                    cssY = cy,
                    innerWidth = innerW,
                    innerHeight = innerH,
                    elementWidth = w,
                    elementHeight = h
                )
            }
            lastActivityMs = System.currentTimeMillis()
            delay(900L)
            val selectedPrimary = pollUntil(1200L, 200L) {
                inspectMain()?.isInstagramSelected == true
            }
            if (selectedPrimary) {
                wrongCategoryIndices.clear()
                categoryMissStreak = 0
                revealTasksIfNeeded()
                return
            }
            // Fallback: trigger single synthetic JS click on the matched outer card before retrying
            safeEvalJs(
                webViewManager.mainWebView,
                PrSocialJsScripts.CLICK_INSTAGRAM_CATEGORY_FALLBACK
            )
            lastActivityMs = System.currentTimeMillis()
            delay(900L)
            val selectedFallback = pollUntil(1400L, 200L) {
                inspectMain()?.isInstagramSelected == true
            }
            if (selectedFallback) {
                wrongCategoryIndices.clear()
                categoryMissStreak = 0
                revealTasksIfNeeded()
            } else {
                // Only blacklist uncertain matches; never blacklist high-confidence IG logo matches (slow proxy/DOM)
                if (matchedIndex >= 0 && score < 50) {
                    wrongCategoryIndices.add(matchedIndex)
                    logMsg("[PR WARN] Category pill #$matchedIndex (score=$score) did not open Instagram -> blacklisted")
                } else {
                    categoryMissStreak++
                    logMsg("[PR WARN] High-confidence IG pill #$matchedIndex (score=$score) did not switch yet -> retrying")
                    if (categoryMissStreak >= 4) {
                        categoryMissStreak = 0
                        wrongCategoryIndices.clear()
                        performFullTaskListReload("Refreshing pr.social/tasks to select Instagram tab...")
                        return
                    }
                }
                delay(400L)
            }
            return
        }

        // Strict rule: NEVER blind-cycle fallback pills if score < 30; wait calmly & reload after repeated misses
        categoryMissStreak++
        logMsg("[PR WARN] Instagram pill not matched yet (score=$score, excluded=${wrongCategoryIndices.size})")
        lastActivityMs = System.currentTimeMillis()
        if (categoryMissStreak >= 4) {
            categoryMissStreak = 0
            wrongCategoryIndices.clear()
            performFullTaskListReload("Refreshing pr.social/tasks to locate Instagram tab...")
        } else {
            delay(1200L)
        }
    }

    private suspend fun revealTasksIfNeeded() {
        val snap = inspectMain()
        if (snap != null && snap.isInstagramSelected && snap.taskCount == 0) {
            webViewManager.performHumanSwipe(
                webViewManager.mainWebView,
                Random.nextInt(170, 270).toFloat()
            )
            delay(Random.nextLong(300L, 550L))
            safeEvalJs(webViewManager.mainWebView, PrSocialJsScripts.REVEAL_TASKS_LIST)
            pollUntil(2600L, 200L) {
                val check = inspectMain()
                check != null && check.taskCount > 0
            }
        }
    }

    private suspend fun performSmartIgSafetyCooldown(remainingWindowMs: Long, limit: Int) {
        val recoveryBufferMs = Random.nextLong(300_000L, 900_001L)
        val totalCooldownMs = (remainingWindowMs + recoveryBufferMs).coerceAtLeast(25 * 60_000L)
        val totalSec = (totalCooldownMs / 1000L).toInt().coerceAtLeast(1)
        val bufferMins = (recoveryBufferMs / 60_000L).coerceAtLeast(5L)
        logMsg(
            "Hourly limit ($limit/hr) reached -> IG Safety Cooldown for ${totalSec / 60}m ${totalSec % 60}s (~${bufferMins}m recovery buffer)"
        )
        for (remSec in totalSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING || !isEngineActiveFlag) return
            if (currentHourlyLimit() <= 0 || !isSmartCooldownOn()) {
                lastActivityMs = System.currentTimeMillis()
                return
            }
            lastActivityMs = System.currentTimeMillis()
            val mins = remSec / 60
            val secs = remSec % 60
            updateStep("🛡️ IG Safety Cooldown: Resuming in ${mins}m ${secs}s (Account Protection)")
            delay(1000L)
        }
        if (!scope.isActive || _state.value.status != EngineStatus.RUNNING || !isEngineActiveFlag) return
        clearHourlyWindowSafe()
        lastActivityMs = System.currentTimeMillis()
        performFullTaskListReload("IG Safety Cooldown complete -> refreshing pr.social/tasks...")
    }

    private suspend fun performTasksPausedBackoff() {
        tasksPausedBackoffLevel++
        val durationMs = when (tasksPausedBackoffLevel) {
            1 -> 10 * 60_000L
            2 -> 20 * 60_000L
            else -> 30 * 60_000L
        }
        val totalSec = (durationMs / 1000L).toInt()
        logMsg("PR Social paused new tasks (hit #$tasksPausedBackoffLevel) -> backing off ${totalSec / 60}m", isError = true)
        for (remSec in totalSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
            lastActivityMs = System.currentTimeMillis()
            val mins = remSec / 60
            val secs = remSec % 60
            updateStep("⏳ PR Social Cooldown: Resuming in ${mins}m ${secs}s")
            delay(1000L)
        }
        if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
        lastActivityMs = System.currentTimeMillis()
        performFullTaskListReload("Cooldown complete -> calmly reloading pr.social/tasks...")
    }

    private suspend fun handleAnotherTaskInProgressModal() {
        updateStep("State 1: Another task in progress -> closing modal ×...")
        logMsg("'You have another task in progress' detected -> closing × and tapping Continue")
        takenNextAttempts = 0
        tapElementViaJsCoords(
            webViewManager.mainWebView,
            PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS
        )
        val closeStartMs = System.currentTimeMillis()
        var retriedClose = false
        val closedCleanly = pollUntil(2500L, 200L) {
            lastActivityMs = System.currentTimeMillis()
            val modalVis = safeEvalJs(
                webViewManager.mainWebView,
                PrSocialJsScripts.IS_ANOTHER_TASK_MODAL_VISIBLE
            )
            if (modalVis == "closed") {
                true
            } else {
                val elapsed = System.currentTimeMillis() - closeStartMs
                if (!retriedClose && elapsed >= 1000L) {
                    retriedClose = true
                    val tappedRetry = tapElementViaJsCoords(
                        webViewManager.mainWebView,
                        PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS
                    )
                    if (!tappedRetry) {
                        safeEvalJs(
                            webViewManager.mainWebView,
                            PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK
                        )
                    }
                }
                false
            }
        }
        if (!closedCleanly) {
            safeEvalJs(
                webViewManager.mainWebView,
                PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK
            )
            pollUntil(800L, 200L) {
                safeEvalJs(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.IS_ANOTHER_TASK_MODAL_VISIBLE
                ) == "closed"
            }
        }
        lastActivityMs = System.currentTimeMillis()
        tapContinueButtonAndOpenModal()
    }

    private suspend fun autoCancelForbiddenTaskModal(rawUsername: String, label: String) {
        if (rawUsername.isNotBlank()) {
            markUsernameSkipped(rawUsername)
        }
        val tag = rawUsername.ifBlank { "task" }
        updateStep("Auto-canceling $label task ($tag)...")
        logMsg("[PR CANCEL] Detected $label modal ($tag) -> Cancel task")
        lastActivityMs = System.currentTimeMillis()

        val tappedCancel = tapElementViaJsCoords(
            webViewManager.mainWebView,
            PrSocialJsScripts.FIND_CANCEL_TASK_COORDS
        )
        if (tappedCancel) {
            delay(Random.nextLong(700L, 1001L))
            var confirmedYes = tapElementViaJsCoords(
                webViewManager.mainWebView,
                PrSocialJsScripts.FIND_CONFIRM_CANCEL_YES_COORDS
            )
            if (!confirmedYes) {
                safeEvalJs(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.CLICK_CANCEL_TASK_FALLBACK
                )
                delay(Random.nextLong(700L, 1001L))
                confirmedYes = tapElementViaJsCoords(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.FIND_CONFIRM_CANCEL_YES_COORDS
                )
            }
            if (!confirmedYes) {
                val jsYes = safeEvalJs(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.CLICK_CONFIRM_CANCEL_YES_FALLBACK
                )
                confirmedYes = jsYes == "clicked"
            }
            if (confirmedYes) {
                logMsg("[PR CANCEL] Confirmed 'Yes, cancel it' ($tag)")
                delay(Random.nextLong(850L, 1001L))
                val afterYes = inspectMain()
                if (afterYes != null && afterYes.modalState != "none") {
                    safeEvalJs(
                        webViewManager.mainWebView,
                        PrSocialJsScripts.CLICK_CONFIRM_CANCEL_YES_FALLBACK
                    )
                    delay(Random.nextLong(850L, 1001L))
                }
                lastActivityMs = System.currentTimeMillis()
                return
            }
        }

        // Pre-start modals (no Cancel task button) close cleanly via top-right ×
        tapElementViaJsCoords(
            webViewManager.mainWebView,
            PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS
        )
        delay(postClickDelayMs())
        val afterClose = inspectMain()
        if (afterClose != null && afterClose.modalState != "none") {
            safeEvalJs(
                webViewManager.mainWebView,
                PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK
            )
            delay(postClickDelayMs())
        }
        lastActivityMs = System.currentTimeMillis()
    }

    private suspend fun handleTaskInProgressBanner(): Boolean {
        updateStep("State 1: Found 'Task in progress' banner -> tapping Continue...")
        logMsg("Task in progress banner detected -> tapping Continue")
        return tapContinueButtonAndOpenModal()
    }

    private suspend fun tapContinueButtonAndOpenModal(): Boolean {
        lastActivityMs = System.currentTimeMillis()
        val prepared = pollUntil(2500L, 200L) {
            safeEvalJs(
                webViewManager.mainWebView,
                PrSocialJsScripts.PREPARE_CONTINUE_TASK_SCROLL
            ) == "ready"
        }
        if (!prepared) {
            delay(400L)
            return false
        }
        // Wait 150ms for scrollIntoView layout settle before reading fresh bounding rect
        delay(150L)
        val tappedNative = tapElementViaJsCoords(
            webViewManager.mainWebView,
            PrSocialJsScripts.MEASURE_CONTINUE_TASK_COORDS
        )
        if (!tappedNative) {
            safeEvalJs(
                webViewManager.mainWebView,
                PrSocialJsScripts.CLICK_CONTINUE_TASK_FALLBACK
            )
        }
        lastActivityMs = System.currentTimeMillis()
        delay(900L)

        var bannerModal = inspectMain()?.takeIf { it.modalState != "none" || it.isFollowsChecking }
        if (bannerModal == null) {
            safeEvalJs(
                webViewManager.mainWebView,
                PrSocialJsScripts.CLICK_CONTINUE_TASK_FALLBACK
            )
            pollUntil(2500L, 200L) {
                val snap = inspectMain()
                if (snap != null && (snap.modalState != "none" || snap.isFollowsChecking)) {
                    bannerModal = snap
                    true
                } else false
            }
        }

        val opened = bannerModal ?: return true
        if (opened.isFollowsChecking || opened.modalState == "follows_checking") {
            performFollowsBeingCheckedCooldown(hasOpenModal = opened.modalState == "follows_checking")
            return true
        }
        when (opened.modalState) {
            "another_in_progress" -> handleAnotherTaskInProgressModal()
            "start_ready", "all_taken" -> handleOpenModalState(opened)
            "in_progress" -> handleInProgressTask(opened, fromContinueBanner = true)
            "on_review" -> handleOnReviewState(opened)
        }
        return true
    }

    private suspend fun performFollowsBeingCheckedCooldown(hasOpenModal: Boolean) {
        logMsg("Your follows are being checked -> waiting 5 minutes before restart", isError = true)
        if (hasOpenModal) {
            updateStep("Closing check modal & starting 5m cooldown...")
            tapElementViaJsCoords(
                webViewManager.mainWebView,
                PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS
            )
            delay(postClickDelayMs())
            val checkAfterClose = inspectMain()
            if (checkAfterClose != null && checkAfterClose.modalState != "none") {
                safeEvalJs(
                    webViewManager.mainWebView,
                    PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK
                )
                delay(postClickDelayMs())
            }
        }

        val totalSec = 300
        for (remSec in totalSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
            lastActivityMs = System.currentTimeMillis()
            val mins = remSec / 60
            val secs = remSec % 60
            updateStep("⏳ Follows being checked — restarting in ${mins}m ${secs}s...")
            delay(1000L)
        }
        if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return

        skippedUsernames.clear()
        consecutiveTakenCount = 0
        takenNextAttempts = 0
        justCompletedTask = false
        webViewManager.activeLiveWebTab.value = 0
        webViewManager.clearViewerTab()
        updateStep("Cooldown complete -> restarting from Step 1...")
        logMsg("5m follow-check cooldown complete -> reloading pr.social/tasks")
        webViewManager.loadInMainTab(AppConfig.TASKS_URL)
        lastActivityMs = System.currentTimeMillis()
        delay(2500L)
    }

    private suspend fun performAllTakenCooldownAndReload() {
        val coolSec = Random.nextInt(20, 31)
        logMsg("4 consecutive 'All places are taken' -> resting ${coolSec}s before refresh")
        for (sec in coolSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
            lastActivityMs = System.currentTimeMillis()
            updateStep("Tasks taken -> resting ${sec}s before refresh...")
            delay(1000L)
        }
        if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
        performFullTaskListReload("Refreshing pr.social/tasks after ${coolSec}s calm rest...")
    }

    private suspend fun performHumanBurstRest() {
        completedBurstCount = 0
        val restSec = if (isFastMode()) Random.nextInt(8, 11) else Random.nextInt(13, 18) // 8s–10s Fast, 13s–17s Normal/Safe
        logMsg("5 tasks completed -> taking ${restSec}s Human Rest")
        val swipeAtSec = Random.nextInt(4, (restSec - 2).coerceAtLeast(5))
        for (sec in restSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
            lastActivityMs = System.currentTimeMillis()
            updateStep("Human Rest: ${sec}s (5 tasks done)...")
            if (sec == swipeAtSec) {
                webViewManager.performHumanSwipe(
                    webViewManager.mainWebView,
                    Random.nextInt(90, 175).toFloat()
                )
            }
            delay(1000L)
        }
        updateStep("Human Rest: 0s (5 tasks done)...")
        lastActivityMs = System.currentTimeMillis()
    }

    private suspend fun performExtendedSafeBreak() {
        sessionFollowsForCoffeeBreak = 0
        val breakSec = Random.nextInt(120, 181)
        logMsg("20 tasks completed -> taking ${breakSec / 60}m ${breakSec % 60}s Safe Break")
        for (sec in breakSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
            lastActivityMs = System.currentTimeMillis()
            val mins = sec / 60
            val remS = sec % 60
            updateStep("☕ Safe Break: ${mins}m ${remS}s (20 tasks done)")
            delay(1000L)
        }
        lastActivityMs = System.currentTimeMillis()
    }

    private fun buildInstagramFallbackUrl(info: MainPageInfo): String {
        val rawUrl = info.modalIgUrl.trim()
        if (rawUrl.startsWith("intent://", ignoreCase = true) || rawUrl.startsWith("instagram://", ignoreCase = true)) {
            return webViewManager.convertDeepLinkToInstagramHttps(rawUrl) ?: ""
        }
        if (rawUrl.contains("instagram.com", ignoreCase = true) || rawUrl.contains("instagr.am", ignoreCase = true)) {
            return if (rawUrl.startsWith("http", ignoreCase = true)) rawUrl else "https://$rawUrl"
        }
        val cleanUser = info.modalUsername.trim().removePrefix("@")
        if (cleanUser.isNotBlank()) {
            return "https://www.instagram.com/$cleanUser/"
        }
        return ""
    }

    private suspend fun tryAdvancePaginationNext(): Boolean {
        val raw = safeEvalJs(
            webViewManager.mainWebView,
            PrSocialJsScripts.FIND_PAGINATION_NEXT_COORDS
        ) ?: return false
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        if (!json.optBoolean("found", false)) return false
        if (json.optBoolean("scrolled", false) && isHumanTouchOn()) {
            webViewManager.performHumanSwipe(
                webViewManager.mainWebView,
                Random.nextInt(110, 180).toFloat()
            )
            val reRaw = safeEvalJs(
                webViewManager.mainWebView,
                PrSocialJsScripts.FIND_PAGINATION_NEXT_COORDS
            ) ?: raw
            val reJson = runCatching { JSONObject(reRaw) }.getOrNull() ?: json
            val rx = reJson.optDouble("x", 0.0).toFloat()
            val ry = reJson.optDouble("y", 0.0).toFloat()
            if (reJson.optBoolean("found", false) && rx > 0f && ry > 0f) {
                webViewManager.dispatchNativeTap(
                    webView = webViewManager.mainWebView,
                    cssX = rx,
                    cssY = ry,
                    innerWidth = reJson.optDouble("innerWidth", 0.0).toFloat(),
                    innerHeight = reJson.optDouble("innerHeight", 0.0).toFloat(),
                    elementWidth = reJson.optDouble("width", 0.0).toFloat(),
                    elementHeight = reJson.optDouble("height", 0.0).toFloat()
                )
            } else {
                return false
            }
        } else {
            val x = json.optDouble("x", 0.0).toFloat()
            val y = json.optDouble("y", 0.0).toFloat()
            if (x <= 0f || y <= 0f) return false
            webViewManager.dispatchNativeTap(
                webView = webViewManager.mainWebView,
                cssX = x,
                cssY = y,
                innerWidth = json.optDouble("innerWidth", 0.0).toFloat(),
                innerHeight = json.optDouble("innerHeight", 0.0).toFloat(),
                elementWidth = json.optDouble("width", 0.0).toFloat(),
                elementHeight = json.optDouble("height", 0.0).toFloat()
            )
        }
        updateStep("Loading next page of tasks (>)...")
        logMsg("Tapped pagination '>' -> loading next page")
        lastActivityMs = System.currentTimeMillis()
        delay(postClickDelayMs())
        return true
    }

    private suspend fun waitEmptyListReloadDelay(statusMessage: String, onlyNonFollow: Boolean) {
        val totalSec = 10
        logMsg(
            if (onlyNonFollow) "No Follow tasks (only Comment/Like or empty) — refreshing in ${totalSec}s..."
            else "0 Instagram Follow tasks left — refreshing in ${totalSec}s..."
        )
        for (remSec in totalSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING || !isEngineActiveFlag) return
            lastActivityMs = System.currentTimeMillis()
            updateStep(
                if (onlyNonFollow) "No Follow tasks (only Comment/Like or empty) — refreshing in ${remSec}s..."
                else "$statusMessage (${remSec}s)"
            )
            delay(1000L)
        }
        if (!scope.isActive || _state.value.status != EngineStatus.RUNNING || !isEngineActiveFlag) return
        performFullTaskListReload("Reloading pr.social/tasks...")
    }

    private suspend fun performFullTaskListReload(reason: String) {
        skippedUsernames.clear()
        wrongCategoryIndices.clear()
        categoryMissStreak = 0
        consecutiveTakenCount = 0
        takenNextAttempts = 0
        consecutiveStartNoProgressCount = 0
        consecutiveBlankOrNullMainCount = 0
        updateStep(reason)
        logMsg(reason)
        webViewManager.activeLiveWebTab.value = 0
        val currentUrl = webViewManager.mainPageUrl.value
        if (currentUrl.contains("/tasks", ignoreCase = true)) {
            webViewManager.reloadMainTab()
        } else {
            webViewManager.loadInMainTab(AppConfig.TASKS_URL)
        }
        lastActivityMs = System.currentTimeMillis()
        delay(2500L)
    }

    private suspend fun tapElementViaJsCoords(webView: WebView, jsFinderScript: String): Boolean {
        val raw = safeEvalJs(webView, jsFinderScript) ?: return false
        return try {
            val json = JSONObject(raw)
            if (!json.optBoolean("found", false)) return false
            val scrolled = json.optBoolean("scrolled", false)
            if (scrolled) {
                delay(if (isHumanTouchOn()) Random.nextLong(140L, 230L) else 150L)
            }
            val x = json.optDouble("x", 0.0).toFloat()
            val y = json.optDouble("y", 0.0).toFloat()
            val w = json.optDouble("width", 0.0).toFloat()
            val h = json.optDouble("height", 0.0).toFloat()
            val innerW = json.optDouble("innerWidth", 0.0).toFloat()
            val innerH = json.optDouble("innerHeight", 0.0).toFloat()
            if (x <= 0f || y <= 0f) return false
            webViewManager.dispatchNativeTap(
                webView = webView,
                cssX = x,
                cssY = y,
                innerWidth = innerW,
                innerHeight = innerH,
                elementWidth = w,
                elementHeight = h
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun waitForModalChange(prevUsername: String, timeoutMs: Long): MainPageInfo? {
        var result: MainPageInfo? = null
        pollUntil(timeoutMs, 200L) {
            val snap = inspectMain()
            if (snap != null && (snap.modalUsername != prevUsername || snap.modalState == "start_ready" || snap.modalState == "none")) {
                result = snap
                true
            } else false
        }
        return result
    }

    private suspend fun isMainDomBlank(): Boolean {
        val raw = safeEvalJs(
            webViewManager.mainWebView,
            """
            (function() {
                try {
                    var href = (window.location && window.location.href) ? String(window.location.href) : '';
                    if (!href || href === 'about:blank') return 'blank';
                    var body = document.body;
                    if (!body) return 'blank';
                    var rs = document.readyState || '';
                    var textLen = (body.innerText || '').trim().length;
                    var scrollH = body.scrollHeight || 0;
                    if (rs === 'complete' && textLen === 0 && scrollH < 120) return 'blank';
                    return 'ok';
                } catch (e) {
                    return 'ok';
                }
            })();
            """.trimIndent()
        )
        return raw == "blank"
    }

    private suspend fun inspectMain(): MainPageInfo? {
        val raw = safeEvalJs(webViewManager.mainWebView, PrSocialJsScripts.INSPECT_MAIN_PAGE)
            ?: return null
        return try {
            val j = JSONObject(raw)
            MainPageInfo(
                url = j.optString("url"),
                isLogin = j.optBoolean("isLogin"),
                isCaptcha = j.optBoolean("isCaptcha"),
                isTasksPaused = j.optBoolean("isTasksPaused", false),
                isFollowsChecking = j.optBoolean("isFollowsChecking", false),
                hasTaskInProgressBanner = j.optBoolean("hasTaskInProgressBanner", false),
                balance = j.optString("balance"),
                pendingBalance = j.optString("pendingBalance"),
                isOnTasks = j.optBoolean("isOnTasks"),
                isInstagramSelected = j.optBoolean("isInstagramSelected"),
                headerTaskCount = j.optInt("headerTaskCount", 0),
                taskCount = j.optInt("taskCount", 0),
                skippedNonFollowCount = j.optInt("skippedNonFollowCount", 0),
                isEndOfList = j.optBoolean("isEndOfList", false),
                modalState = j.optString("modalState", "none"),
                isForbiddenTask = j.optBoolean("isForbiddenTask", false),
                modalReward = j.optString("modalReward"),
                modalUsername = j.optString("modalUsername"),
                modalIgUrl = j.optString("modalIgUrl")
            )
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun inspectInstagram(): InstagramProfileInfo? {
        val raw = safeEvalJs(webViewManager.viewerWebView, PrSocialJsScripts.INSPECT_INSTAGRAM_PROFILE)
            ?: return null
        return try {
            val j = JSONObject(raw)
            InstagramProfileInfo(
                url = j.optString("url"),
                isLogin = j.optBoolean("isLogin"),
                isRateLimited = j.optBoolean("isRateLimited"),
                isUnavailable = j.optBoolean("isUnavailable"),
                followState = j.optString("followState", "loading")
            )
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun pollUntil(
        timeoutMs: Long,
        intervalMs: Long,
        predicate: suspend () -> Boolean
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (scope.isActive && System.currentTimeMillis() < deadline) {
            if (_state.value.status != EngineStatus.RUNNING) return false
            if (predicate()) return true
            delay(intervalMs)
        }
        return false
    }

    private fun triggerLoginPause(msg: String) {
        _state.value = _state.value.copy(
            status = EngineStatus.PAUSED_LOGIN,
            stepText = msg
        )
        logMsg(msg, isError = true)
    }

    private fun triggerAlertPause(msg: String) {
        _state.value = _state.value.copy(
            status = EngineStatus.PAUSED_CAPTCHA,
            stepText = msg
        )
        logMsg(msg, isError = true)
        alarmManager.startAlarm()
    }

    private fun updateStep(text: String) {
        _state.value = _state.value.copy(stepText = text)
    }

    private fun markUsernameSkipped(rawHandle: String) {
        val clean = rawHandle.trim().removePrefix("@").lowercase(Locale.US)
        if (clean.isBlank()) return
        skippedUsernames["@$clean"] = System.currentTimeMillis() + 120_000L
    }

    private fun pruneAndGetSkippedUsernames(): List<String> {
        val now = System.currentTimeMillis()
        val iter = skippedUsernames.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value <= now) {
                iter.remove()
            }
        }
        return skippedUsernames.keys.toList()
    }

    private fun markUsernameFollowed(rawHandle: String) {
        val clean = rawHandle.trim().removePrefix("@").lowercase(Locale.US)
        if (clean.isBlank() || clean == "instagram user") return
        recentFollowedUsernames["@$clean"] = System.currentTimeMillis() + 30 * 60_000L
    }

    private fun isRecentlyFollowed(rawHandle: String): Boolean {
        val clean = rawHandle.trim().removePrefix("@").lowercase(Locale.US)
        if (clean.isBlank() || clean == "instagram user") return false
        val exp = recentFollowedUsernames["@$clean"] ?: return false
        if (exp <= System.currentTimeMillis()) {
            recentFollowedUsernames.remove("@$clean")
            return false
        }
        return true
    }

    private fun isFastMode(): Boolean = currentSpeed() == AutomationSpeed.FAST

    private fun postClickDelayMs(): Long {
        if (isFastMode()) {
            return Random.nextLong(550L, 801L)
        }
        val base = when (currentSpeed()) {
            AutomationSpeed.FAST -> Random.nextLong(550L, 801L)
            AutomationSpeed.NORMAL -> Random.nextLong(1800L, 3201L)
            AutomationSpeed.SAFE -> Random.nextLong(2200L, 3801L)
        }
        val microPause = if (Random.nextFloat() < 0.10f) Random.nextLong(3500L, 5501L) else 0L
        return base + microPause
    }

    private fun allTakenRetryDelayMs(): Long {
        return if (isFastMode()) {
            Random.nextLong(550L, 801L)
        } else {
            Random.nextLong(2200L, 3401L)
        }
    }

    private fun parseUsdReward(raw: String): Double {
        return raw.replace("$", "").trim().toDoubleOrNull() ?: 0.0024
    }

    private data class MainPageInfo(
        val url: String,
        val isLogin: Boolean,
        val isCaptcha: Boolean,
        val isTasksPaused: Boolean,
        val isFollowsChecking: Boolean,
        val hasTaskInProgressBanner: Boolean,
        val balance: String,
        val pendingBalance: String = "",
        val isOnTasks: Boolean,
        val isInstagramSelected: Boolean,
        val headerTaskCount: Int,
        val taskCount: Int,
        val skippedNonFollowCount: Int,
        val isEndOfList: Boolean,
        val modalState: String,
        val isForbiddenTask: Boolean,
        val modalReward: String,
        val modalUsername: String,
        val modalIgUrl: String
    )

    private data class InstagramProfileInfo(
        val url: String,
        val isLogin: Boolean,
        val isRateLimited: Boolean,
        val isUnavailable: Boolean,
        val followState: String
    )
}
