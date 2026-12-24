package com.example.automation

import android.content.Context
import android.util.Log
import android.webkit.WebView
import com.example.alarm.CaptchaAlarmManager
import com.example.config.AppConfig
import com.example.stats.StatsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

data class TikTokUiState(
    val status: EngineStatus = EngineStatus.IDLE,
    val stepText: String = "Ready for TikTok automation",
    val currentTargetHandle: String = "",
    val remainingTimerMs: Long = 0L,
    val isNonStop: Boolean = false
)

class PrSocialTikTokEngine(
    private val context: Context,
    private val webViewManager: WebViewManager,
    private val alarmManager: CaptchaAlarmManager,
    private val scope: CoroutineScope
) {
    companion object {
        private val STRICT_TT_FOLLOW_REGEX = Regex("""\bfollow on tiktok\b""", RegexOption.IGNORE_CASE)
        private val FORBIDDEN_TT_TASK_REGEX = Regex("""\b(comment|custom comment|like|repost|коммент|лайк)\b""", RegexOption.IGNORE_CASE)
    }

    private val statsRepo = StatsRepository.getInstance(context)
    private val prefsRepo = AutomationPreferences.getInstance(context)

    private val _state = MutableStateFlow(TikTokUiState())
    val state: StateFlow<TikTokUiState> = _state.asStateFlow()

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
    private var tasksPausedBackoffLevel: Int = 0
    private val wrongCategoryIndices = mutableSetOf<Int>()
    private var categoryMissStreak: Int = 0

    fun isRunning(): Boolean = isEngineActiveFlag && loopJob?.isActive == true

    fun start() {
        if (loopJob?.isActive == true && isEngineActiveFlag) return
        skippedUsernames.clear()
        recentFollowedUsernames.clear()
        takenNextAttempts = 0
        consecutiveTakenCount = 0
        justCompletedTask = false
        completedBurstCount = 0
        tasksPausedBackoffLevel = 0
        wrongCategoryIndices.clear()
        categoryMissStreak = 0
        lastActivityMs = System.currentTimeMillis()
        isEngineActiveFlag = true
        _state.value = _state.value.copy(
            status = EngineStatus.RUNNING,
            stepText = "TT State 1: Loading pr.social/tasks..."
        )
        statsRepo.appendLog("[TT] TikTok automation started -> ${AppConfig.TASKS_URL}")

        loopJob = scope.launch {
            while (isActive && isEngineActiveFlag) {
                try {
                    runAutomationLoop()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    statsRepo.appendLog(
                        "[TT] Engine recovered: ${t.localizedMessage ?: t::class.java.simpleName}",
                        isError = true
                    )
                    lastActivityMs = System.currentTimeMillis()
                    delay(1500L)
                }
            }
        }
    }

    fun stopEngine(reason: String) {
        val cleanReason = reason.trim().ifBlank { "Stopped" }
        val timeLabel = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        isEngineActiveFlag = false
        loopJob?.cancel()
        loopJob = null
        recentFollowedUsernames.clear()
        takenNextAttempts = 0
        consecutiveTakenCount = 0
        justCompletedTask = false
        completedBurstCount = 0
        tasksPausedBackoffLevel = 0
        wrongCategoryIndices.clear()
        categoryMissStreak = 0
        webViewManager.clearTtViewerTab()
        _state.value = _state.value.copy(
            status = EngineStatus.IDLE,
            stepText = "TT Stopped ($timeLabel): $cleanReason",
            currentTargetHandle = ""
        )
        statsRepo.appendLog("[TT] Stopped ($timeLabel): $cleanReason")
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
            lastActivityMs = System.currentTimeMillis()
            _state.value = _state.value.copy(
                status = EngineStatus.RUNNING,
                stepText = "Resuming TikTok automation..."
            )
            statsRepo.appendLog("[TT] User resumed TikTok automation")
        } else {
            start()
        }
    }

    private suspend fun runAutomationLoop() {
        val currentMain = webViewManager.getTtMainCurrentUrl()
        if (!currentMain.contains("pr.social", ignoreCase = true)) {
            webViewManager.loadInTtMainTab(AppConfig.TASKS_URL)
            delay(2500L)
        }

        while (scope.isActive && isEngineActiveFlag) {
            try {
                if (_state.value.status == EngineStatus.PAUSED_CAPTCHA ||
                    _state.value.status == EngineStatus.PAUSED_LOGIN
                ) {
                    lastActivityMs = System.currentTimeMillis()
                    delay(1000L)
                    continue
                }

                if (System.currentTimeMillis() - lastActivityMs > AppConfig.TASK_WATCHDOG_MS) {
                    statsRepo.appendLog("[TT] Watchdog 45s recovery -> reloading pr.social/tasks", isError = true)
                    takenNextAttempts = 0
                    consecutiveTakenCount = 0
                    webViewManager.clearTtViewerTab()
                    webViewManager.loadInTtMainTab(AppConfig.TASKS_URL)
                    lastActivityMs = System.currentTimeMillis()
                    delay(3000L)
                    continue
                }

                var mainInfo = inspectMain()
                if (mainInfo == null) {
                    delay(450L)
                    continue
                }

                if (mainInfo.isCaptcha) {
                    triggerAlertPause("[TT] Captcha detected on pr.social! Solve in Automation -> TT tab.")
                    continue
                }

                if (mainInfo.isLogin) {
                    triggerLoginPause("[TT] Please log into pr.social in Automation -> TT tab")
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
                    statsRepo.updateSiteBalance(mainInfo.balance)
                }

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

                // STATE 1: Navigate to /tasks
                if (!mainInfo.isOnTasks) {
                    updateStep("TT State 1: Tapping bottom Tasks tab...")
                    val tappedNav = tapElementViaJsCoords(
                        webViewManager.ttMainWebView,
                        PrSocialJsScripts.FIND_TASKS_NAV_COORDS
                    )
                    lastActivityMs = System.currentTimeMillis()
                    var reached = if (tappedNav) {
                        pollUntil(1500L, 150L) { inspectMain()?.isOnTasks == true }
                    } else false
                    if (!reached && tappedNav) {
                        webViewManager.evaluateJs(
                            webViewManager.ttMainWebView,
                            PrSocialJsScripts.CLICK_TASKS_NAV_FALLBACK
                        )
                        reached = pollUntil(1200L, 150L) { inspectMain()?.isOnTasks == true }
                    }
                    if (!reached) {
                        webViewManager.loadInTtMainTab(AppConfig.TASKS_URL)
                        pollUntil(4000L, 250L) { inspectMain()?.isOnTasks == true }
                    }
                    delay(postClickDelayMs())
                    continue
                }

                if (mainInfo.hasTaskInProgressBanner) {
                    handleTaskInProgressBanner()
                    continue
                }

                // Select TikTok black square logo card inside horizontal strip
                if (!mainInfo.isTikTokSelected) {
                    selectAndVerifyTikTokCategory()
                    continue
                }
                wrongCategoryIndices.clear()
                categoryMissStreak = 0

                if (mainInfo.isEndOfList || mainInfo.taskCount == 0) {
                    if (!mainInfo.isEndOfList) {
                        updateStep("TT: Revealing task list (${mainInfo.headerTaskCount} listed)...")
                        webViewManager.performHumanSwipe(
                            webViewManager.ttMainWebView,
                            Random.nextInt(180, 290).toFloat()
                        )
                        delay(Random.nextLong(350L, 600L))
                        webViewManager.evaluateJs(webViewManager.ttMainWebView, PrSocialJsScripts.REVEAL_TASKS_LIST)
                        var foundAfterScroll: TtMainPageInfo? = null
                        pollUntil(3500L, 200L) {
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
                        if (tryAdvancePaginationNext()) continue
                        waitEmptyListReloadDelay(mainInfo.skippedNonFollowCount > 0)
                        continue
                    }
                }

                // STATE 2: Pick strictly Follow on TikTok row
                updateStep("TT State 2: Locating Follow on TikTok task...")
                val skippedJson = JSONArray(pruneAndGetSkippedUsernames()).toString()
                val scrollRaw = webViewManager.evaluateJs(
                    webViewManager.ttMainWebView,
                    PrSocialTikTokJsScripts.scrollToFirstTikTokFollowTaskScript(skippedJson)
                )
                val scrollJson = scrollRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (scrollJson?.optBoolean("found", false) != true) {
                    if (tryAdvancePaginationNext()) continue
                    if (scrollJson?.optBoolean("allSkipped", false) == true) {
                        performFullTaskListReload("[TT] All page tasks skipped -> refreshing...")
                        continue
                    }
                    waitEmptyListReloadDelay((scrollJson?.optInt("skippedNonFollowRows", 0) ?: 0) > 0)
                    continue
                }

                delay(if (prefsRepo.settings.value.humanTouchEnabled) Random.nextLong(150L, 250L) else 150L)
                val measureRaw = webViewManager.evaluateJs(
                    webViewManager.ttMainWebView,
                    PrSocialTikTokJsScripts.MEASURE_FIRST_TT_FOLLOW_TASK
                )
                val measureJson = measureRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (measureJson?.optBoolean("found", false) != true) {
                    delay(300L)
                    continue
                }

                val rowText = measureJson.optString("text", "")
                if (!STRICT_TT_FOLLOW_REGEX.containsMatchIn(rowText) ||
                    FORBIDDEN_TT_TASK_REGEX.containsMatchIn(rowText) ||
                    rowText.contains("comment", ignoreCase = true) ||
                    rowText.contains("like", ignoreCase = true) ||
                    rowText.contains("repost", ignoreCase = true)
                ) {
                    statsRepo.appendLog("[TT SKIP] Blocked non-Follow row: $rowText")
                    continue
                }

                val cx = measureJson.optDouble("x", 0.0).toFloat()
                val cy = measureJson.optDouble("y", 0.0).toFloat()
                if (cx > 0f && cy > 0f) {
                    webViewManager.dispatchNativeTap(
                        webView = webViewManager.ttMainWebView,
                        cssX = cx,
                        cssY = cy,
                        innerWidth = measureJson.optDouble("innerWidth", 0.0).toFloat(),
                        innerHeight = measureJson.optDouble("innerHeight", 0.0).toFloat(),
                        elementWidth = measureJson.optDouble("width", 0.0).toFloat(),
                        elementHeight = measureJson.optDouble("height", 0.0).toFloat()
                    )
                }
                Log.d("PrSocialTikTokEngine", "[TT] Tapped task: $rowText")
                lastActivityMs = System.currentTimeMillis()
                delay(postClickDelayMs())

                var modalInfo: TtMainPageInfo? = null
                var jsFallbackSent = false
                val waitStart = System.currentTimeMillis()
                pollUntil(3500L, 200L) {
                    val snap = inspectMain()
                    if (snap != null && snap.modalState != "none") {
                        modalInfo = snap
                        true
                    } else {
                        if (!jsFallbackSent && System.currentTimeMillis() - waitStart >= 450L) {
                            jsFallbackSent = true
                            webViewManager.evaluateJs(
                                webViewManager.ttMainWebView,
                                PrSocialTikTokJsScripts.CLICK_TT_FOLLOW_TASK_FALLBACK
                            )
                        }
                        false
                    }
                }

                val opened = modalInfo ?: continue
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
                throw e
            } catch (t: Throwable) {
                statsRepo.appendLog("[TT] Loop recovered: ${t.localizedMessage ?: "error"}", isError = true)
                delay(1500L)
            }
        }
    }

    private suspend fun selectAndVerifyTikTokCategory() {
        updateStep("TT State 1: Selecting TikTok category...")
        val excludedJson = JSONArray(wrongCategoryIndices.toList()).toString()
        val raw = webViewManager.evaluateJs(
            webViewManager.ttMainWebView,
            PrSocialTikTokJsScripts.findTikTokCategoryCoordsScript(excludedJson)
        )
        val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (json?.optBoolean("alreadySelected", false) == true) {
            wrongCategoryIndices.clear()
            categoryMissStreak = 0
            return
        }
        val found = json?.optBoolean("found", false) == true
        val matchedIndex = json?.optInt("matchedIndex", -1) ?: -1
        val score = json?.optInt("score", 0) ?: 0
        if (found) {
            if (json?.optBoolean("scrolled", false) == true) {
                delay(180L)
            }
            val x = json!!.optDouble("x", 0.0).toFloat()
            val y = json.optDouble("y", 0.0).toFloat()
            if (x > 0f && y > 0f) {
                webViewManager.dispatchNativeTap(
                    webView = webViewManager.ttMainWebView,
                    cssX = x,
                    cssY = y,
                    innerWidth = json.optDouble("innerWidth", 0.0).toFloat(),
                    innerHeight = json.optDouble("innerHeight", 0.0).toFloat(),
                    elementWidth = json.optDouble("width", 0.0).toFloat(),
                    elementHeight = json.optDouble("height", 0.0).toFloat()
                )
            }
            lastActivityMs = System.currentTimeMillis()
            val switched = pollUntil(3500L, 250L) { inspectMain()?.isTikTokSelected == true }
            if (switched) {
                statsRepo.appendLog("[TT] TikTok category selected (score=$score)")
                wrongCategoryIndices.clear()
                categoryMissStreak = 0
            } else {
                if (matchedIndex >= 0 && score < 70) {
                    wrongCategoryIndices.add(matchedIndex)
                } else {
                    categoryMissStreak++
                    if (categoryMissStreak >= 4) {
                        categoryMissStreak = 0
                        wrongCategoryIndices.clear()
                        performFullTaskListReload("[TT] Reloading pr.social/tasks to select TikTok tab...")
                        return
                    }
                }
                delay(400L)
            }
            return
        }
        categoryMissStreak++
        if (categoryMissStreak >= 4) {
            categoryMissStreak = 0
            wrongCategoryIndices.clear()
            performFullTaskListReload("[TT] Reloading pr.social/tasks to find TikTok tab...")
        } else {
            delay(1200L)
        }
    }

    private suspend fun handleOpenModalState(initialInfo: TtMainPageInfo) {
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
                    updateStep("TT State 3: All places taken -> Next ($takenNextAttempts/2)...")
                    delay(allTakenRetryDelayMs())
                    val prevUser = current.modalUsername
                    val clickedNext = tapElementViaJsCoords(
                        webViewManager.ttMainWebView,
                        PrSocialJsScripts.FIND_NEXT_TASK_BUTTON_COORDS
                    )
                    if (clickedNext) {
                        delay(allTakenRetryDelayMs())
                        val nextModal = waitForModalChange(prevUser, 4000L) ?: inspectMain()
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
                if (current.modalUsername.isNotBlank()) markUsernameSkipped(current.modalUsername)
                tapElementViaJsCoords(webViewManager.ttMainWebView, PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS)
                delay(postClickDelayMs())
                consecutiveTakenCount++
                if (consecutiveTakenCount >= 4) {
                    performAllTakenCooldownAndReload()
                }
                return
            }
            if (current.modalState == "start_ready") {
                if (justCompletedTask) {
                    if (isFastMode()) {
                        val preWait = Random.nextLong(1850L, 2200L)
                        updateStep("TT Fast: Next Start in ~2s (${current.modalUsername})...")
                        lastActivityMs = System.currentTimeMillis()
                        delay(preWait)
                    } else {
                        val preWait = Random.nextLong(4200L, 6000L)
                        updateStep("TT: Waiting before Start (${current.modalUsername})...")
                        delay(preWait)
                    }
                    justCompletedTask = false
                    if (_state.value.status != EngineStatus.RUNNING) return
                }

                updateStep("TT State 3: Tapping Start ${current.modalReward} (${current.modalUsername})...")
                webViewManager.clearTtViewerTab()
                tapElementViaJsCoords(
                    webViewManager.ttMainWebView,
                    PrSocialJsScripts.FIND_START_BUTTON_COORDS
                )
                delay(postClickDelayMs())

                var updated: TtMainPageInfo? = null
                pollUntil(3500L, 200L) {
                    val snap = inspectMain()
                    if (snap != null && (snap.modalState == "in_progress" || snap.modalState == "all_taken" || snap.modalState == "another_in_progress" || snap.modalState == "follows_checking" || snap.isFollowsChecking)) {
                        updated = snap
                        true
                    } else false
                }
                val afterStart = updated ?: return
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

    private suspend fun handleInProgressTask(info: TtMainPageInfo, fromContinueBanner: Boolean = false) {
        if (info.isForbiddenTask) {
            autoCancelForbiddenTaskModal(info.modalUsername, "in-progress non-Follow (Like/Comment)")
            return
        }
        takenNextAttempts = 0
        val handle = info.modalUsername.ifBlank { "TikTok user" }
        _state.value = _state.value.copy(currentTargetHandle = handle)
        lastActivityMs = System.currentTimeMillis()

        var profileActionResult = "ok"
        var pausedInState4 = false
        var switchedToViewer = false

        if (fromContinueBanner && isRecentlyFollowed(handle)) {
            updateStep("TT State 5: $handle already followed -> checking...")
            webViewManager.clearTtViewerTab()
        } else {
            try {
                // Only switch UI tab when user is currently viewing TikTok main tab (4)
                if (webViewManager.activeLiveWebTab.value == 4) {
                    webViewManager.activeLiveWebTab.value = 5
                    switchedToViewer = true
                }
                updateStep("TT State 3: Opening TikTok profile $handle...")

                // Wait up to 1.5s for auto-opened tiktok.com window
                var viewerStarted = pollUntil(1500L, 200L) {
                    val u = webViewManager.getTtViewerCurrentUrl()
                    u.isNotBlank() && u != "about:blank" && u.contains("tiktok.com", ignoreCase = true)
                }

                // If not auto-opened after 1.5s, tap www.tiktok.co... link card at 35%–40% from left edge
                if (!viewerStarted) {
                    val linkRaw = webViewManager.evaluateJs(
                        webViewManager.ttMainWebView,
                        PrSocialTikTokJsScripts.FIND_TT_PROFILE_LINK_COORDS
                    )
                    val linkJson = linkRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                    if (linkJson?.optBoolean("found", false) == true) {
                        if (linkJson.optBoolean("scrolled", false)) delay(150L)
                        val lx = linkJson.optDouble("x", 0.0).toFloat()
                        val ly = linkJson.optDouble("y", 0.0).toFloat()
                        if (lx > 0f && ly > 0f) {
                            webViewManager.dispatchNativeTap(
                                webView = webViewManager.ttMainWebView,
                                cssX = lx,
                                cssY = ly,
                                innerWidth = linkJson.optDouble("innerWidth", 0.0).toFloat(),
                                innerHeight = linkJson.optDouble("innerHeight", 0.0).toFloat(),
                                elementWidth = linkJson.optDouble("width", 0.0).toFloat(),
                                elementHeight = linkJson.optDouble("height", 0.0).toFloat()
                            )
                        }
                        viewerStarted = pollUntil(1500L, 200L) {
                            val u = webViewManager.getTtViewerCurrentUrl()
                            u.isNotBlank() && u != "about:blank" && u.contains("tiktok.com", ignoreCase = true)
                        }
                    }
                }

                // Guaranteed Fallback: parse @username from modal header and load directly
                if (!viewerStarted) {
                    val freshModal = if (info.modalTtUrl.isBlank() && !info.modalUsername.startsWith("@")) {
                        inspectMain() ?: info
                    } else info
                    val fallbackUrl = buildTikTokFallbackUrl(freshModal)
                    if (fallbackUrl.isNotBlank()) {
                        statsRepo.appendLog("[TT] Fallback loading $fallbackUrl directly")
                        webViewManager.loadInTtViewerTab(
                            fallbackUrl,
                            switchTabIfTtMode = (webViewManager.activeLiveWebTab.value == 4)
                        )
                        if (webViewManager.activeLiveWebTab.value == 5) switchedToViewer = true
                        delay(350L)
                    }
                }

                // STATE 4: Poll every 250ms (up to 8s) for profile load, dismissing app popups automatically
                var ttInfo: TikTokProfileInfo? = null
                pollUntil(8_000L, 250L) {
                    lastActivityMs = System.currentTimeMillis()
                    val snap = inspectTikTok()
                    if (snap != null && snap.popupType != "none") {
                        dismissTikTokPopupsIfPresent()
                        return@pollUntil false
                    }
                    if (snap != null && (snap.isLogin || snap.isRateLimited || snap.isUnavailable || snap.followState != "loading")) {
                        ttInfo = snap
                        true
                    } else false
                }

                // Double-check & dismiss any late-appearing popup before tapping Follow
                dismissTikTokPopupsIfPresent()

                val profile = ttInfo
                if (profile == null) {
                    statsRepo.appendLog("[TT WARN] Profile did not finish loading within 8s ($handle)", isError = true)
                    profileActionResult = "stalled"
                } else if (profile.isLogin) {
                    pausedInState4 = true
                    triggerLoginPause("Please log into TikTok via TT Login")
                    return
                } else if (profile.isRateLimited) {
                    pausedInState4 = true
                    triggerAlertPause("[TT] TikTok captcha / rate-limit detected! Solve in TikTok tab.")
                    return
                } else if (profile.isUnavailable) {
                    statsRepo.appendLog("[TT] Profile unavailable ($handle) -> canceling task")
                    profileActionResult = "unavailable"
                } else if (profile.followState == "following") {
                    markUsernameFollowed(handle)
                    statsRepo.appendLog("[TT] Already following $handle -> verifying")
                    delay(postClickDelayMs())
                } else if (profile.followState == "follow") {
                    dismissTikTokPopupsIfPresent()
                    updateStep("TT State 4: Tapping Follow on $handle...")
                    val tappedNative = tapElementViaJsCoords(
                        webViewManager.ttViewerWebView,
                        PrSocialTikTokJsScripts.FIND_TIKTOK_FOLLOW_COORDS
                    )
                    var confirmed = pollUntil(1500L, 200L) {
                        val s = inspectTikTok()
                        if (s != null && s.popupType != "none") {
                            dismissTikTokPopupsIfPresent()
                            return@pollUntil false
                        }
                        if (s != null && s.isRateLimited) {
                            triggerAlertPause("[TT] TikTok captcha / rate-limit detected!")
                            return@pollUntil true
                        }
                        s != null && s.followState == "following"
                    }
                    if (!confirmed && _state.value.status == EngineStatus.RUNNING) {
                        dismissTikTokPopupsIfPresent()
                        webViewManager.evaluateJs(
                            webViewManager.ttViewerWebView,
                            PrSocialTikTokJsScripts.FALLBACK_CLICK_TIKTOK_FOLLOW
                        )
                        confirmed = pollUntil(2200L, 200L) {
                            val s = inspectTikTok()
                            if (s != null && s.popupType != "none") {
                                dismissTikTokPopupsIfPresent()
                                return@pollUntil false
                            }
                            if (s != null && s.isRateLimited) {
                                triggerAlertPause("[TT] TikTok captcha / rate-limit detected!")
                                return@pollUntil true
                            }
                            s != null && s.followState == "following"
                        }
                    }
                    if (_state.value.status == EngineStatus.PAUSED_CAPTCHA) {
                        pausedInState4 = true
                        return
                    }
                    if (confirmed || tappedNative) markUsernameFollowed(handle)

                    val postFollowWaitMs = if (isFastMode()) {
                        Random.nextLong(3900L, 4250L)
                    } else {
                        maxOf(Random.nextLong(4800L, 6400L), prefsRepo.settings.value.speed.nextFollowDelayMs())
                    }
                    val dwellStart = System.currentTimeMillis()
                    updateStep("TT State 4: Dwelling ${String.format(Locale.US, "%.1fs", postFollowWaitMs / 1000.0)} on $handle...")
                    if (Random.nextFloat() < 0.35f) {
                        delay(Random.nextLong(700L, 1200L))
                        if (scope.isActive && _state.value.status == EngineStatus.RUNNING) {
                            webViewManager.performHumanSwipe(
                                webViewManager.ttViewerWebView,
                                Random.nextInt(100, 180).toFloat()
                            )
                        }
                    }
                    val remDwell = (postFollowWaitMs - (System.currentTimeMillis() - dwellStart)).coerceAtLeast(0L)
                    if (remDwell > 0L && scope.isActive && _state.value.status == EngineStatus.RUNNING) {
                        lastActivityMs = System.currentTimeMillis()
                        delay(remDwell)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                statsRepo.appendLog("[TT] State 4 error ($handle): ${t.localizedMessage ?: "error"}", isError = true)
                profileActionResult = "stalled"
            } finally {
                if (switchedToViewer && webViewManager.activeLiveWebTab.value == 5) {
                    webViewManager.activeLiveWebTab.value = 4
                }
            }
        }

        if (pausedInState4 || _state.value.status != EngineStatus.RUNNING) return

        // Return to ttMainWebView and clear ttViewerWebView cleanly
        webViewManager.clearTtViewerTab()
        lastActivityMs = System.currentTimeMillis()

        if (profileActionResult == "unavailable" || profileActionResult == "stalled") {
            if (handle.startsWith("@")) markUsernameSkipped(handle)
            if (profileActionResult == "unavailable") {
                autoCancelForbiddenTaskModal(handle, "unavailable TikTok profile")
            } else {
                tapElementViaJsCoords(webViewManager.ttMainWebView, PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS)
                delay(postClickDelayMs())
            }
            return
        }

        // Wait ~900ms before Check my follow
        delay(if (isFastMode()) Random.nextLong(850L, 1050L) else Random.nextLong(1400L, 2200L))

        // STATE 5: Tap Check my follow ONCE -> On review -> Next task ->
        updateStep("TT State 5: Tapping Check my follow...")
        var checkClicked = false
        pollUntil(5500L, 200L) {
            if (tapElementViaJsCoords(webViewManager.ttMainWebView, PrSocialJsScripts.FIND_CHECK_FOLLOW_COORDS)) {
                checkClicked = true
                true
            } else false
        }
        if (!checkClicked) {
            statsRepo.appendLog("[TT] Check my follow button not found", isError = true)
            return
        }

        var reviewInfo: TtMainPageInfo? = null
        var jsCheckFallbackSent = false
        val checkWaitStart = System.currentTimeMillis()
        pollUntil(6000L, 200L) {
            val snap = inspectMain()
            if (snap != null && (snap.modalState == "on_review" || snap.modalState == "none" || snap.modalState == "follows_checking" || snap.isFollowsChecking)) {
                reviewInfo = snap
                true
            } else {
                if (!jsCheckFallbackSent && System.currentTimeMillis() - checkWaitStart >= 1400L) {
                    jsCheckFallbackSent = true
                    webViewManager.evaluateJs(
                        webViewManager.ttMainWebView,
                        PrSocialTikTokJsScripts.CLICK_CHECK_FOLLOW_FALLBACK
                    )
                }
                false
            }
        }

        consecutiveTakenCount = 0
        tasksPausedBackoffLevel = 0
        justCompletedTask = true
        completedBurstCount++
        val rewardUsd = parseUsdReward(info.modalReward)
        val latestBalance = reviewInfo?.balance?.takeIf { it.isNotBlank() }
        statsRepo.recordTaskCompleted(rewardUsd, latestBalance, platform = "TT")
        statsRepo.appendLog("[TT] Follow verified ($handle) +$${String.format(Locale.US, "%.4f", rewardUsd)} [$completedBurstCount/5]")
        lastActivityMs = System.currentTimeMillis()

        if (reviewInfo?.isFollowsChecking == true || reviewInfo?.modalState == "follows_checking") {
            performFollowsBeingCheckedCooldown(hasOpenModal = reviewInfo?.modalState == "follows_checking")
            return
        }

        if (completedBurstCount >= 5) {
            performHumanBurstRest()
            if (_state.value.status != EngineStatus.RUNNING) return
        }

        if (reviewInfo?.modalState == "on_review") {
            handleOnReviewState(reviewInfo!!)
        }
    }

    private suspend fun handleOnReviewState(info: TtMainPageInfo) {
        updateStep("TT State 5: Tapping Next task →")
        tapElementViaJsCoords(
            webViewManager.ttMainWebView,
            PrSocialJsScripts.FIND_NEXT_TASK_BUTTON_COORDS
        )
        delay(postClickDelayMs())
        val nextModal = waitForModalChange(info.modalUsername, 4000L)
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

    private suspend fun autoCancelForbiddenTaskModal(rawUsername: String, label: String) {
        if (rawUsername.isNotBlank()) {
            markUsernameSkipped(rawUsername)
        }
        val tag = rawUsername.ifBlank { "task" }
        updateStep("TT: Auto-canceling $label ($tag)...")
        statsRepo.appendLog("[TT CANCEL] Detected $label modal ($tag) -> Cancel task")
        lastActivityMs = System.currentTimeMillis()

        val tappedCancel = tapElementViaJsCoords(
            webViewManager.ttMainWebView,
            PrSocialJsScripts.FIND_CANCEL_TASK_COORDS
        )
        if (tappedCancel) {
            delay(Random.nextLong(700L, 1001L))
            var confirmedYes = tapElementViaJsCoords(
                webViewManager.ttMainWebView,
                PrSocialJsScripts.FIND_CONFIRM_CANCEL_YES_COORDS
            )
            if (!confirmedYes) {
                webViewManager.evaluateJs(
                    webViewManager.ttMainWebView,
                    PrSocialJsScripts.CLICK_CANCEL_TASK_FALLBACK
                )
                delay(Random.nextLong(700L, 1001L))
                confirmedYes = tapElementViaJsCoords(
                    webViewManager.ttMainWebView,
                    PrSocialJsScripts.FIND_CONFIRM_CANCEL_YES_COORDS
                )
            }
            if (!confirmedYes) {
                val jsYes = webViewManager.evaluateJs(
                    webViewManager.ttMainWebView,
                    PrSocialJsScripts.CLICK_CONFIRM_CANCEL_YES_FALLBACK
                )
                confirmedYes = jsYes == "clicked"
            }
            if (confirmedYes) {
                statsRepo.appendLog("[TT CANCEL] Confirmed 'Yes, cancel it' ($tag)")
                delay(Random.nextLong(850L, 1001L))
                val afterYes = inspectMain()
                if (afterYes != null && afterYes.modalState != "none") {
                    webViewManager.evaluateJs(
                        webViewManager.ttMainWebView,
                        PrSocialJsScripts.CLICK_CONFIRM_CANCEL_YES_FALLBACK
                    )
                    delay(Random.nextLong(850L, 1001L))
                }
                lastActivityMs = System.currentTimeMillis()
                return
            }
        }

        // Fallback close × if pre-start modal had no Cancel task button
        tapElementViaJsCoords(webViewManager.ttMainWebView, PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS)
        delay(postClickDelayMs())
        val afterClose = inspectMain()
        if (afterClose != null && afterClose.modalState != "none") {
            webViewManager.evaluateJs(
                webViewManager.ttMainWebView,
                PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK
            )
            delay(postClickDelayMs())
        }
        lastActivityMs = System.currentTimeMillis()
    }

    private suspend fun handleAnotherTaskInProgressModal() {
        updateStep("TT: Another task in progress -> closing ×...")
        tapElementViaJsCoords(webViewManager.ttMainWebView, PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS)
        delay(700L)
        if (inspectMain()?.modalState == "another_in_progress") {
            webViewManager.evaluateJs(webViewManager.ttMainWebView, PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK)
            delay(600L)
        }
        tapContinueButtonAndOpenModal()
    }

    private suspend fun handleTaskInProgressBanner(): Boolean {
        updateStep("TT: Task in progress banner -> Continue...")
        return tapContinueButtonAndOpenModal()
    }

    private suspend fun tapContinueButtonAndOpenModal(): Boolean {
        val prepared = pollUntil(2500L, 200L) {
            webViewManager.evaluateJs(
                webViewManager.ttMainWebView,
                PrSocialJsScripts.PREPARE_CONTINUE_TASK_SCROLL
            ) == "ready"
        }
        if (!prepared) return false
        delay(150L)
        val tapped = tapElementViaJsCoords(
            webViewManager.ttMainWebView,
            PrSocialJsScripts.MEASURE_CONTINUE_TASK_COORDS
        )
        if (!tapped) {
            webViewManager.evaluateJs(
                webViewManager.ttMainWebView,
                PrSocialJsScripts.CLICK_CONTINUE_TASK_FALLBACK
            )
        }
        delay(900L)
        val opened = inspectMain() ?: return true
        when (opened.modalState) {
            "follows_checking" -> performFollowsBeingCheckedCooldown(hasOpenModal = true)
            "another_in_progress" -> handleAnotherTaskInProgressModal()
            "start_ready", "all_taken" -> handleOpenModalState(opened)
            "in_progress" -> handleInProgressTask(opened, fromContinueBanner = true)
            "on_review" -> handleOnReviewState(opened)
        }
        return true
    }

    private suspend fun tryAdvancePaginationNext(): Boolean {
        val raw = webViewManager.evaluateJs(
            webViewManager.ttMainWebView,
            PrSocialJsScripts.FIND_PAGINATION_NEXT_COORDS
        ) ?: return false
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        if (!json.optBoolean("found", false)) return false
        val x = json.optDouble("x", 0.0).toFloat()
        val y = json.optDouble("y", 0.0).toFloat()
        if (x <= 0f || y <= 0f) return false
        webViewManager.dispatchNativeTap(
            webView = webViewManager.ttMainWebView,
            cssX = x,
            cssY = y,
            innerWidth = json.optDouble("innerWidth", 0.0).toFloat(),
            innerHeight = json.optDouble("innerHeight", 0.0).toFloat(),
            elementWidth = json.optDouble("width", 0.0).toFloat(),
            elementHeight = json.optDouble("height", 0.0).toFloat()
        )
        updateStep("TT: Next page (>)...")
        lastActivityMs = System.currentTimeMillis()
        delay(postClickDelayMs())
        return true
    }

    private suspend fun waitEmptyListReloadDelay(onlyNonFollow: Boolean) {
        val totalSec = 10
        statsRepo.appendLog(
            if (onlyNonFollow) "[TT] Only Comment/Like/Repost tasks left — refreshing in ${totalSec}s..."
            else "[TT] 0 TikTok Follow tasks left — refreshing in ${totalSec}s..."
        )
        for (remSec in totalSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING || !isEngineActiveFlag) return
            lastActivityMs = System.currentTimeMillis()
            updateStep(
                if (onlyNonFollow) "TT: Only non-Follow tasks — refreshing in ${remSec}s..."
                else "TT: 0 Follow tasks — refreshing in ${remSec}s..."
            )
            delay(1000L)
        }
        if (!scope.isActive || _state.value.status != EngineStatus.RUNNING || !isEngineActiveFlag) return
        performFullTaskListReload("[TT] Reloading pr.social/tasks...")
    }

    private suspend fun performFullTaskListReload(reason: String) {
        skippedUsernames.clear()
        wrongCategoryIndices.clear()
        categoryMissStreak = 0
        consecutiveTakenCount = 0
        takenNextAttempts = 0
        updateStep(reason)
        statsRepo.appendLog(reason)
        val currentUrl = webViewManager.getTtMainCurrentUrl()
        if (currentUrl.contains("/tasks", ignoreCase = true)) {
            webViewManager.reloadTtMainTab()
        } else {
            webViewManager.loadInTtMainTab(AppConfig.TASKS_URL)
        }
        lastActivityMs = System.currentTimeMillis()
        delay(2500L)
    }

    private suspend fun performFollowsBeingCheckedCooldown(hasOpenModal: Boolean) {
        statsRepo.appendLog("[TT] Follows are being checked -> waiting 5m", isError = true)
        if (hasOpenModal) {
            tapElementViaJsCoords(webViewManager.ttMainWebView, PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS)
            delay(postClickDelayMs())
        }
        for (remSec in 300 downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
            lastActivityMs = System.currentTimeMillis()
            updateStep("TT: Checking follows — resuming in ${remSec / 60}m ${remSec % 60}s")
            delay(1000L)
        }
        performFullTaskListReload("[TT] 5m cooldown complete -> reloading...")
    }

    private suspend fun performAllTakenCooldownAndReload() {
        val coolSec = Random.nextInt(18, 28)
        for (sec in coolSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
            lastActivityMs = System.currentTimeMillis()
            updateStep("TT: Tasks taken — resting ${sec}s...")
            delay(1000L)
        }
        performFullTaskListReload("[TT] Refreshing after tasks taken rest...")
    }

    private suspend fun performHumanBurstRest() {
        completedBurstCount = 0
        val restSec = 15
        statsRepo.appendLog("[TT] 5 TikTok tasks done -> ${restSec}s rest")
        for (sec in restSec downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
            lastActivityMs = System.currentTimeMillis()
            updateStep("TT Rest: ${sec}s (5 tasks done)...")
            delay(1000L)
        }
        lastActivityMs = System.currentTimeMillis()
    }

    private suspend fun performTasksPausedBackoff() {
        tasksPausedBackoffLevel++
        val mins = when (tasksPausedBackoffLevel) {
            1 -> 10
            2 -> 20
            else -> 30
        }
        for (remSec in (mins * 60) downTo 1) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) return
            lastActivityMs = System.currentTimeMillis()
            updateStep("TT Paused: resuming in ${remSec / 60}m ${remSec % 60}s")
            delay(1000L)
        }
        performFullTaskListReload("[TT] Cooldown complete -> reloading...")
    }

    private fun buildTikTokFallbackUrl(info: TtMainPageInfo): String {
        val rawUrl = info.modalTtUrl.trim()
        val isDeepOrFakeHost = rawUrl.startsWith("intent://", ignoreCase = true) ||
            rawUrl.startsWith("tiktok://", ignoreCase = true) ||
            rawUrl.startsWith("snssdk", ignoreCase = true) ||
            rawUrl.startsWith("musically://", ignoreCase = true) ||
            rawUrl.startsWith("https://user/", ignoreCase = true) ||
            rawUrl.startsWith("http://user/", ignoreCase = true)
        if (isDeepOrFakeHost) {
            val decoded = webViewManager.convertDeepLinkToTikTokHttps(rawUrl)
            if (!decoded.isNullOrBlank()) return decoded
        } else if (rawUrl.contains("tiktok.com", ignoreCase = true)) {
            return if (rawUrl.startsWith("http", ignoreCase = true)) rawUrl else "https://$rawUrl"
        }
        val cleanUser = info.modalUsername.trim().removePrefix("@")
        if (cleanUser.isNotBlank()) {
            return "https://www.tiktok.com/@$cleanUser"
        }
        return ""
    }

    private suspend fun dismissTikTokPopupsIfPresent(): Boolean {
        var dismissedAny = false
        for (attempt in 0 until 2) {
            if (!scope.isActive || _state.value.status != EngineStatus.RUNNING) break
            val raw = webViewManager.evaluateJs(
                webViewManager.ttViewerWebView,
                PrSocialTikTokJsScripts.FIND_TIKTOK_POPUP_DISMISS_COORDS
            ) ?: break
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: break
            if (!json.optBoolean("found", false)) break
            val type = json.optString("type", "popup")
            val method = json.optString("method", "dismiss")
            val x = json.optDouble("x", 0.0).toFloat()
            val y = json.optDouble("y", 0.0).toFloat()
            if (x > 0f && y > 0f) {
                webViewManager.dispatchNativeTap(
                    webView = webViewManager.ttViewerWebView,
                    cssX = x,
                    cssY = y,
                    innerWidth = json.optDouble("innerWidth", 0.0).toFloat(),
                    innerHeight = json.optDouble("innerHeight", 0.0).toFloat(),
                    elementWidth = json.optDouble("width", 0.0).toFloat(),
                    elementHeight = json.optDouble("height", 0.0).toFloat()
                )
                dismissedAny = true
                lastActivityMs = System.currentTimeMillis()
                statsRepo.appendLog("[TT] Dismissed popup ($type -> $method)")
                delay(500L)
                val stillRaw = webViewManager.evaluateJs(
                    webViewManager.ttViewerWebView,
                    PrSocialTikTokJsScripts.FIND_TIKTOK_POPUP_DISMISS_COORDS
                )
                val stillJson = stillRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (stillJson?.optBoolean("found", false) == true &&
                    stillJson.optString("type") == type
                ) {
                    webViewManager.evaluateJs(
                        webViewManager.ttViewerWebView,
                        PrSocialTikTokJsScripts.CLICK_TIKTOK_POPUP_DISMISS_FALLBACK
                    )
                    delay(600L)
                } else {
                    delay(100L)
                }
            } else {
                break
            }
        }
        return dismissedAny
    }

    private suspend fun tapElementViaJsCoords(webView: WebView, jsFinderScript: String): Boolean {
        val raw = webViewManager.evaluateJs(webView, jsFinderScript) ?: return false
        return try {
            val json = JSONObject(raw)
            if (!json.optBoolean("found", false)) return false
            if (json.optBoolean("scrolled", false)) delay(150L)
            val x = json.optDouble("x", 0.0).toFloat()
            val y = json.optDouble("y", 0.0).toFloat()
            if (x <= 0f || y <= 0f) return false
            webViewManager.dispatchNativeTap(
                webView = webView,
                cssX = x,
                cssY = y,
                innerWidth = json.optDouble("innerWidth", 0.0).toFloat(),
                innerHeight = json.optDouble("innerHeight", 0.0).toFloat(),
                elementWidth = json.optDouble("width", 0.0).toFloat(),
                elementHeight = json.optDouble("height", 0.0).toFloat()
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun waitForModalChange(prevUsername: String, timeoutMs: Long): TtMainPageInfo? {
        var result: TtMainPageInfo? = null
        pollUntil(timeoutMs, 200L) {
            val snap = inspectMain()
            if (snap != null && (snap.modalUsername != prevUsername || snap.modalState == "start_ready" || snap.modalState == "none")) {
                result = snap
                true
            } else false
        }
        return result
    }

    private suspend fun inspectMain(): TtMainPageInfo? {
        val raw = webViewManager.evaluateJs(
            webViewManager.ttMainWebView,
            PrSocialTikTokJsScripts.INSPECT_TT_MAIN_PAGE
        ) ?: return null
        return try {
            val j = JSONObject(raw)
            TtMainPageInfo(
                url = j.optString("url"),
                isLogin = j.optBoolean("isLogin"),
                isCaptcha = j.optBoolean("isCaptcha"),
                isTasksPaused = j.optBoolean("isTasksPaused", false),
                isFollowsChecking = j.optBoolean("isFollowsChecking", false),
                hasTaskInProgressBanner = j.optBoolean("hasTaskInProgressBanner", false),
                balance = j.optString("balance"),
                isOnTasks = j.optBoolean("isOnTasks"),
                isTikTokSelected = j.optBoolean("isTikTokSelected"),
                headerTaskCount = j.optInt("headerTaskCount", 0),
                taskCount = j.optInt("taskCount", 0),
                skippedNonFollowCount = j.optInt("skippedNonFollowCount", 0),
                isEndOfList = j.optBoolean("isEndOfList", false),
                modalState = j.optString("modalState", "none"),
                isForbiddenTask = j.optBoolean("isForbiddenTask", false),
                modalReward = j.optString("modalReward"),
                modalUsername = j.optString("modalUsername"),
                modalTtUrl = j.optString("modalTtUrl")
            )
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun inspectTikTok(): TikTokProfileInfo? {
        val raw = webViewManager.evaluateJs(
            webViewManager.ttViewerWebView,
            PrSocialTikTokJsScripts.INSPECT_TIKTOK_PROFILE
        ) ?: return null
        return try {
            val j = JSONObject(raw)
            TikTokProfileInfo(
                url = j.optString("url"),
                isLogin = j.optBoolean("isLogin"),
                isRateLimited = j.optBoolean("isRateLimited"),
                isUnavailable = j.optBoolean("isUnavailable"),
                popupType = j.optString("popupType", "none"),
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
        _state.value = _state.value.copy(status = EngineStatus.PAUSED_LOGIN, stepText = msg)
        statsRepo.appendLog("[TT] $msg", isError = true)
    }

    private fun triggerAlertPause(msg: String) {
        _state.value = _state.value.copy(status = EngineStatus.PAUSED_CAPTCHA, stepText = msg)
        statsRepo.appendLog(msg, isError = true)
        alarmManager.startAlarm()
    }

    private fun updateStep(text: String) {
        _state.value = _state.value.copy(stepText = text)
    }

    private fun markUsernameSkipped(rawHandle: String) {
        val clean = rawHandle.trim().removePrefix("@").lowercase(Locale.US)
        if (clean.isNotBlank()) skippedUsernames["@$clean"] = System.currentTimeMillis() + 120_000L
    }

    private fun pruneAndGetSkippedUsernames(): List<String> {
        val now = System.currentTimeMillis()
        skippedUsernames.entries.removeAll { it.value <= now }
        return skippedUsernames.keys.toList()
    }

    private fun markUsernameFollowed(rawHandle: String) {
        val clean = rawHandle.trim().removePrefix("@").lowercase(Locale.US)
        if (clean.isNotBlank() && clean != "tiktok user") {
            recentFollowedUsernames["@$clean"] = System.currentTimeMillis() + 30 * 60_000L
        }
    }

    private fun isRecentlyFollowed(rawHandle: String): Boolean {
        val clean = rawHandle.trim().removePrefix("@").lowercase(Locale.US)
        if (clean.isBlank() || clean == "tiktok user") return false
        val exp = recentFollowedUsernames["@$clean"] ?: return false
        if (exp <= System.currentTimeMillis()) {
            recentFollowedUsernames.remove("@$clean")
            return false
        }
        return true
    }

    private fun isFastMode(): Boolean = prefsRepo.settings.value.speed == AutomationSpeed.FAST

    private fun postClickDelayMs(): Long {
        if (isFastMode()) return Random.nextLong(850L, 1200L)
        return when (prefsRepo.settings.value.speed) {
            AutomationSpeed.FAST -> Random.nextLong(850L, 1200L)
            AutomationSpeed.NORMAL -> Random.nextLong(1600L, 2600L)
            AutomationSpeed.SAFE -> Random.nextLong(2100L, 3400L)
        }
    }

    private fun allTakenRetryDelayMs(): Long =
        if (isFastMode()) Random.nextLong(850L, 1200L) else Random.nextLong(2000L, 3200L)

    private fun parseUsdReward(raw: String): Double =
        raw.replace("$", "").trim().toDoubleOrNull() ?: 0.0021

    private data class TtMainPageInfo(
        val url: String,
        val isLogin: Boolean,
        val isCaptcha: Boolean,
        val isTasksPaused: Boolean,
        val isFollowsChecking: Boolean,
        val hasTaskInProgressBanner: Boolean,
        val balance: String,
        val isOnTasks: Boolean,
        val isTikTokSelected: Boolean,
        val headerTaskCount: Int,
        val taskCount: Int,
        val skippedNonFollowCount: Int,
        val isEndOfList: Boolean,
        val modalState: String,
        val isForbiddenTask: Boolean,
        val modalReward: String,
        val modalUsername: String,
        val modalTtUrl: String
    )

    private data class TikTokProfileInfo(
        val url: String,
        val isLogin: Boolean,
        val isRateLimited: Boolean,
        val isUnavailable: Boolean,
        val popupType: String = "none",
        val followState: String
    )
}
