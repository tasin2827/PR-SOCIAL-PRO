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
                updateState(stepText = "Surfing: Selecting Surfing (Visits to websites)...")
                val tapped = tapByScript(PrSocialSurfingJsScripts.FIND_SURFING_SHEET_ROW_COORDS)
                if (tapped) {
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
                // STATE 1: Navigate to Surfing via +overflow card on /tasks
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
                    updateState(stepText = "Surfing: Opening category menu (+overflow)...")
                    val tapped = tapByScript(PrSocialSurfingJsScripts.FIND_OVERFLOW_CATEGORY_COORDS)
                    if (tapped) {
                        // Wait up to 2s for bottom sheet to appear
                        var foundSheet = false
                        for (i in 0 until 4) {
                            tickedDelay(500L)
                            val check = parseJson(
                                webViewManager.evaluateJs(
                                    webViewManager.surfMainWebView,
                                    PrSocialSurfingJsScripts.INSPECT_SURF_PAGE
                                )
                            )
                            if (check?.optBoolean("hasSurfingRow", false) == true) {
                                foundSheet = true
                                break
                            }
                        }
                        if (foundSheet) {
                            lastActivityMs = System.currentTimeMillis()
                            updateState(stepText = "Surfing: Selecting Surfing row...")
                            tapByScript(PrSocialSurfingJsScripts.FIND_SURFING_SHEET_ROW_COORDS)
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
     * STATE 2 -> STATE 3 -> STATE 4:
     * Read timer badge, open destination in surfViewerWebView, dwell (+ YouTube auto-play/skip-ad),
     * close viewer, wait for credit, and record SF completion.
     */
    private suspend fun executeSurfTask(info: JSONObject) {
        val parsedSeconds = info.optInt("surfSeconds", 0)
        val surfSeconds = if (parsedSeconds in 5..180) parsedSeconds else 30
        val targetWaitSeconds = surfSeconds + 4
        val openLabel = info.optString("openLabel", "Open")
        val cardReward = info.optDouble("reward", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it }
        val fallbackDestUrl = info.optString("destinationUrl", "")

        updateState(
            stepText = "Surfing: Tapping '$openLabel' (${surfSeconds}s)...",
            totalDwellSec = targetWaitSeconds,
            remainingDwellSec = targetWaitSeconds
        )

        // Ensure surfViewerWebView starts clean so we can detect the newly opened URL
        webViewManager.clearSurfViewerTab()
        tickedDelay(200L)

        // Tap the primary "Open ..." button
        val nativeTapped = tapByScript(PrSocialSurfingJsScripts.FIND_OPEN_TASK_BUTTON_COORDS)
        if (!nativeTapped) {
            webViewManager.evaluateJs(
                webViewManager.surfMainWebView,
                PrSocialSurfingJsScripts.CLICK_OPEN_TASK_FALLBACK
            )
        }

        // Wait up to 3s for surfViewerWebView URL to become non-blank http(s)
        var viewerUrl = ""
        for (attempt in 0 until 6) {
            if (!isEngineActiveFlag) return
            delay(500L)
            val candidate = webViewManager.getSurfViewerCurrentUrl()
            if (candidate.startsWith("http://", ignoreCase = true) ||
                candidate.startsWith("https://", ignoreCase = true)
            ) {
                viewerUrl = candidate
                break
            }
        }

        // Fallback: if popup didn't populate surfViewerWebView, load extracted URL manually
        if (viewerUrl.isBlank() &&
            (fallbackDestUrl.startsWith("http://", true) || fallbackDestUrl.startsWith("https://", true))
        ) {
            val switchTab = prefsRepo.settings.value.runMode == RunMode.SURFING_ONLY
            webViewManager.loadInSurfViewerTab(fallbackDestUrl, switchTabIfSurfMode = switchTab)
            viewerUrl = fallbackDestUrl
            tickedDelay(1_000L)
        }

        if (viewerUrl.isBlank()) {
            statsRepo.appendLog("Surfing: Destination URL did not open — retrying", isError = false)
            updateState(stepText = "Surfing: Link did not open, retrying...")
            tickedDelay(2_000L)
            return
        }

        val isYoutube = viewerUrl.contains("youtube.com", ignoreCase = true) ||
            viewerUrl.contains("youtu.be", ignoreCase = true)
        val shortHost = runCatching { android.net.Uri.parse(viewerUrl).host }.getOrNull() ?: viewerUrl.take(28)

        statsRepo.appendLog("Surfing: Watching $shortHost for ${targetWaitSeconds}s")
        updateState(
            currentTargetUrl = viewerUrl,
            totalDwellSec = targetWaitSeconds,
            remainingDwellSec = targetWaitSeconds,
            stepText = "Surfing: ${if (isYoutube) "YouTube" else shortHost} • ${targetWaitSeconds}s left"
        )

        // STATE 3: 1-second Kotlin ticker for dwell + YouTube auto-play/skip-ad
        for (secLeft in targetWaitSeconds downTo 1) {
            if (!isEngineActiveFlag) return
            if (isYoutube && (secLeft == targetWaitSeconds || secLeft % 3 == 0)) {
                webViewManager.evaluateJs(
                    webViewManager.surfViewerWebView,
                    PrSocialSurfingJsScripts.YOUTUBE_AUTO_PLAY_AND_SKIP_AD_JS
                )
            }
            updateState(
                remainingDwellSec = secLeft,
                stepText = "Surfing: ${if (isYoutube) "YouTube" else shortHost} • ${secLeft}s left"
            )
            delay(1_000L)
            lastActivityMs = System.currentTimeMillis()
        }

        // STATE 4: Clear surfViewerWebView, wait 2–3s for credit & next task, increment SF # counter
        updateState(
            remainingDwellSec = 0,
            currentTargetUrl = "",
            stepText = "Surfing: Closing tab & verifying credit..."
        )
        webViewManager.clearSurfViewerTab()
        tickedDelay(2_500L)

        // Read updated site balance if visible
        val afterJson = parseJson(
            webViewManager.evaluateJs(
                webViewManager.surfMainWebView,
                PrSocialSurfingJsScripts.INSPECT_SURF_PAGE
            )
        )
        val latestBalance = afterJson?.optString("balance", "")?.takeIf { it.isNotBlank() }
        val finalReward = if (cardReward > 0.0) cardReward else afterJson?.optDouble("reward", 0.0) ?: 0.0

        statsRepo.recordTaskCompleted(
            rewardUsd = finalReward.coerceAtLeast(0.0),
            updatedSiteBalance = latestBalance,
            platform = "SURF"
        )
        val surfCount = statsRepo.stats.value.todaySurfTasks
        statsRepo.appendLog("Surfing completed (#$surfCount) • $shortHost")
        updateState(
            stepText = "Surfing: Done #$surfCount • Checking next site..."
        )
        lastActivityMs = System.currentTimeMillis()
    }

    private suspend fun sleepEndOfList() {
        val totalWaitSec = (AppConfig.EMPTY_TASK_RELOAD_DELAY_MS / 1000L).toInt().coerceAtLeast(45)
        statsRepo.appendLog("Surfing: End of list — waiting ${totalWaitSec}s before reload")
        for (sec in totalWaitSec downTo 1) {
            if (!isEngineActiveFlag) return
            updateState(
                remainingDwellSec = sec,
                totalDwellSec = totalWaitSec,
                stepText = "Surfing: End of list • Reload in ${sec}s"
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
