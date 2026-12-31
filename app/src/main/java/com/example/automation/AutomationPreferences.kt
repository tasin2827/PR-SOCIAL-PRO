package com.example.automation

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

enum class AutomationSpeed(
    val id: String,
    val label: String,
    val subtitle: String,
    val clickMinMs: Long,
    val clickMaxMs: Long,
    val followMinMs: Long,
    val followMaxMs: Long
) {
    FAST(
        id = "FAST",
        label = "Fast",
        subtitle = "850–950ms clicks • 4–5s follow wait",
        clickMinMs = 850L,
        clickMaxMs = 950L,
        followMinMs = 4200L,
        followMaxMs = 5000L
    ),
    NORMAL(
        id = "NORMAL",
        label = "Normal (Human)",
        subtitle = "1.0–1.35s clicks • 4.5–6s follow wait",
        clickMinMs = 1000L,
        clickMaxMs = 1350L,
        followMinMs = 4500L,
        followMaxMs = 6000L
    ),
    SAFE(
        id = "SAFE",
        label = "Safe (Slow)",
        subtitle = "1.4–2.0s clicks • 5.5–7.5s follow wait",
        clickMinMs = 1400L,
        clickMaxMs = 2000L,
        followMinMs = 5500L,
        followMaxMs = 7500L
    );

    fun nextClickDelayMs(): Long = Random.nextLong(clickMinMs, clickMaxMs + 1L)
    fun nextFollowDelayMs(): Long = Random.nextLong(followMinMs, followMaxMs + 1L)

    companion object {
        fun fromId(raw: String?): AutomationSpeed =
            entries.firstOrNull { it.id == raw } ?: FAST
    }
}

enum class SiteExecutionMode(
    val id: String,
    val label: String,
    val shortLabel: String
) {
    PR_SOCIAL_ONLY("PR_SOCIAL_ONLY", "PR Social Only", "PR Only"),
    FAMSUP_ONLY("FAMSUP_ONLY", "FamsUpTasks Only", "FamsUp Only"),
    BOTH_PARALLEL("BOTH_PARALLEL", "Both (Parallel)", "Both");

    fun includesPrSocial(): Boolean = this == PR_SOCIAL_ONLY || this == BOTH_PARALLEL
    fun includesFamsUp(): Boolean = this == FAMSUP_ONLY || this == BOTH_PARALLEL

    companion object {
        fun fromId(raw: String?): SiteExecutionMode =
            entries.firstOrNull { it.id == raw } ?: PR_SOCIAL_ONLY
    }
}

data class FamsUpTaskSettings(
    val siteMode: SiteExecutionMode = SiteExecutionMode.PR_SOCIAL_ONLY,
    val igFollowEnabled: Boolean = true,
    val ytSubLikeEnabled: Boolean = true,
    val xFollowEnabled: Boolean = true
) {
    fun hasAnyFamsUpTaskEnabled(): Boolean =
        igFollowEnabled || ytSubLikeEnabled || xFollowEnabled
}

data class HumanTouchUiSettings(
    val humanTouchEnabled: Boolean = true,
    val hourlyFollowLimit: Int = 30, // -1 = Unlimited
    val smartIgCooldownEnabled: Boolean = true,
    val speed: AutomationSpeed = AutomationSpeed.FAST,
    val recentFollowsLastHour: Int = 0
)

