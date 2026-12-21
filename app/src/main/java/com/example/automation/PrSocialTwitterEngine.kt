package com.example.automation

import android.content.Context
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
import java.util.Locale
import kotlin.random.Random

data class TwitterEngineUiState(
    val status: EngineStatus = EngineStatus.IDLE,
    val stepText: String = "Idle",
    val currentTargetHandle: String = "",
    val completedSessionCount: Int = 0
)

class PrSocialTwitterEngine(
    private val context: Context,
    private val webViewManager: WebViewManager,
    private val alarmManager: CaptchaAlarmManager,
    private val scope: CoroutineScope
) {
    private val statsRepo = StatsRepository.getInstance(context)
    private val prefsRepo = AutomationPreferences.getInstance(context)

    private val _state = MutableStateFlow(TwitterEngineUiState())
    val state: StateFlow<TwitterEngineUiState> = _state.asStateFlow()

    private var workerJob: Job? = null
    private val wrongCategoryIndices = mutableSetOf<Int>()
    private val skippedHandles = mutableSetOf<String>()
    private var takenNextAttempts = 0
    private var burstCount = 0
    private var sessionFollows = 0
    private var justCompletedTask = false
    private var tasksPausedBackoffLevel = 0
    private var lastActivityMs = 0L

    fun isRunning(): Boolean = _state.value.status == EngineStatus.RUNNING ||
        _state.value.status == EngineStatus.PAUSED_CAPTCHA

    fun start() {
        if (workerJob?.isActive == true && _state.value.status == EngineStatus.RUNNING) return
        wrongCategoryIndices.clear()
        skippedHandles.clear()
        takenNextAttempts = 0
        burstCount = 0
        sessionFollows = 0
        justCompletedTask = false
        tasksPausedBackoffLevel = 0
        lastActivityMs = System.currentTimeMillis()
        _state.value = _state.value.copy(
            status = EngineStatus.RUNNING,
            stepText = "X: Opening PR Social tasks..."
        )
        statsRepo.appendLog("[X] Parallel Twitter (X) engine started")
        workerJob?.cancel()
        workerJob = scope.launch { runLoop() }
    }

    fun stopEngine(reason: String = "Stopped") {
        workerJob?.cancel()
        workerJob = null
        webViewManager.clearTwViewerTab()
        _state.value = _state.value.copy(
            status = EngineStatus.IDLE,
            stepText = reason,
            currentTargetHandle = ""
        )
    }

    fun resumeAfterUserAction() {
        if (_state.value.status == EngineStatus.IDLE) return
        alarmManager.stopAlarm()
        _state.value = _state.value.copy(
            status = EngineStatus.RUNNING,
            stepText = "X: Resuming automation..."
        )
        if (workerJob?.isActive != true) {
            workerJob = scope.launch { runLoop() }
        }
    }

    private fun updateStep(text: String) {
        _state.value = _state.value.copy(stepText = text)
    }

    private fun isFastMode(): Boolean = prefsRepo.settings.value.speed == AutomationSpeed.FAST

    private fun clickDelayMs(): Long = prefsRepo.settings.value.speed.nextClickDelayMs()

    private suspend fun runLoop() {
        try {
            val currentUrl = webViewManager.twMainPageUrl.value
            if (!currentUrl.contains("pr.social/tasks", ignoreCase = true)) {
                webViewManager.loadInTwMainTab(AppConfig.TASKS_URL)
                delay(2200L)
            }
            while (scope.isActive && _state.value.status != EngineStatus.IDLE) {
                if (_state.value.status == EngineStatus.PAUSED_CAPTCHA) {
                    delay(1000L)
                    continue
                }

                // Shared hourly safety limit + Smart Safety Cooldown
                val baseWaitMs = prefsRepo.getHourlyCooldownWaitMs()
                if (baseWaitMs > 0L) {
                    val smartOn = prefsRepo.settings.value.smartIgCooldownEnabled
                    val extraMs = if (smartOn) Random.nextLong(120_000L, 300_001L) else 0L
                    val totalMs = baseWaitMs + extraMs
                    statsRepo.appendLog("[X] Hourly limit reached -> cooling down ${totalMs / 60_000L}m")
                    cooldownWithCountdown("X: Safety Cooldown", totalMs)
                    continue
                }

                if (System.currentTimeMillis() - lastActivityMs > AppConfig.TASK_WATCHDOG_MS * 2) {
                    lastActivityMs = System.currentTimeMillis()
                    webViewManager.clearTwViewerTab()
                    webViewManager.loadInTwMainTab(AppConfig.TASKS_URL)
                    delay(2000L)
                    continue
                }

                val snap = inspectMain()
                if (snap == null) {
                    delay(900L)
                    continue
                }
                if (snap.balanceText.isNotBlank()) {
                    statsRepo.updateSiteBalance(snap.balanceText)
                }

                if (snap.isCaptcha) {
                    triggerPause("X: Captcha detected on PR Social! Solve it to continue.")
                    continue
                }
                if (snap.isLoggedOut) {
                    triggerPause("X: Please log into PR Social in Live Web -> PR (X).")
                    continue
                }
                if (snap.isCheckingPaused) {
                    statsRepo.appendLog("[X] Follows are being checked -> waiting 5m")
                    cooldownWithCountdown("X: Follows Checking Wait", 5 * 60_000L)
                    continue
                }
                if (snap.isTasksPaused) {
                    val mins = (5L shl tasksPausedBackoffLevel.coerceAtMost(2))
                    tasksPausedBackoffLevel++
                    statsRepo.appendLog("[X] Tasks paused -> backing off ${mins}m")
                    cooldownWithCountdown("X: Tasks Paused", mins * 60_000L)
                    continue
                }

                if (!snap.isOnTasks) {
                    updateStep("X: Navigating to tasks...")
                    webViewManager.loadInTwMainTab(AppConfig.TASKS_URL)
                    delay(2000L)
                    continue
                }

                if (snap.hasModal) {
                    handleOpenModal(snap)
                    continue
                }

                if (snap.hasTaskInProgressBanner) {
                    updateStep("X: Opening Continue banner...")
                    webViewManager.evaluateJs(
                        webViewManager.twMainWebView,
                        PrSocialJsScripts.scrollToTopForContinueScript(onlyIfBannerPresent = true)
                    )
                    delay(350L)
                    val tapped = tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_CONTINUE_TASK_COORDS)
                    if (!tapped) {
                        webViewManager.evaluateJs(webViewManager.twMainWebView, PrSocialJsScripts.CLICK_CONTINUE_TASK_FALLBACK)
                    }
                    delay(clickDelayMs())
                    continue
                }

                if (!snap.isTwitterSelected) {
                    updateStep("X: Selecting X (Twitter) category logo...")
                    val wrongJson = JSONArray(wrongCategoryIndices.toList()).toString()
                    val coords = evalJson(
                        webViewManager.twMainWebView,
                        PrSocialTwitterJsScripts.findTwitterCategoryCoordsScript(wrongJson)
                    )
                    if (coords != null && coords.optBoolean("found", false)) {
                        val matchedIdx = coords.optInt("matchedIndex", -1)
                        val tapped = tapJsonCoords(webViewManager.twMainWebView, coords)
                        if (!tapped) {
                            webViewManager.evaluateJs(
                                webViewManager.twMainWebView,
                                PrSocialTwitterJsScripts.CLICK_TWITTER_CATEGORY_FALLBACK
                            )
                        }
                        delay(1200L)
                        val after = inspectMain()
                        if (after != null && !after.isTwitterSelected && matchedIdx >= 0) {
                            wrongCategoryIndices.add(matchedIdx)
                        }
                    } else {
                        wrongCategoryIndices.clear()
                        updateStep("X: Waiting for X category card...")
                        delay(1800L)
                    }
                    continue
                }

                // We are on X (Twitter) tab -> scan strictly for "Follow on X/Twitter"
                if (!snap.hasFollowRows) {
                    updateStep("X: No follow tasks -> checking next page...")
                    val paged = tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_PAGINATION_NEXT_COORDS)
                    if (paged) {
                        delay(1500L)
                    } else {
                        updateStep("X: Waiting 45s for new X tasks...")
                        statsRepo.appendLog("[X] No X follow tasks available; reloading in 45s")
                        cooldownWithCountdown("X: Waiting for Tasks", AppConfig.EMPTY_TASK_RELOAD_DELAY_MS)
                        skippedHandles.clear()
                        webViewManager.loadInTwMainTab(AppConfig.TASKS_URL)
                        delay(2000L)
                    }
                    continue
                }

                updateStep("X: Tapping Follow on X/Twitter row...")
                val skipJson = JSONArray(skippedHandles.toList()).toString()
                val scrollRes = evalJson(
                    webViewManager.twMainWebView,
                    PrSocialTwitterJsScripts.scrollToFirstTwitterFollowTaskScript(skipJson)
                )
                if (scrollRes == null || !scrollRes.optBoolean("found", false)) {
                    skippedHandles.clear()
                    delay(1200L)
                    continue
                }
                delay(350L)
                val tappedRow = tapViaJs(
                    webViewManager.twMainWebView,
                    PrSocialTwitterJsScripts.MEASURE_FIRST_TWITTER_FOLLOW_TASK
                )
                if (!tappedRow) {
                    webViewManager.evaluateJs(
                        webViewManager.twMainWebView,
                        PrSocialTwitterJsScripts.CLICK_FIRST_TWITTER_FOLLOW_TASK_FALLBACK
                    )
                }
                lastActivityMs = System.currentTimeMillis()
                delay(clickDelayMs())
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            statsRepo.appendLog("[X] Engine recovered: ${t.localizedMessage ?: "error"}", isError = true)
            _state.value = _state.value.copy(status = EngineStatus.IDLE, stepText = "X: Stopped (error)")
        }
    }

    private suspend fun handleOpenModal(info: TwitterMainInfo) {
        when (info.modalType) {
            "another_task" -> {
                updateStep("X: Closing 'another task' modal...")
                val closed = tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS)
                if (!closed) {
                    webViewManager.evaluateJs(webViewManager.twMainWebView, PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK)
                }
                delay(900L)
                webViewManager.evaluateJs(
                    webViewManager.twMainWebView,
                    PrSocialJsScripts.scrollToTopForContinueScript(onlyIfBannerPresent = false)
                )
                delay(400L)
                val cont = tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_CONTINUE_TASK_COORDS)
                if (!cont) {
                    webViewManager.evaluateJs(webViewManager.twMainWebView, PrSocialJsScripts.CLICK_CONTINUE_TASK_FALLBACK)
                }
                delay(clickDelayMs())
            }
            "all_places_taken" -> {
                if (takenNextAttempts < 2) {
                    takenNextAttempts++
                    updateStep("X: All places taken -> Next task ($takenNextAttempts/2)...")
                    tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_NEXT_TASK_BUTTON_COORDS)
                    delay(clickDelayMs())
                } else {
                    takenNextAttempts = 0
                    updateStep("X: Closing unavailable task modal...")
                    val closed = tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS)
                    if (!closed) {
                        webViewManager.evaluateJs(webViewManager.twMainWebView, PrSocialJsScripts.CLICK_MODAL_CLOSE_FALLBACK)
                    }
                    if (info.taskHandle.isNotBlank()) skippedHandles.add(info.taskHandle.lowercase())
                    delay(900L)
                }
            }
            "start" -> {
                if (justCompletedTask) {
                    updateStep("X: Waiting 2s before Start...")
                    delay(2000L)
                    justCompletedTask = false
                }
                updateStep("X: Tapping Start (${info.taskHandle})...")
                webViewManager.clearTwViewerTab()
                val tappedStart = tapViaJs(
                    webViewManager.twMainWebView,
                    PrSocialTwitterJsScripts.FIND_TWITTER_START_BUTTON_COORDS
                )
                if (!tappedStart) {
                    webViewManager.evaluateJs(
                        webViewManager.twMainWebView,
                        PrSocialTwitterJsScripts.CLICK_TWITTER_START_BUTTON_FALLBACK
                    )
                }
                delay(700L)
                // Verify modal progressed out of Start; if still on Start, trigger JS click fallback
                val stillStart = inspectMain()?.modalType == "start"
                if (stillStart) {
                    webViewManager.evaluateJs(
                        webViewManager.twMainWebView,
                        PrSocialTwitterJsScripts.CLICK_TWITTER_START_BUTTON_FALLBACK
                    )
                }
                lastActivityMs = System.currentTimeMillis()
                delay(clickDelayMs())
            }
            "in_progress" -> {
                takenNextAttempts = 0
                handleInProgressTwitterTask(info)
            }
            "review" -> {
                updateStep("X: On review -> tapping Next task...")
                tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_NEXT_TASK_BUTTON_COORDS)
                delay(clickDelayMs())
            }
            else -> delay(600L)
        }
    }

    private suspend fun handleInProgressTwitterTask(info: TwitterMainInfo) {
        val handle = info.taskHandle.ifBlank { "X user" }
        _state.value = _state.value.copy(currentTargetHandle = handle)
        lastActivityMs = System.currentTimeMillis()
        updateStep("X: Opening profile $handle...")

        // Give auto-popup 2s; else tap x.com/... link inside modal or load fallback directly
        var started = pollUntil(2000L, 250L) {
            val u = webViewManager.getTwViewerCurrentUrl()
            u.contains("x.com", true) || u.contains("twitter.com", true)
        }
        if (!started) {
            val tappedLink = tapViaJs(
                webViewManager.twMainWebView,
                PrSocialTwitterJsScripts.FIND_X_PROFILE_LINK_COORDS
            )
            if (tappedLink) {
                started = pollUntil(2500L, 250L) {
                    val u = webViewManager.getTwViewerCurrentUrl()
                    u.contains("x.com", true) || u.contains("twitter.com", true)
                }
            }
        }
        if (!started && info.profileUrl.isNotBlank()) {
            val normalizedUrl = info.profileUrl.let { u ->
                when {
                    u.startsWith("http://", true) || u.startsWith("https://", true) -> u
                    u.startsWith("@") -> "https://x.com/${u.removePrefix("@")}"
                    else -> "https://x.com/${u.trimStart('/')}"
                }
            }
            webViewManager.loadInTwViewerTab(normalizedUrl)
            delay(800L)
        } else if (!started && info.taskHandle.isNotBlank()) {
            webViewManager.loadInTwViewerTab("https://x.com/${info.taskHandle.removePrefix("@")}")
            delay(800L)
        }

        // Wait up to 12s for X profile to render Follow button or state
        var profileSnap: JSONObject? = null
        pollUntil(12_000L, 300L) {
            val s = evalJson(webViewManager.twViewerWebView, PrSocialTwitterJsScripts.INSPECT_X_PROFILE)
            if (s != null) {
                val fs = s.optString("followState", "loading")
                if (s.optBoolean("isLogin") || s.optBoolean("isUnavailable") || s.optBoolean("isRateLimited") || fs != "loading") {
                    profileSnap = s
                    return@pollUntil true
                }
            }
            false
        }

        val p = profileSnap
        if (p == null) {
            statsRepo.appendLog("[X] Profile timed out ($handle) -> skipping", isError = true)
            cancelStalledTask(handle)
            return
        }
        if (p.optBoolean("isLogin")) {
            triggerPause("X: Please log into X (Twitter) using the X Login button in Live Web.")
            return
        }
        if (p.optBoolean("isRateLimited")) {
            triggerPause("X: Follow limit or error detected on X! Check your X account.")
            return
        }
        if (p.optBoolean("isUnavailable")) {
            statsRepo.appendLog("[X] Account unavailable ($handle) -> skipping")
            cancelStalledTask(handle)
            return
        }

        val followState = p.optString("followState", "loading")
        if (followState == "follow") {
            updateStep("X: Tapping Follow on $handle...")
            val tapped = tapJsonCoords(webViewManager.twViewerWebView, p)
            var confirmed = pollUntil(2000L, 250L) {
                val check = evalJson(webViewManager.twViewerWebView, PrSocialTwitterJsScripts.INSPECT_X_PROFILE)
                check?.optString("followState") == "following"
            }
            if (!confirmed) {
                if (!tapped) {
                    webViewManager.evaluateJs(
                        webViewManager.twViewerWebView,
                        PrSocialTwitterJsScripts.FALLBACK_CLICK_X_FOLLOW
                    )
                }
                confirmed = pollUntil(2500L, 250L) {
                    val check = evalJson(webViewManager.twViewerWebView, PrSocialTwitterJsScripts.INSPECT_X_PROFILE)
                    check?.optString("followState") == "following"
                }
            }
            val waitMs = if (isFastMode()) {
                Random.nextLong(3900L, 4301L)
            } else {
                prefsRepo.settings.value.speed.nextFollowDelayMs()
            }
            updateStep("X: Waiting ${String.format(Locale.US, "%.1fs", waitMs / 1000.0)} on $handle...")
            statsRepo.appendLog(
                if (confirmed) "[X] Followed $handle -> waiting ${waitMs}ms"
                else "[X] Follow tapped on $handle -> waiting ${waitMs}ms"
            )
            delay(waitMs)
        } else {
            statsRepo.appendLog("[X] Already following $handle -> checking follow")
            delay(clickDelayMs())
        }

        // Return & hide X viewer dynamically, bringing twMainWebView squarely to front
        webViewManager.clearTwViewerTab()
        webViewManager.syncActiveTabPresentation()
        delay(if (isFastMode()) 950L else 1500L)

        updateStep("X: Tapping Check my follow...")
        var checked = pollUntil(4500L, 250L) {
            tapViaJs(webViewManager.twMainWebView, PrSocialTwitterJsScripts.FIND_CHECK_FOLLOW_SAFE_COORDS)
        }
        if (checked) {
            delay(600L)
            // If transient "Task started" toast intercepted the tap and modal is still in_progress, use JS click fallback
            if (inspectMain()?.modalType == "in_progress") {
                webViewManager.evaluateJs(
                    webViewManager.twMainWebView,
                    PrSocialTwitterJsScripts.CLICK_CHECK_FOLLOW_FALLBACK
                )
            }
        } else {
            val fallbackRes = webViewManager.evaluateJs(
                webViewManager.twMainWebView,
                PrSocialTwitterJsScripts.CLICK_CHECK_FOLLOW_FALLBACK
            )
            checked = fallbackRes == "clicked"
        }
        if (!checked) {
            statsRepo.appendLog("[X] Check my follow button not found", isError = true)
            return
        }
        delay(clickDelayMs())

        val afterCheck = inspectMain()
        if (afterCheck?.balanceText?.isNotBlank() == true) {
            statsRepo.updateSiteBalance(afterCheck.balanceText)
        }

        tasksPausedBackoffLevel = 0
        justCompletedTask = true
        burstCount++
        sessionFollows++
        _state.value = _state.value.copy(
            completedSessionCount = _state.value.completedSessionCount + 1
        )
        statsRepo.recordTaskCompleted(
            rewardUsd = info.taskReward,
            updatedSiteBalance = afterCheck?.balanceText?.takeIf { it.isNotBlank() },
            platform = "X"
        )
        prefsRepo.recordFollowCompleted()
        statsRepo.appendLog("[X] Task verified ($handle) +$${String.format(Locale.US, "%.4f", info.taskReward)}")
        lastActivityMs = System.currentTimeMillis()

        if (afterCheck?.isCheckingPaused == true) {
            cooldownWithCountdown("X: Follows Checking Wait", 5 * 60_000L)
            return
        }
        if (!isFastMode() && sessionFollows >= 20) {
            sessionFollows = 0
            burstCount = 0
            cooldownWithCountdown("X: Safety Break", Random.nextLong(120_000L, 180_001L))
        } else if (burstCount >= 5) {
            burstCount = 0
            cooldownWithCountdown("X: Burst Rest", 15_000L)
        }

        val reviewSnap = inspectMain()
        if (reviewSnap?.modalType == "review") {
            tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_NEXT_TASK_BUTTON_COORDS)
            delay(clickDelayMs())
        }
    }

    private suspend fun cancelStalledTask(handle: String) {
        webViewManager.clearTwViewerTab()
        tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_CANCEL_OR_BROKEN_COORDS)
        delay(900L)
        tapViaJs(webViewManager.twMainWebView, PrSocialJsScripts.FIND_MODAL_CLOSE_COORDS)
        if (handle.startsWith("@")) skippedHandles.add(handle.lowercase())
        delay(900L)
    }

    private suspend fun cooldownWithCountdown(label: String, totalMs: Long) {
        var remaining = totalMs
        while (remaining > 0L && scope.isActive && _state.value.status == EngineStatus.RUNNING) {
            val sec = remaining / 1000L
            updateStep(String.format(Locale.US, "%s (%02d:%02d)", label, sec / 60L, sec % 60L))
            val step = minOf(1000L, remaining)
            delay(step)
            remaining -= step
            lastActivityMs = System.currentTimeMillis()
        }
    }

    private fun triggerPause(reason: String) {
        _state.value = _state.value.copy(
            status = EngineStatus.PAUSED_CAPTCHA,
            stepText = reason
        )
        statsRepo.appendLog("[X] PAUSED: $reason", isError = true)
        alarmManager.startAlarm()
    }

    private suspend fun pollUntil(timeoutMs: Long, intervalMs: Long, predicate: suspend () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end && scope.isActive && _state.value.status == EngineStatus.RUNNING) {
            if (predicate()) return true
            delay(intervalMs)
        }
        return false
    }

    private suspend fun evalJson(webView: WebView, script: String): JSONObject? {
        val raw = webViewManager.evaluateJs(webView, script) ?: return null
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun tapViaJs(webView: WebView, script: String): Boolean {
        val obj = evalJson(webView, script) ?: return false
        return tapJsonCoords(webView, obj)
    }

    private suspend fun tapJsonCoords(webView: WebView, obj: JSONObject): Boolean {
        if (obj.has("found") && !obj.optBoolean("found", false)) return false
        val x = obj.optDouble("x", 0.0).toFloat()
        val y = obj.optDouble("y", 0.0).toFloat()
        if (x <= 0f || y <= 0f) return false
        webViewManager.dispatchNativeTap(
            webView = webView,
            cssX = x,
            cssY = y,
            innerWidth = obj.optDouble("innerWidth", 0.0).toFloat(),
            innerHeight = obj.optDouble("innerHeight", 0.0).toFloat(),
            elementWidth = obj.optDouble("width", 0.0).toFloat(),
            elementHeight = obj.optDouble("height", 0.0).toFloat()
        )
        return true
    }

    private suspend fun inspectMain(): TwitterMainInfo? {
        val obj = evalJson(webViewManager.twMainWebView, PrSocialTwitterJsScripts.INSPECT_TWITTER_MAIN_PAGE)
            ?: return null
        return TwitterMainInfo(
            isCaptcha = obj.optBoolean("isCaptcha", false),
            isLoggedOut = obj.optBoolean("isLoggedOut", false),
            isOnTasks = obj.optBoolean("isOnTasks", false),
            isTwitterSelected = obj.optBoolean("isTwitterSelected", false),
            hasFollowRows = obj.optBoolean("hasFollowRows", false),
            hasModal = obj.optBoolean("hasModal", false),
            modalType = obj.optString("modalType", "none"),
            taskReward = obj.optDouble("taskReward", 0.0),
            taskHandle = obj.optString("taskHandle", ""),
            profileUrl = obj.optString("profileUrl", ""),
            balanceText = obj.optString("balanceText", ""),
            isCheckingPaused = obj.optBoolean("isCheckingPaused", false),
            isTasksPaused = obj.optBoolean("isTasksPaused", false),
            hasTaskInProgressBanner = obj.optBoolean("hasTaskInProgressBanner", false)
        )
    }

    private data class TwitterMainInfo(
        val isCaptcha: Boolean,
        val isLoggedOut: Boolean,
        val isOnTasks: Boolean,
        val isTwitterSelected: Boolean,
        val hasFollowRows: Boolean,
        val hasModal: Boolean,
        val modalType: String,
        val taskReward: Double,
        val taskHandle: String,
        val profileUrl: String,
        val balanceText: String,
        val isCheckingPaused: Boolean,
        val isTasksPaused: Boolean,
        val hasTaskInProgressBanner: Boolean
    )
}
