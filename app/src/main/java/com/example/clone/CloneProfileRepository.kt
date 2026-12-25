package com.example.clone

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CloneRuntimeState(
    val slotId: Int,
    val shouldBeRunning: Boolean = false,
    val isNonStop: Boolean = false,
    val endAtMs: Long = 0L,
    val selectedHours: Int = 4,
    val followsDone: Int = 0,
    val balanceText: String = "$0.0000",
    val followTimestampsMs: List<Long> = emptyList(),
    val lastStopReason: String = "",
    val lastStopTimeLabel: String = ""
)

/**
 * Multi-process safe atomic JSON storage in filesDir (NEVER SharedPreferences across processes!).
 */
object CloneProfileRepository {
    private const val PROFILES_FILE = "clone_profiles.json"
    private const val ONE_HOUR_MS = 3_600_000L
    private val fileLock = Any()

    private fun profilesFile(context: Context): File = File(context.applicationContext.filesDir, PROFILES_FILE)
    private fun statusFile(context: Context, slotId: Int): File =
        File(context.applicationContext.filesDir, "clone_status_$slotId.json")
    private fun runtimeFile(context: Context, slotId: Int): File =
        File(context.applicationContext.filesDir, "clone_runtime_$slotId.json")

    internal fun atomicWriteText(target: File, content: String) {
        synchronized(fileLock) {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(content, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    internal fun readTextSafe(target: File): String? {
        return synchronized(fileLock) {
            try {
                if (target.exists()) target.readText(Charsets.UTF_8) else null
            } catch (_: Exception) {
                null
            }
        }
    }

    fun loadProfiles(context: Context): List<CloneProfile> {
        val raw = readTextSafe(profilesFile(context)) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val slotId = o.optInt("slotId", -1)
                if (slotId !in 1..MAX_CLONE_SLOTS) return@mapNotNull null
                val sObj = o.optJSONObject("settings")
                val settings = if (sObj != null) {
                    CloneExtraSettings(
                        userAgentPresetId = sObj.optString("userAgentPresetId", UserAgentPresets.ID_DEVICE_DEFAULT),
                        customUserAgent = sObj.optString("customUserAgent", ""),
                        humanTouchEnabled = sObj.optBoolean("humanTouchEnabled", true),
                        hourlyFollowLimit = sObj.optInt("hourlyFollowLimit", 30),
                        smartIgCooldownEnabled = sObj.optBoolean("smartIgCooldownEnabled", true),
                        speedId = sObj.optString("speedId", "FAST")
                    )
                } else {
                    CloneExtraSettings()
                }
                CloneProfile(
                    slotId = slotId,
                    name = o.optString("name", "Clone #$slotId").ifBlank { "Clone #$slotId" },
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    settings = settings
                )
            }.sortedBy { it.slotId }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveProfiles(context: Context, profiles: List<CloneProfile>) {
        val arr = JSONArray()
        profiles.sortedBy { it.slotId }.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("slotId", p.slotId)
                    put("name", p.name)
                    put("createdAtMs", p.createdAtMs)
                    put("settings", JSONObject().apply {
                        put("userAgentPresetId", p.settings.userAgentPresetId)
                        put("customUserAgent", p.settings.customUserAgent)
                        put("humanTouchEnabled", p.settings.humanTouchEnabled)
                        put("hourlyFollowLimit", p.settings.hourlyFollowLimit)
                        put("smartIgCooldownEnabled", p.settings.smartIgCooldownEnabled)
                        put("speedId", p.settings.speedId)
                    })
                }
            )
        }
        atomicWriteText(profilesFile(context), arr.toString())
    }

    fun getProfile(context: Context, slotId: Int): CloneProfile? =
        loadProfiles(context).firstOrNull { it.slotId == slotId }

