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

class FamsUpEngine(
    private val context: Context,
    private val webViewManager: WebViewManager,
    private val alarmManager: CaptchaAlarmManager,
    private val scope: CoroutineScope,
    private val shouldKeepRunningExternal: () -> Boolean = { true },
    private val enableInstagram: Boolean = true,
    private val enableYoutube: Boolean = true,
    private val enableTwitter: Boolean = true
) {
    private val statsRepo by lazy { StatsRepository.getInstance(context) }
    private val _state = MutableStateFlow(AutomationUiState())
    val state: StateFlow<AutomationUiState> = _state.asStateFlow()

    private var loopJob: Job? = null
    @Volatile
    private var isEngineActiveFlag: Boolean = false

    private fun logMsg(msg: String, isError: Boolean = false) {
        statsRepo.appendLog(msg, isError = isError)
    }

    private fun shouldKeepRunning(): Boolean = isEngineActiveFlag && shouldKeepRunningExternal()

    fun isRunning(): Boolean = isEngineActiveFlag && loopJob?.isActive == true

    fun start(webView: WebView) {
        if (loopJob?.isActive == true && isEngineActiveFlag) return
        isEngineActiveFlag = true
        _state.value = _state.value.copy(
            status = EngineStatus.RUNNING,
            stepText = "State 1: Loading FamsUpTasks..."
        )
        logMsg("FamsUp automation started -> https://famsuptasks.com?ref=459229")

        launchLoopJob(webView)
    }

    fun stop() {
        isEngineActiveFlag = false
        loopJob?.cancel()
        loopJob = null
        _state.value = _state.value.copy(
            status = EngineStatus.IDLE,
            stepText = "FamsUp automation stopped"
        )
        logMsg("FamsUp automation stopped")
    }

    private fun launchLoopJob(webView: WebView) {
        val job = scope.launch {
            withContext(Dispatchers.Main) {
                webView.loadUrl("https://famsuptasks.com?ref=459229")
            }
            while (shouldKeepRunning()) {
                try {
                    delay(5000L)
                    val resJsonStr = withTimeoutOrNull(7000L) {
                        webViewManager.evaluateJs(webView, FamsUpJsScripts.INSPECT_FAMSUP_PAGE)
                    }
                    if (resJsonStr.isNullOrBlank()) continue
                    val obj = JSONObject(resJsonStr)
                    val isLogin = obj.optBoolean("isLogin", false)
                    if (isLogin) {
                        _state.value = _state.value.copy(
                            status = EngineStatus.PAUSED_LOGIN,
                            stepText = "Paused — Please log into FamsUpTasks"
                        )
                        delay(5000L)
                        continue
                    }
                    _state.value = _state.value.copy(
                        status = EngineStatus.RUNNING,
                        stepText = "FamsUp: Running automated tasks..."
                    )
                    val modalState = obj.optString("modalState", "none")
                    if (modalState == "start_ready") {
                        webViewManager.evaluateJs(webView, FamsUpJsScripts.CLICK_FAMSUP_START_TASK)
                        delay(4000L)
                    } else if (modalState == "verify_ready" || modalState == "in_progress") {
                        webViewManager.evaluateJs(webView, FamsUpJsScripts.CLICK_FAMSUP_VERIFY_OR_CONTINUE)
                        delay(4000L)
                    }
                } catch (e: CancellationException) {
                    if (!shouldKeepRunning()) break
                } catch (e: Throwable) {
                    Log.e("FamsUpEngine", "Error in loop: ${e.message}", e)
                    delay(3000L)
                }
            }
        }
        loopJob = job
    }
}
