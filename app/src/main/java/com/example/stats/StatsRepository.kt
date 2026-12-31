package com.example.stats

import android.annotation.SuppressLint
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.config.AppConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.prSocialDataStore: DataStore<Preferences> by preferencesDataStore(name = "pr_social_prefs")

data class DailyStatPoint(
    val date: String,
    val tasks: Int,
    val earningsUsd: Double
)

data class LogEntry(
    val timestamp: String,
    val message: String,
    val isError: Boolean = false
)

data class StatsSnapshot(
    val todayTasks: Int = 0,
    val todayIgTasks: Int = 0,
    val todayTwitterTasks: Int = 0,
    val todaySurfTasks: Int = 0,
    val todayFamsUpIgTasks: Int = 0,
    val todayFamsUpYtTasks: Int = 0,
    val todayFamsUpXTasks: Int = 0,
    val todayFamsUpTotalTasks: Int = 0,
    val famsUpStepText: String = "Ready",
    val todayEarningsUsd: Double = 0.0,
    val totalTasks: Int = 0,
    val siteBalanceText: String = "$0.0000",
    val availableBalanceUsd: Double = 0.0,
    val pendingBalanceText: String = "$0.0000",
    val pendingBalanceUsd: Double = 0.0,
    val history: List<DailyStatPoint> = emptyList(),
    val antiBanDelaySec: Int = AppConfig.DEFAULT_ANTIBAN_DELAY_SEC,
    val alarmVolume: Float = 0.85f,
    val selectedHours: Int = 4
)