class AutomationPreferences private constructor(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("pr_social_human_touch_prefs", Context.MODE_PRIVATE)

    private val sitePrefs = context.applicationContext
        .getSharedPreferences("pr_fams_site_mode_prefs", Context.MODE_PRIVATE)

    private val lock = Any()
    private val followTimestamps = mutableListOf<Long>()

    private val _settings = MutableStateFlow(loadInitial())
    val settings: StateFlow<HumanTouchUiSettings> = _settings.asStateFlow()

    private val _famsUpSettings = MutableStateFlow(loadFamsUpSettings())
    val famsUpSettings: StateFlow<FamsUpTaskSettings> = _famsUpSettings.asStateFlow()

    companion object {
        val HOURLY_LIMIT_OPTIONS = listOf(15, 30, 45, 60, -1)
        private const val KEY_HUMAN_TOUCH = "human_touch_enabled"
        private const val KEY_HOURLY_LIMIT = "hourly_follow_limit"
        private const val KEY_SMART_IG_COOLDOWN = "smart_ig_cooldown_enabled"
        private const val KEY_SPEED = "automation_speed"
        private const val KEY_FOLLOW_TIMESTAMPS = "follow_timestamps_ms"
        private const val KEY_SITE_EXECUTION_MODE = "site_execution_mode"
        private const val KEY_FAMSUP_IG_ENABLED = "famsup_ig_enabled"
        private const val KEY_FAMSUP_YT_ENABLED = "famsup_yt_enabled"
        private const val KEY_FAMSUP_X_ENABLED = "famsup_x_enabled"
        private const val ONE_HOUR_MS = 3_600_000L

        @Volatile
        private var INSTANCE: AutomationPreferences? = null

        fun getInstance(context: Context): AutomationPreferences {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AutomationPreferences(context).also { INSTANCE = it }
            }
        }
    }

    private fun loadInitial(): HumanTouchUiSettings {
        val rawTs = prefs.getString(KEY_FOLLOW_TIMESTAMPS, "").orEmpty()
        val now = System.currentTimeMillis()
        val cutoff = now - ONE_HOUR_MS
        synchronized(lock) {
            followTimestamps.clear()
            rawTs.split(",")
                .mapNotNull { it.trim().toLongOrNull() }
                .filter { it > cutoff && it <= now + 60_000L }
                .sorted()
                .forEach { followTimestamps.add(it) }
        }
        return HumanTouchUiSettings(
            humanTouchEnabled = prefs.getBoolean(KEY_HUMAN_TOUCH, true),
            hourlyFollowLimit = prefs.getInt(KEY_HOURLY_LIMIT, 30),
            smartIgCooldownEnabled = prefs.getBoolean(KEY_SMART_IG_COOLDOWN, true),
            speed = AutomationSpeed.fromId(prefs.getString(KEY_SPEED, AutomationSpeed.FAST.id)),
            recentFollowsLastHour = followTimestamps.size
        )
    }

    fun setHumanTouchEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HUMAN_TOUCH, enabled).apply()
        refreshState()
    }

    fun setHourlyFollowLimit(limit: Int) {
        prefs.edit().putInt(KEY_HOURLY_LIMIT, limit).apply()
        refreshState()
    }

    fun setSmartIgCooldownEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SMART_IG_COOLDOWN, enabled).apply()
        refreshState()
    }

    fun setSpeed(speed: AutomationSpeed) {
        prefs.edit().putString(KEY_SPEED, speed.id).apply()
        refreshState()
    }

    private fun loadFamsUpSettings(): FamsUpTaskSettings {
        return FamsUpTaskSettings(
            siteMode = SiteExecutionMode.fromId(
                sitePrefs.getString(KEY_SITE_EXECUTION_MODE, SiteExecutionMode.PR_SOCIAL_ONLY.id)
            ),
            igFollowEnabled = sitePrefs.getBoolean(KEY_FAMSUP_IG_ENABLED, true),
            ytSubLikeEnabled = sitePrefs.getBoolean(KEY_FAMSUP_YT_ENABLED, true),
            xFollowEnabled = sitePrefs.getBoolean(KEY_FAMSUP_X_ENABLED, true)
        )
    }

    fun setSiteExecutionMode(mode: SiteExecutionMode) {
        sitePrefs.edit().putString(KEY_SITE_EXECUTION_MODE, mode.id).apply()
        _famsUpSettings.value = loadFamsUpSettings()
    }

    fun setFamsUpIgFollowEnabled(enabled: Boolean) {
        sitePrefs.edit().putBoolean(KEY_FAMSUP_IG_ENABLED, enabled).apply()
        _famsUpSettings.value = loadFamsUpSettings()
    }

    fun setFamsUpYtSubLikeEnabled(enabled: Boolean) {
        sitePrefs.edit().putBoolean(KEY_FAMSUP_YT_ENABLED, enabled).apply()
        _famsUpSettings.value = loadFamsUpSettings()
    }

    fun setFamsUpXFollowEnabled(enabled: Boolean) {
        sitePrefs.edit().putBoolean(KEY_FAMSUP_X_ENABLED, enabled).apply()
        _famsUpSettings.value = loadFamsUpSettings()
    }

    fun recordFollowCompleted(timestampMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            pruneLocked(timestampMs)
            followTimestamps.add(timestampMs)
            persistTimestampsLocked()
        }
        refreshState()
    }

    /**
     * Returns 0L when a follow slot is available, or remaining milliseconds until the oldest follow
     * in the sliding 60-minute window expires.
     */
    fun getHourlyCooldownWaitMs(nowMs: Long = System.currentTimeMillis()): Long {
        val limit = _settings.value.hourlyFollowLimit
        if (limit <= 0) return 0L
        synchronized(lock) {
            pruneLocked(nowMs)
            if (followTimestamps.size < limit) return 0L
            val oldest = followTimestamps.firstOrNull() ?: return 0L
            return ((oldest + ONE_HOUR_MS) - nowMs).coerceAtLeast(1_000L)
        }
    }

    fun refreshPrunedCount() {
        synchronized(lock) {
            val before = followTimestamps.size
            pruneLocked(System.currentTimeMillis())
            if (followTimestamps.size != before) {
                persistTimestampsLocked()
            }
        }
        refreshState()
    }

    fun clearHourlyFollowWindow() {
        synchronized(lock) {
            followTimestamps.clear()
            persistTimestampsLocked()
        }
        refreshState()
    }

    private fun pruneLocked(nowMs: Long) {
        val cutoff = nowMs - ONE_HOUR_MS
        while (followTimestamps.isNotEmpty() && followTimestamps.first() <= cutoff) {
            followTimestamps.removeAt(0)
        }
    }

    private fun persistTimestampsLocked() {
        prefs.edit().putString(KEY_FOLLOW_TIMESTAMPS, followTimestamps.joinToString(",")).apply()
    }

    private fun refreshState() {
        val count = synchronized(lock) {
            pruneLocked(System.currentTimeMillis())
            followTimestamps.size
        }
        _settings.value = HumanTouchUiSettings(
            humanTouchEnabled = prefs.getBoolean(KEY_HUMAN_TOUCH, true),
            hourlyFollowLimit = prefs.getInt(KEY_HOURLY_LIMIT, 30),
            smartIgCooldownEnabled = prefs.getBoolean(KEY_SMART_IG_COOLDOWN, true),
            speed = AutomationSpeed.fromId(prefs.getString(KEY_SPEED, AutomationSpeed.FAST.id)),
            recentFollowsLastHour = count
        )
    }
}