    fun createClone(context: Context, customName: String? = null): CloneProfile? {
        val existing = loadProfiles(context).toMutableList()
        if (existing.size >= MAX_CLONE_SLOTS) return null
        val usedSlots = existing.map { it.slotId }.toSet()
        val nextSlot = (1..MAX_CLONE_SLOTS).firstOrNull { it !in usedSlots } ?: return null
        val profile = CloneProfile(
            slotId = nextSlot,
            name = customName?.trim()?.takeIf { it.isNotBlank() } ?: "Clone #$nextSlot",
            createdAtMs = System.currentTimeMillis(),
            settings = CloneExtraSettings()
        )
        existing.add(profile)
        saveProfiles(context, existing)
        writeStatus(
            context,
            CloneLiveStatus(
                slotId = nextSlot,
                isRunning = false,
                isProxyRequired = false,
                stateLabel = "Stopped",
                stepText = "Ready • Direct IP",
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return profile
    }

    fun renameClone(context: Context, slotId: Int, newName: String) {
        val clean = newName.trim().ifBlank { "Clone #$slotId" }
        val updated = loadProfiles(context).map {
            if (it.slotId == slotId) it.copy(name = clean) else it
        }
        saveProfiles(context, updated)
    }

    fun updateSettings(context: Context, slotId: Int, settings: CloneExtraSettings) {
        val updated = loadProfiles(context).map {
            if (it.slotId == slotId) it.copy(settings = settings) else it
        }
        saveProfiles(context, updated)
    }

    fun deleteClone(context: Context, slotId: Int) {
        // Stop :cloneN service cleanly first
        runCatching { CloneSlotsRegistry.stopCloneService(context, slotId, "Clone deleted by user") }

        val updated = loadProfiles(context).filterNot { it.slotId == slotId }
        saveProfiles(context, updated)

        // Delete per-clone JSON configs
        runCatching { statusFile(context, slotId).delete() }
        runCatching { runtimeFile(context, slotId).delete() }
        CloneProxyRepository.deleteProxy(context, slotId)

        // Wipe isolated WebView data directory app_webview_pr_clone_$slotId
        runCatching {
            val dataDir = context.applicationContext.dataDir
            File(dataDir, "app_webview_pr_clone_$slotId").deleteRecursively()
            File(dataDir, "cache/WebView_pr_clone_$slotId").deleteRecursively()
        }
    }

    fun writeStatus(context: Context, status: CloneLiveStatus) {
        val json = JSONObject().apply {
            put("slotId", status.slotId)
            put("isRunning", status.isRunning)
            put("isProxyRequired", status.isProxyRequired)
            put("isProxyDown", status.isProxyDown)
            put("stateLabel", status.stateLabel)
            put("stepText", status.stepText)
            put("followsDone", status.followsDone)
            put("balanceText", status.balanceText)
            put("verifiedIp", status.verifiedIp)
            put("countryCode", status.countryCode)
            put("countryFlag", status.countryFlag)
            put("lastStopReason", status.lastStopReason)
            put("lastStopTimeLabel", status.lastStopTimeLabel)
            put("remainingTimerMs", status.remainingTimerMs)
            put("isNonStop", status.isNonStop)
            put("updatedAtMs", status.updatedAtMs)
        }
        atomicWriteText(statusFile(context, status.slotId), json.toString())
    }

    fun readStatus(context: Context, slotId: Int): CloneLiveStatus {
        val raw = readTextSafe(statusFile(context, slotId))
        val proxyCfg = CloneProxyRepository.loadProxy(context, slotId)
        val proxyOn = proxyCfg.proxyEnabled
        val proxyReady = !proxyOn || proxyCfg.isConfigured()
        if (raw.isNullOrBlank()) {
            return CloneLiveStatus(
                slotId = slotId,
                isRunning = false,
                isProxyRequired = false,
                isProxyDown = proxyOn && !proxyReady,
                stateLabel = "Stopped",
                stepText = if (proxyOn) "Ready • Proxy" else "Ready • Direct IP",
                verifiedIp = if (proxyOn) proxyCfg.verifiedIp else "",
                countryCode = if (proxyOn) proxyCfg.verifiedCountryCode.ifBlank { if (proxyCfg.type == CloneProxyType.NORD_VPN) proxyCfg.nordCountryCode else "" } else "",
                countryFlag = if (proxyOn) countryCodeToFlag(proxyCfg.verifiedCountryCode.ifBlank { if (proxyCfg.type == CloneProxyType.NORD_VPN) proxyCfg.nordCountryCode else "" }) else ""
            )
        }
        return try {
            val o = JSONObject(raw)
            val isRunning = o.optBoolean("isRunning", false)
            val updatedAt = o.optLong("updatedAtMs", 0L)
            val freshRunning = isRunning && (System.currentTimeMillis() - updatedAt < 20_000L || readRuntime(context, slotId).shouldBeRunning)
            val isProxyDown = proxyOn && o.optBoolean("isProxyDown", false)
            val stateLabel = when {
                isProxyDown && freshRunning -> "Proxy Down"
                freshRunning -> "Running"
                else -> o.optString("stateLabel", "Stopped").ifBlank { "Stopped" }
            }
            val code = if (proxyOn) o.optString("countryCode").ifBlank { proxyCfg.verifiedCountryCode } else ""
            CloneLiveStatus(
                slotId = slotId,
                isRunning = freshRunning,
                isProxyRequired = false,
                isProxyDown = isProxyDown,
                stateLabel = stateLabel,
                stepText = o.optString("stepText", "Ready"),
                followsDone = o.optInt("followsDone", 0),
                balanceText = o.optString("balanceText", "$0.0000"),
                verifiedIp = if (proxyOn) o.optString("verifiedIp").ifBlank { proxyCfg.verifiedIp } else "",
                countryCode = code,
                countryFlag = if (proxyOn) o.optString("countryFlag").ifBlank { countryCodeToFlag(code) } else "",
                lastStopReason = o.optString("lastStopReason", ""),
                lastStopTimeLabel = o.optString("lastStopTimeLabel", ""),
                remainingTimerMs = o.optLong("remainingTimerMs", 0L),
                isNonStop = o.optBoolean("isNonStop", false),
                updatedAtMs = updatedAt
            )
        } catch (_: Exception) {
            CloneLiveStatus(slotId = slotId, isProxyRequired = false)
        }
    }

    fun readRuntime(context: Context, slotId: Int): CloneRuntimeState {
        val raw = readTextSafe(runtimeFile(context, slotId)) ?: return CloneRuntimeState(slotId = slotId)
        return try {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("followTimestampsMs")
            val now = System.currentTimeMillis()
            val cutoff = now - ONE_HOUR_MS
            val ts = if (arr != null) {
                (0 until arr.length()).mapNotNull { i ->
                    arr.optLong(i, -1L).takeIf { it > cutoff && it <= now + 60_000L }
                }.sorted()
            } else {
                emptyList()
            }
            CloneRuntimeState(
                slotId = slotId,
                shouldBeRunning = o.optBoolean("shouldBeRunning", false),
                isNonStop = o.optBoolean("isNonStop", false),
                endAtMs = o.optLong("endAtMs", 0L),
                selectedHours = o.optInt("selectedHours", 4),
                followsDone = o.optInt("followsDone", 0),
                balanceText = o.optString("balanceText", "$0.0000"),
                followTimestampsMs = ts,
                lastStopReason = o.optString("lastStopReason", ""),
                lastStopTimeLabel = o.optString("lastStopTimeLabel", "")
            )
        } catch (_: Exception) {
            CloneRuntimeState(slotId = slotId)
        }
    }

    fun writeRuntime(context: Context, state: CloneRuntimeState) {
        val arr = JSONArray()
        val now = System.currentTimeMillis()
        val cutoff = now - ONE_HOUR_MS
        state.followTimestampsMs.filter { it > cutoff }.forEach { arr.put(it) }
        val json = JSONObject().apply {
            put("slotId", state.slotId)
            put("shouldBeRunning", state.shouldBeRunning)
            put("isNonStop", state.isNonStop)
            put("endAtMs", state.endAtMs)
            put("selectedHours", state.selectedHours)
            put("followsDone", state.followsDone)
            put("balanceText", state.balanceText)
            put("followTimestampsMs", arr)
            put("lastStopReason", state.lastStopReason)
            put("lastStopTimeLabel", state.lastStopTimeLabel)
        }
        atomicWriteText(runtimeFile(context, state.slotId), json.toString())
    }

    fun recordStopReason(context: Context, slotId: Int, reason: String) {
        val cur = readRuntime(context, slotId)
        val label = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        writeRuntime(
            context,
            cur.copy(
                shouldBeRunning = false,
                isNonStop = false,
                endAtMs = 0L,
                lastStopReason = reason,
                lastStopTimeLabel = label
            )
        )
    }

    fun isPersistedRunning(context: Context, slotId: Int): Boolean =
        readRuntime(context, slotId).shouldBeRunning
}