class StatsRepository private constructor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _stats = MutableStateFlow(StatsSnapshot())
    val stats: StateFlow<StatsSnapshot> = _stats.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private object Keys {
        val TODAY_DATE = stringPreferencesKey("today_date")
        val TODAY_TASKS = intPreferencesKey("today_tasks")
        val TODAY_IG_TASKS = intPreferencesKey("today_ig_tasks")
        val TODAY_TWITTER_TASKS = intPreferencesKey("today_twitter_tasks")
        val TODAY_SURF_TASKS = intPreferencesKey("today_surf_tasks")
        val TODAY_FAMSUP_IG_TASKS = intPreferencesKey("today_famsup_ig_tasks")
        val TODAY_FAMSUP_YT_TASKS = intPreferencesKey("today_famsup_yt_tasks")
        val TODAY_FAMSUP_X_TASKS = intPreferencesKey("today_famsup_x_tasks")
        val TODAY_FAMSUP_TOTAL_TASKS = intPreferencesKey("today_famsup_total_tasks")
        val TODAY_EARNINGS = stringPreferencesKey("today_earnings")
        val TOTAL_TASKS = intPreferencesKey("total_tasks")
        val SITE_BALANCE = stringPreferencesKey("site_balance")
        val AVAILABLE_BALANCE_USD = stringPreferencesKey("available_balance_usd")
        val PENDING_BALANCE = stringPreferencesKey("pending_balance")
        val PENDING_BALANCE_USD = stringPreferencesKey("pending_balance_usd")
        val HISTORY_JSON = stringPreferencesKey("history_json")
        val ANTIBAN_DELAY = intPreferencesKey("antiban_delay_sec")
        val ALARM_VOLUME = floatPreferencesKey("alarm_volume")
        val SELECTED_HOURS = intPreferencesKey("selected_hours")
    }

    init {
        scope.launch { loadInitial() }
    }

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun timeLabel(): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    private suspend fun loadInitial() {
        val prefs = context.prSocialDataStore.data.first()
        val currentDay = todayKey()
        val storedDay = prefs[Keys.TODAY_DATE] ?: currentDay
        var todayTasks = prefs[Keys.TODAY_TASKS] ?: 0
        var todayIgTasks = prefs[Keys.TODAY_IG_TASKS] ?: todayTasks
        var todayTwitterTasks = prefs[Keys.TODAY_TWITTER_TASKS] ?: 0
        var todaySurfTasks = prefs[Keys.TODAY_SURF_TASKS] ?: 0
        var todayFamsUpIgTasks = prefs[Keys.TODAY_FAMSUP_IG_TASKS] ?: 0
        var todayFamsUpYtTasks = prefs[Keys.TODAY_FAMSUP_YT_TASKS] ?: 0
        var todayFamsUpXTasks = prefs[Keys.TODAY_FAMSUP_X_TASKS] ?: 0
        var todayFamsUpTotalTasks = prefs[Keys.TODAY_FAMSUP_TOTAL_TASKS] ?: 0
        var todayEarnings = prefs[Keys.TODAY_EARNINGS]?.toDoubleOrNull() ?: 0.0
        val history = parseHistory(prefs[Keys.HISTORY_JSON]).toMutableList()

        if (storedDay != currentDay) {
            if (todayTasks > 0 || todayFamsUpTotalTasks > 0 || todayEarnings > 0.0) {
                history.removeAll { it.date == storedDay }
                history.add(DailyStatPoint(storedDay, todayTasks + todayFamsUpTotalTasks, todayEarnings))
            }
            todayTasks = 0
            todayIgTasks = 0
            todayTwitterTasks = 0
            todaySurfTasks = 0
            todayFamsUpIgTasks = 0
            todayFamsUpYtTasks = 0
            todayFamsUpXTasks = 0
            todayFamsUpTotalTasks = 0
            todayEarnings = 0.0
            context.prSocialDataStore.edit {
                it[Keys.TODAY_DATE] = currentDay
                it[Keys.TODAY_TASKS] = 0
                it[Keys.TODAY_IG_TASKS] = 0
                it[Keys.TODAY_TWITTER_TASKS] = 0
                it[Keys.TODAY_SURF_TASKS] = 0
                it[Keys.TODAY_FAMSUP_IG_TASKS] = 0
                it[Keys.TODAY_FAMSUP_YT_TASKS] = 0
                it[Keys.TODAY_FAMSUP_X_TASKS] = 0
                it[Keys.TODAY_FAMSUP_TOTAL_TASKS] = 0
                it[Keys.TODAY_EARNINGS] = "0.0"
                it[Keys.HISTORY_JSON] = encodeHistory(history.takeLast(7))
            }
        }

        _stats.value = StatsSnapshot(
            todayTasks = todayTasks,
            todayIgTasks = todayIgTasks,
            todayTwitterTasks = todayTwitterTasks,
            todaySurfTasks = todaySurfTasks,
            todayFamsUpIgTasks = todayFamsUpIgTasks,
            todayFamsUpYtTasks = todayFamsUpYtTasks,
            todayFamsUpXTasks = todayFamsUpXTasks,
            todayFamsUpTotalTasks = todayFamsUpTotalTasks,
            todayEarningsUsd = todayEarnings,
            totalTasks = prefs[Keys.TOTAL_TASKS] ?: 0,
            siteBalanceText = prefs[Keys.SITE_BALANCE] ?: "$0.0000",
            availableBalanceUsd = prefs[Keys.AVAILABLE_BALANCE_USD]?.toDoubleOrNull()
                ?: parseUsdAmount(prefs[Keys.SITE_BALANCE].orEmpty()) ?: 0.0,
            pendingBalanceText = prefs[Keys.PENDING_BALANCE] ?: "$0.0000",
            pendingBalanceUsd = prefs[Keys.PENDING_BALANCE_USD]?.toDoubleOrNull()
                ?: parseUsdAmount(prefs[Keys.PENDING_BALANCE].orEmpty()) ?: 0.0,
            history = history.takeLast(7),
            antiBanDelaySec = (prefs[Keys.ANTIBAN_DELAY] ?: AppConfig.DEFAULT_ANTIBAN_DELAY_SEC).coerceIn(3, 6),
            alarmVolume = (prefs[Keys.ALARM_VOLUME] ?: 0.85f).coerceIn(0f, 1f),
            selectedHours = prefs[Keys.SELECTED_HOURS] ?: 4
        )
    }

    @Synchronized
    fun recordTaskCompleted(
        rewardUsd: Double,
        updatedSiteBalance: String?,
        platform: String = "IG"
    ) {
        val current = _stats.value
        val newTodayTasks = current.todayTasks + 1
        val isTwitter = platform.equals("X", ignoreCase = true) || platform.equals("TWITTER", ignoreCase = true)
        val isSurf = platform.equals("SURF", ignoreCase = true) || platform.equals("SF", ignoreCase = true)
        val newIgTasks = if (isTwitter || isSurf) current.todayIgTasks else current.todayIgTasks + 1
        val newTwTasks = if (isTwitter) current.todayTwitterTasks + 1 else current.todayTwitterTasks
        val newSurfTasks = if (isSurf) current.todaySurfTasks + 1 else current.todaySurfTasks
        val newTodayEarnings = current.todayEarningsUsd + rewardUsd.coerceAtLeast(0.0)
        val newTotal = current.totalTasks + 1
        val parsedBal = updatedSiteBalance?.let { parseUsdAmount(it) }
        val balText = if (parsedBal != null && updatedSiteBalance != null) {
            normalizeBalanceText(updatedSiteBalance, parsedBal)
        } else {
            current.siteBalanceText
        }
        val balUsd = parsedBal ?: current.availableBalanceUsd
        val today = todayKey()
        val updatedHistory = current.history.toMutableList().apply {
            removeAll { it.date == today }
            add(DailyStatPoint(today, newTodayTasks, newTodayEarnings))
        }.takeLast(7)

        _stats.value = current.copy(
            todayTasks = newTodayTasks,
            todayIgTasks = newIgTasks,
            todayTwitterTasks = newTwTasks,
            todaySurfTasks = newSurfTasks,
            todayEarningsUsd = newTodayEarnings,
            totalTasks = newTotal,
            siteBalanceText = balText,
            availableBalanceUsd = balUsd,
            history = updatedHistory
        )

        scope.launch {
            context.prSocialDataStore.edit {
                it[Keys.TODAY_DATE] = today
                it[Keys.TODAY_TASKS] = newTodayTasks
                it[Keys.TODAY_IG_TASKS] = newIgTasks
                it[Keys.TODAY_TWITTER_TASKS] = newTwTasks
                it[Keys.TODAY_SURF_TASKS] = newSurfTasks
                it[Keys.TODAY_EARNINGS] = newTodayEarnings.toString()
                it[Keys.TOTAL_TASKS] = newTotal
                it[Keys.SITE_BALANCE] = balText
                it[Keys.AVAILABLE_BALANCE_USD] = balUsd.toString()
                it[Keys.HISTORY_JSON] = encodeHistory(updatedHistory)
            }
        }
    }

    @Synchronized
    fun recordFamsUpTaskCompleted(platform: String) {
        val current = _stats.value
        val norm = platform.trim().uppercase(Locale.US)
        val newIg = if (norm == "IG" || norm == "INSTAGRAM") current.todayFamsUpIgTasks + 1 else current.todayFamsUpIgTasks
        val newYt = if (norm == "YT" || norm == "YOUTUBE") current.todayFamsUpYtTasks + 1 else current.todayFamsUpYtTasks
        val newX = if (norm == "X" || norm == "TWITTER") current.todayFamsUpXTasks + 1 else current.todayFamsUpXTasks
        val newFamsTotal = current.todayFamsUpTotalTasks + 1
        val newTotal = current.totalTasks + 1
        val today = todayKey()

        _stats.value = current.copy(
            todayFamsUpIgTasks = newIg,
            todayFamsUpYtTasks = newYt,
            todayFamsUpXTasks = newX,
            todayFamsUpTotalTasks = newFamsTotal,
            totalTasks = newTotal
        )

        scope.launch {
            context.prSocialDataStore.edit {
                it[Keys.TODAY_DATE] = today
                it[Keys.TODAY_FAMSUP_IG_TASKS] = newIg
                it[Keys.TODAY_FAMSUP_YT_TASKS] = newYt
                it[Keys.TODAY_FAMSUP_X_TASKS] = newX
                it[Keys.TODAY_FAMSUP_TOTAL_TASKS] = newFamsTotal
                it[Keys.TOTAL_TASKS] = newTotal
            }
        }
    }

    fun updateFamsUpStepText(stepText: String) {
        val trimmed = stepText.trim()
        if (_stats.value.famsUpStepText == trimmed) return
        _stats.value = _stats.value.copy(famsUpStepText = trimmed)
    }

    /** Strictly overwrites available balance from live site scrape (supports decreases/withdrawals). */
    fun updateSiteBalance(balanceText: String) {
        val parsed = parseUsdAmount(balanceText) ?: return
        val normalized = normalizeBalanceText(balanceText, parsed)
        val current = _stats.value
        if (current.siteBalanceText == normalized && current.availableBalanceUsd == parsed) return
        _stats.value = current.copy(
            siteBalanceText = normalized,
            availableBalanceUsd = parsed
        )
        scope.launch {
            context.prSocialDataStore.edit {
                it[Keys.SITE_BALANCE] = normalized
                it[Keys.AVAILABLE_BALANCE_USD] = parsed.toString()
            }
        }
    }

    /** Strictly overwrites pending (On review) balance independently from available balance. */
    fun updatePendingBalance(pendingText: String) {
        val parsed = parseUsdAmount(pendingText) ?: return
        val normalized = normalizeBalanceText(pendingText, parsed)
        val current = _stats.value
        if (current.pendingBalanceText == normalized && current.pendingBalanceUsd == parsed) return
        _stats.value = current.copy(
            pendingBalanceText = normalized,
            pendingBalanceUsd = parsed
        )
        scope.launch {
            context.prSocialDataStore.edit {
                it[Keys.PENDING_BALANCE] = normalized
                it[Keys.PENDING_BALANCE_USD] = parsed.toString()
            }
        }
    }

    private fun parseUsdAmount(raw: String): Double? {
        val cleaned = raw.replace("$", "").replace(",", "").replace(" ", "").trim()
        val value = cleaned.toDoubleOrNull() ?: return null
        return if (value.isFinite() && value >= 0.0) value else null
    }

    private fun normalizeBalanceText(raw: String, parsed: Double): String {
        val cleaned = raw.replace(",", "").replace("\\s+".toRegex(), "").trim()
        return if (cleaned.startsWith("$") && cleaned.matches(Regex("^\\$\\d+(?:\\.\\d+)?$"))) {
            cleaned
        } else {
            String.format(Locale.US, "$%.4f", parsed)
        }
    }

    fun setAntiBanDelay(seconds: Int) {
        val clamped = seconds.coerceIn(3, 6)
        _stats.value = _stats.value.copy(antiBanDelaySec = clamped)
        scope.launch {
            context.prSocialDataStore.edit { it[Keys.ANTIBAN_DELAY] = clamped }
        }
    }

    fun setAlarmVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _stats.value = _stats.value.copy(alarmVolume = clamped)
        scope.launch {
            context.prSocialDataStore.edit { it[Keys.ALARM_VOLUME] = clamped }
        }
    }

    fun setSelectedHours(hours: Int) {
        _stats.value = _stats.value.copy(selectedHours = hours)
        scope.launch {
            context.prSocialDataStore.edit { it[Keys.SELECTED_HOURS] = hours }
        }
    }

    fun appendLog(message: String, isError: Boolean = false) {
        val entry = LogEntry(timeLabel(), message, isError)
        _logs.value = (listOf(entry) + _logs.value).take(120)
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    private fun parseHistory(raw: String?): List<DailyStatPoint> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                DailyStatPoint(
                    date = obj.optString("date"),
                    tasks = obj.optInt("tasks"),
                    earningsUsd = obj.optDouble("earningsUsd", 0.0)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeHistory(list: List<DailyStatPoint>): String {
        val arr = JSONArray()
        for (item in list) {
            arr.put(
                JSONObject().apply {
                    put("date", item.date)
                    put("tasks", item.tasks)
                    put("earningsUsd", item.earningsUsd)
                }
            )
        }
        return arr.toString()
    }

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: StatsRepository? = null

        fun getInstance(context: Context): StatsRepository {
            return instance ?: synchronized(this) {
                instance ?: StatsRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
