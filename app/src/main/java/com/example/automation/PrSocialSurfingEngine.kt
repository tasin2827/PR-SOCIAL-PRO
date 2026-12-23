package com.example.automation

import android.content.Context
import android.util.Log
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
import org.json.JSONObject

data class SurfingUiState(
    val status: EngineStatus = EngineStatus.IDLE,
    val stepText: String = "Ready • Surfing",
    val currentTargetUrl: String = "",
    val remainingDwellSec: Int = 0,
    val totalDwellSec: Int = 0,
    val remainingTimerMs: Long = 0L,
    val isNonStop: Boolean = false
)

class PrSocialSurfingEngine(
    private val context: Context,
    private val webViewManager: WebViewManager,
    private val alarmManager: CaptchaAlarmManager,
    private val scope: CoroutineScope
) {
    private val statsRepo = StatsRepository.getInstance(context)
    private val prefsRepo = AutomationPreferences.getInstance(context)

    private val _state = MutableStateFlow(SurfingUiState())
    val state: StateFlow<SurfingUiState> = _state.asStateFlow()

    private var loopJob: Job? = null

    @Volatile
    private var isEngineActiveFlag: Boolean = false

    @Volatile
    private var lastActivityMs: Long = System.currentTimeMillis()

    private var consecutiveErrors = 0
    private var navAttemptStreak = 0

    fun isRunning(): Boolean = isEngineActiveFlag && loopJob?.isActive == true

    fun start() {
        if (isRunning()) return
        isEngineActiveFlag = true
        consecutiveErrors = 0
        navAttemptStreak = 0
        lastActivityMs = System.currentTimeMillis()
        updateState(
            status = EngineStatus.RUNNING,
            stepText = "Surfing: Initializing pr.social/tasks...",
            remainingDwellSec = 0,
            totalDwellSec = 0
        )
        statsRepo.appendLog("Surfing engine started")

        loopJob = scope.launch {
            try {
                // Ensure surfMainWebView starts on pr.social/tasks
                val startUrl = webViewManager.getSurfMainCurrentUrl()
                if (!startUrl.contains("pr.social", ignoreCase = true) || startUrl == "about:blank") {
                    webViewManager.loadInSurfMainTab(AppConfig.TASKS_URL)
                    tickedDelay(2_500L)
                }

                while (isActive && isEngineActiveFlag) {
                    if (_state.value.status == EngineStatus.PAUSED_LOGIN ||
                        _state.value.status == EngineStatus.PAUSED_CAPTCHA
                    ) {
                        delay(1_000L)
                        continue
                    }

                    try {
                        runSingleStep()
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        consecutiveErrors++
                        Log.w("PrSocialSurfingEngine", "Step error #$consecutiveErrors: ${t.message}")
                        statsRepo.appendLog("Surfing step warning: ${t.message ?: "unknown"}", isError = true)
                        if (consecutiveErrors >= 5) {
                            consecutiveErrors = 0
                            updateState(stepText = "Surfing: Recovering page...")
                            setSurfMainVisible()
                            webViewManager.clearSurfViewerTab()
                            webViewManager.loadInSurfMainTab(AppConfig.TASKS_URL)
                            tickedDelay(3_500L)
                        } else {
                            tickedDelay(2_000L)
                        }
                    }

                    // Safety watchdog if stuck for > 3 minutes with no activity
                    if (System.currentTimeMillis() - lastActivityMs > 180_000L) {
                        lastActivityMs = System.currentTimeMillis()
                        updateState(stepText = "Surfing: Watchdog reset -> reloading tasks")
                        setSurfMainVisible()
                        webViewManager.clearSurfViewerTab()
                        webViewManager.loadInSurfMainTab(AppConfig.TASKS_URL)
                        tickedDelay(3_000L)
                    }
                }
            } catch (_: CancellationException) {
                // Clean cancellation
            } finally {
                isEngineActiveFlag = false
                webViewManager.clearSurfViewerTab()
                _state.value = _state.value.copy(
                    status = EngineStatus.IDLE,
                    remainingDwellSec = 0,
                    totalDwellSec = 0,
                    currentTargetUrl = ""
                )
            }
        }
    }

    fun stopEngine(reason: String = "Stopped by user") {
        isEngineActiveFlag = false
        loopJob?.cancel()
        loopJob = null
        webViewManager.clearSurfViewerTab()
        _state.value = _state.value.copy(
            status = EngineStatus.IDLE,
            stepText = "Stopped ($reason)",
            remainingDwellSec = 0,
            totalDwellSec = 0,
            currentTargetUrl = ""
        )
        statsRepo.appendLog("Surfing engine stopped: $reason")
    }

    fun resumeAfterUserAction() {
        alarmManager.stopAlarm()
        if (!isEngineActiveFlag) return
        lastActivityMs = System.currentTimeMillis()
        updateState(
            status = EngineStatus.RUNNING,
            stepText = "Surfing: Resuming after user action..."
        )
    }

    fun updateCountdownState(remainingMs: Long, isNonStop: Boolean) {
        _state.value = _state.value.copy(
            remainingTimerMs = remainingMs.coerceAtLeast(0L),
            isNonStop = isNonStop
        )
    }

    private suspend fun runSingleStep() {
        val raw = webViewManager.evaluateJs(
            webViewManager.surfMainWebView,
            PrSocialSurfingJsScripts.INSPECT_SURF_PAGE
        )
        val info = parseJson(raw)
        if (info == null) {
            updateState(stepText = "Surfing: Waiting for page load...")
            tickedDelay(1_500L)
            return
        }

        val screen = info.optString("screen", "tasks_list")
        val balance = info.optString("balance", "")
        if (balance.isNotBlank()) {
            statsRepo.updateSiteBalance(balance)
        }

        when (screen) {
            "captcha" -> {
                updateState(
                    status = EngineStatus.PAUSED_CAPTCHA,
                    stepText = "Surfing: Captcha detected — solve to resume"
                )
                alarmManager.startAlarm()
                statsRepo.appendLog("Surfing paused: Captcha detected", isError = true)
            }

            "login" -> {
                updateState(
                    status = EngineStatus.PAUSED_LOGIN,
                    stepText = "Surfing: Login required on pr.social"
                )
                alarmManager.startAlarm()
                statsRepo.appendLog("Surfing paused: Login required", isError = true)
            }

            "runner" -> {
                navAttemptStreak = 0
                consecutiveErrors = 0
                lastActivityMs = System.currentTimeMillis()
                executeSurfTask(info)
            }

            "dashboard" -> {
                lastActivityMs = System.currentTimeMillis()
                navAttemptStreak++
                updateState(stepText = "Surfing: Tapping Start surfing...")
                val tapped = tapByScript(PrSocialSurfingJsScripts.FIND_START_SURFING_BUTTON_COORDS)
                if (tapped) {
                    tickedDelay(2_000L)
                } else {
                    tickedDelay(1_500L)
                }
            }

            "bottom_sheet" -> {
                lastActivityMs = System.currentTimeMillis()
                navAttemptStreak++
                val selected = selectSurfingFromNetworksModal()
                if (selected) {
                    tickedDelay(2_000L)
                } else {
                    tickedDelay(1_200L)
                }
            }

            "end_of_list" -> {
                navAttemptStreak = 0
                consecutiveErrors = 0
                lastActivityMs = System.currentTimeMillis()
                sleepEndOfList()
            }

            else -> {
                // STATE 1: Navigate to Surfing via +overflow card (+24 / +25 / ...) on /tasks
                val currentUrl = info.optString("href", "")
                if (!currentUrl.contains("pr.social", ignoreCase = true) ||
                    !currentUrl.contains("/tasks", ignoreCase = true)
                ) {
                    updateState(stepText = "Surfing: Loading pr.social/tasks...")
                    webViewManager.loadInSurfMainTab(AppConfig.TASKS_URL)
                    tickedDelay(2_500L)
                    return
                }

                navAttemptStreak++
                if (navAttemptStreak > 8) {
                    navAttemptStreak = 0
                    updateState(stepText = "Surfing: Reloading tasks page...")
                    webViewManager.loadInSurfMainTab(AppConfig.TASKS_URL)
                    tickedDelay(3_000L)
                    return
                }

                if (info.optBoolean("hasOverflowCard", false)) {
                    updateState(stepText = "Surfing: Opening Networks menu (+overflow)...")
                    val tapped = tapByScript(PrSocialSurfingJsScripts.FIND_OVERFLOW_CATEGORY_COORDS)
                    if (tapped) {
                        // Wait up to 2s for "Networks" modal to appear
                        var modalAppeared = false
                        for (i in 0 until 4) {
                            tickedDelay(500L)
                            val check = parseJson(
                                webViewManager.evaluateJs(
                                    webViewManager.surfMainWebView,
                                    PrSocialSurfingJsScripts.INSPECT_SURF_PAGE
                                )
                            )
                            if (check?.optBoolean("hasNetworksModal", false) == true ||
                                check?.optBoolean("hasSurfingRow", false) == true
                            ) {
                                modalAppeared = true
                                break
                            }
                        }
                        if (modalAppeared) {
                            lastActivityMs = System.currentTimeMillis()
                            selectSurfingFromNetworksModal()
                            tickedDelay(2_000L)
                        }
                    } else {
                        tickedDelay(1_500L)
                    }
                } else {
                    updateState(stepText = "Surfing: Waiting for category strip...")
                    tickedDelay(1_800L)
                }
            }
        }
    }

    /**
     * FIX 1: Scroll inside the "Networks" bottom-sheet modal to locate "Surfing / Visits to websites"
     * even when below the fold or lazy-rendered, scroll it into center view, wait 200ms, read fresh
     * getBoundingClientRect(), and tap it natively.
     */
    private suspend fun selectSurfingFromNetworksModal(): Boolean {
        updateState(stepText = "Surfing: Scrolling Networks modal for Surfing...")

        // Try up to 4 times (initial check + up to 3 smooth 400px scrolls down)
        var scrolledRow = false
        for (attempt in 0..3) {
            if (!isEngineActiveFlag) return false
            val scrollRes = webViewManager.evaluateJs(
                webViewManager.surfMainWebView,
                PrSocialSurfingJsScripts.SCROLL_SURFING_ROW_INTO_VIEW
            )
            if (scrollRes == "scrolled") {
                scrolledRow = true
                break
            }
            if (attempt < 3) {
                webViewManager.evaluateJs(
                    webViewManager.surfMainWebView,
                    PrSocialSurfingJsScripts.SCROLL_NETWORKS_MODAL_DOWN
                )
                tickedDelay(350L)
            }
        }

        if (!scrolledRow) {
            statsRepo.appendLog("Surfing: Row not found yet inside Networks modal", isError = false)
            return false
        }

        // Wait 200ms after scrollIntoView before reading fresh bounding rect
        tickedDelay(200L)
        updateState(stepText = "Surfing: Tapping Surfing (Visits to websites)...")
        val tapped = tapByScript(PrSocialSurfingJsScripts.FIND_SURFING_SHEET_ROW_COORDS)
        if (tapped) {
            lastActivityMs = System.currentTimeMillis()
        }
        return tapped
    }

    /**
     * FIX 2 & FIX 3:
     * - Read initial circular badge seconds BEFORE tapping Open.
     * - Scroll "Open the video/website" into center view, wait 150ms, tap natively (+ 1 JS click fallback if not loading in 1.2s).
     * - Set surfMainWebView to simulated background (hidden/blurred) so pr.social timer runs instead of "Timer paused".
     * - Keep surfViewerWebView visible & run 500ms YouTube auto-play/skip-ad check.
     * - Poll surfMainWebView's bottom circular badge every 500ms & resume timers every 2s until BOTH
     *   targetWaitSeconds (surfSeconds + 3) elapsed AND badge <= 1 (or completed, max +15s extra wait).
     * - Switch surfMainWebView back to simulated foreground, wait 2.5-3s for credit & next task,
     *   increment SF #, THEN clear surfViewerWebView.
     */
    private suspend fun executeSurfTask(info: JSONObject) {
        val parsedSeconds = info.optInt("surfSeconds", 0)
        val surfSeconds = if (parsedSeconds in 5..180) parsedSeconds else 30
        val targetWaitMs = (surfSeconds + 3) * 1000L
        val maxWaitMs = targetWaitMs + 15_000L
        val openLabel = info.optString("openLabel", "Open")
        val cardReward = info.optDouble("reward", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it }
        val fallbackDestUrl = info.optString("destinationUrl", "")

        // Ensure surfMainWebView starts in simulated foreground before tapping Open
        setSurfMainVisible()

        updateState(
            stepText = "Surfing: Tapping '$openLabel' (${surfSeconds}s)...",
            totalDwellSec = surfSeconds + 3,
            remainingDwellSec = surfSeconds + 3
        )

        // Ensure surfViewerWebView and SurfOpenBridge start clean so we detect newly opened URLs
        webViewManager.clearCapturedSurfOpenUrl()
        webViewManager.clearSurfViewerTab()
        tickedDelay(200L)

        // Scroll Open button into center view, wait 150ms, tap proportionally via MotionEvent
        webViewManager.evaluateJs(
            webViewManager.surfMainWebView,
            PrSocialSurfingJsScripts.SCROLL_OPEN_TASK_INTO_VIEW
        )
        tickedDelay(150L)

        val openBtnRaw = webViewManager.evaluateJs(
            webViewManager.surfMainWebView,
            PrSocialSurfingJsScripts.FIND_OPEN_TASK_BUTTON_COORDS
        )
        val openBtnObj = parseJson(openBtnRaw)
        val openBtnHref = openBtnObj?.optString("href", "").orEmpty()
        val nativeTapped = if (openBtnObj != null) {
            val x = openBtnObj.optDouble("x", Double.NaN).toFloat()
            val y = openBtnObj.optDouble("y", Double.NaN).toFloat()
            if (x.isFinite() && y.isFinite()) {
                webViewManager.dispatchNativeTap(
                    webView = webViewManager.surfMainWebView,
                    cssX = x,
                    cssY = y,
                    innerWidth = openBtnObj.optDouble("iw", 0.0).toFloat(),
                    innerHeight = openBtnObj.optDouble("ih", 0.0).toFloat(),
                    elementWidth = openBtnObj.optDouble("w", 0.0).toFloat(),
                    elementHeight = openBtnObj.optDouble("h", 0.0).toFloat()
                )
                true
            } else {
                false
            }
        } else {
            false
        }

        // Wait 700ms: if neither onCreateWindow nor SurfOpenBridge fired yet, call btn.click() ONCE
        var viewerUrl = waitForSurfViewerUrl(timeoutMs = 700L)
        var capturedUrl = webViewManager.getCapturedSurfOpenUrl()
        var jsClickedHref = ""
        if (viewerUrl.isBlank() && capturedUrl.isBlank()) {
            val jsClickRes = webViewManager.evaluateJs(
                webViewManager.surfMainWebView,
                PrSocialSurfingJsScripts.CLICK_OPEN_TASK_FALLBACK
            ).orEmpty()
            if (jsClickRes.startsWith("http://", true) || jsClickRes.startsWith("https://", true)) {
                jsClickedHref = jsClickRes
            }
            // Wait remaining 500ms (total 1.2s after tap) for onCreateWindow to load surfViewerWebView
            viewerUrl = waitForSurfViewerUrl(timeoutMs = 500L)
            capturedUrl = webViewManager.getCapturedSurfOpenUrl()
        } else if (viewerUrl.isBlank()) {
            viewerUrl = waitForSurfViewerUrl(timeoutMs = 500L)
        }

        // Guaranteed fallback: if onCreateWindow did not load surfViewerWebView within 1.2s,
        // load URL captured by SurfOpenBridge, button href, or extracted card URL directly on Main
        if (viewerUrl.isBlank()) {
            val resolvedFallback = listOf(capturedUrl, openBtnHref, jsClickedHref, fallbackDestUrl)
                .firstOrNull { it.startsWith("http://", true) || it.startsWith("https://", true) }
                .orEmpty()
            if (resolvedFallback.isNotBlank()) {
                val switchTab = webViewManager.activeLiveWebTab.value == 2 ||
                    prefsRepo.settings.value.runMode == RunMode.SURFING_ONLY
                webViewManager.loadInSurfViewerTab(resolvedFallback, switchTabIfSurfMode = switchTab)
                viewerUrl = resolvedFallback
                tickedDelay(800L)
            }
        }

        if (viewerUrl.isBlank()) {
            statsRepo.appendLog("Surfing: Destination URL did not open (native=$nativeTapped) — retrying", isError = false)
            updateState(stepText = "Surfing: Link did not open, retrying...")
            tickedDelay(2_000L)
            return
        }

        // Focus surfViewerWebView in UI ONLY if user is viewing Surfing tab (never disrupt Instagram in Both mode)
        if (webViewManager.activeLiveWebTab.value == 2) {
            webViewManager.activeLiveWebTab.value = 3
        }

        // CRITICAL FIX 3: Opposite visibility states so pr.social timer runs instead of "Timer paused"
        setSurfMainHidden()
        webViewManager.evaluateJs(
            webViewManager.surfViewerWebView,
            PrSocialSurfingJsScripts.SET_SURF_VIEWER_VISIBLE_JS
        )
        webViewManager.resumeSurfMainTimers()

        val isYoutube = viewerUrl.contains("youtube.com", ignoreCase = true) ||
            viewerUrl.contains("youtu.be", ignoreCase = true)
        val shortHost = runCatching { android.net.Uri.parse(viewerUrl).host }.getOrNull() ?: viewerUrl.take(28)

        statsRepo.appendLog("Surfing: Watching $shortHost (${surfSeconds}s timer)")
        val startMs = System.currentTimeMillis()
        var lastResumeTickMs = startMs
        var lastPausedReinjectMs = 0L
        var lastKnownBadgeSec = surfSeconds
        var isTimerDone = false
        var latestBalanceFromPoll: String? = null

        while (isEngineActiveFlag) {
            val nowMs = System.currentTimeMillis()
            val elapsedMs = nowMs - startMs
            lastActivityMs = nowMs

            // Every 500ms: play YouTube video & skip ads if destination is YouTube
            if (isYoutube) {
                webViewManager.evaluateJs(
                    webViewManager.surfViewerWebView,
                    PrSocialSurfingJsScripts.YOUTUBE_AUTO_PLAY_AND_SKIP_AD_JS
                )
            }

            // Keep surfViewerWebView reporting visible
            if (elapsedMs % 2000L < 550L) {
                webViewManager.evaluateJs(
                    webViewManager.surfViewerWebView,
                    PrSocialSurfingJsScripts.SET_SURF_VIEWER_VISIBLE_JS
                )
            }

            // Keep surfMainWebView JS timers actively ticking every 2s
            if (nowMs - lastResumeTickMs >= 2_000L) {
                lastResumeTickMs = nowMs
                webViewManager.resumeSurfMainTimers()
            }

            // Poll surfMainWebView's bottom circular timer silently every 500ms
            val timerRaw = webViewManager.evaluateJs(
                webViewManager.surfMainWebView,
                PrSocialSurfingJsScripts.INSPECT_SURF_TIMER_STATUS
            )
            val timerObj = parseJson(timerRaw)
            if (timerObj != null) {
                val badge = timerObj.optInt("remainingBadgeSec", -1)
                val isPaused = timerObj.optBoolean("isPaused", false)
                val isNotStarted = timerObj.optBoolean("isNotStarted", false)
                val isEnd = timerObj.optBoolean("isEndOfList", false)
                val hasOpenBtn = timerObj.optBoolean("hasOpenBtn", false)
                val isDoneText = timerObj.optBoolean("isDoneText", false)
                val bal = timerObj.optString("balance", "")
                if (bal.isNotBlank()) latestBalanceFromPoll = bal

                if (badge >= 0) {
                    lastKnownBadgeSec = badge
                }

                // If pr.social reports "Timer paused" or "Not started yet" while viewer is open, re-inject hidden+blur
                if ((isPaused || isNotStarted) && elapsedMs > 2_000L && nowMs - lastPausedReinjectMs > 3_000L) {
                    lastPausedReinjectMs = nowMs
                    setSurfMainHidden()
                    webViewManager.resumeSurfMainTimers()
                }

                val badgeCompleted = (badge in 0..1) ||
                    (elapsedMs >= targetWaitMs && (isDoneText || isEnd || !hasOpenBtn || badge == -1))

                if (badgeCompleted && elapsedMs >= targetWaitMs) {
                    isTimerDone = true
                    break
                }
            } else if (elapsedMs >= targetWaitMs) {
                isTimerDone = true
                break
            }

            if (elapsedMs >= maxWaitMs) {
                break
            }

            val displayLeftSec = if (lastKnownBadgeSec in 0..180) {
                lastKnownBadgeSec
            } else {
                ((targetWaitMs - elapsedMs) / 1000L).toInt().coerceAtLeast(0)
            }
            updateState(
                currentTargetUrl = viewerUrl,
                totalDwellSec = surfSeconds + 3,
                remainingDwellSec = displayLeftSec,
                stepText = "Surfing: ${if (isYoutube) "YouTube" else shortHost} • ${displayLeftSec}s left"
            )
            delay(500L)
        }

        if (!isEngineActiveFlag) return

        // Return to surfMainWebView: switch to simulated foreground FIRST so pr.social verifies completion!
        updateState(
            remainingDwellSec = 0,
            currentTargetUrl = "",
            stepText = "Surfing: Returning to verify credit..."
        )
        setSurfMainVisible()
        if (webViewManager.activeLiveWebTab.value == 3) {
            webViewManager.activeLiveWebTab.value = 2
        }

        // Wait 2.5-3s for pr.social to credit reward & load the next surfing card
        tickedDelay(2_800L)

        // Read updated site balance if visible
        val afterJson = parseJson(
            webViewManager.evaluateJs(
                webViewManager.surfMainWebView,
                PrSocialSurfingJsScripts.INSPECT_SURF_PAGE
            )
        )
        val latestBalance = afterJson?.optString("balance", "")?.takeIf { it.isNotBlank() }
            ?: latestBalanceFromPoll
        val finalReward = if (cardReward > 0.0) cardReward else afterJson?.optDouble("reward", 0.0) ?: 0.0

        statsRepo.recordTaskCompleted(
            rewardUsd = finalReward.coerceAtLeast(0.0),
            updatedSiteBalance = latestBalance,
            platform = "SURF"
        )
        val surfCount = statsRepo.stats.value.todaySurfTasks
        statsRepo.appendLog("Surfing completed (#$surfCount) • $shortHost${if (!isTimerDone) " (timeout)" else ""}")
        updateState(
            stepText = "Surfing: Done #$surfCount • Loading next task..."
        )

        // THEN clear surfViewerWebView (about:blank) before looping to next task
        webViewManager.clearSurfViewerTab()
        lastActivityMs = System.currentTimeMillis()
    }

    private suspend fun waitForSurfViewerUrl(timeoutMs: Long): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (isEngineActiveFlag && System.currentTimeMillis() < deadline) {
            delay(250L)
            val candidate = webViewManager.getSurfViewerCurrentUrl()
            if (candidate.startsWith("http://", ignoreCase = true) ||
                candidate.startsWith("https://", ignoreCase = true)
            ) {
                return candidate
            }
        }
        return ""
    }

    private suspend fun setSurfMainHidden() {
        webViewManager.evaluateJs(
            webViewManager.surfMainWebView,
            PrSocialSurfingJsScripts.SET_SURF_MAIN_HIDDEN_JS
        )
    }

    private suspend fun setSurfMainVisible() {
        webViewManager.evaluateJs(
            webViewManager.surfMainWebView,
            PrSocialSurfingJsScripts.SET_SURF_MAIN_VISIBLE_JS
        )
    }

    private suspend fun sleepEndOfList() {
        val totalWaitSec = 10
        statsRepo.appendLog("Surfing: End of list — waiting ${totalWaitSec}s before reload")
        for (sec in totalWaitSec downTo 1) {
            if (!isEngineActiveFlag) return
            updateState(
                remainingDwellSec = sec,
                totalDwellSec = totalWaitSec,
                stepText = "Surfing: 0 tasks — refreshing in ${sec}s..."
            )
            delay(1_000L)
            lastActivityMs = System.currentTimeMillis()
        }
        if (!isEngineActiveFlag) return
        updateState(remainingDwellSec = 0, totalDwellSec = 0, stepText = "Surfing: Reloading task list...")
        webViewManager.loadInSurfMainTab(AppConfig.TASKS_URL)
        tickedDelay(2_500L)
    }

    private suspend fun tapByScript(script: String): Boolean {
        val raw = webViewManager.evaluateJs(webViewManager.surfMainWebView, script)
        val obj = parseJson(raw) ?: return false
        val x = obj.optDouble("x", Double.NaN).toFloat()
        val y = obj.optDouble("y", Double.NaN).toFloat()
        if (!x.isFinite() || !y.isFinite()) return false
        val w = obj.optDouble("w", 0.0).toFloat()
        val h = obj.optDouble("h", 0.0).toFloat()
        val iw = obj.optDouble("iw", 0.0).toFloat()
        val ih = obj.optDouble("ih", 0.0).toFloat()
        webViewManager.dispatchNativeTap(
            webView = webViewManager.surfMainWebView,
            cssX = x,
            cssY = y,
            innerWidth = iw,
            innerHeight = ih,
            elementWidth = w,
            elementHeight = h
        )
        return true
    }

    private suspend fun tickedDelay(ms: Long) {
        var remaining = ms.coerceAtLeast(0L)
        while (remaining > 0L && isEngineActiveFlag) {
            val slice = remaining.coerceAtMost(250L)
            delay(slice)
            remaining -= slice
        }
    }

    private fun parseJson(raw: String?): JSONObject? {
        if (raw.isNullOrBlank()) return null
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun updateState(
        status: EngineStatus = _state.value.status,
        stepText: String = _state.value.stepText,
        currentTargetUrl: String = _state.value.currentTargetUrl,
        remainingDwellSec: Int = _state.value.remainingDwellSec,
        totalDwellSec: Int = _state.value.totalDwellSec
    ) {
        _state.value = _state.value.copy(
            status = status,
            stepText = stepText,
            currentTargetUrl = currentTargetUrl,
            remainingDwellSec = remainingDwellSec,
            totalDwellSec = totalDwellSec
        )
    }
}
