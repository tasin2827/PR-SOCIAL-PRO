package com.example.service

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StopDiagnosticSnapshot(
    val shortLine: String,
    val detailText: String,
    val fullReport: String,
    val isUnexpected: Boolean,
    val timestampMs: Long
)

object StopDiagnostics {
    private const val PREFS_NAME = "stop_diag"
    private const val KEY_LAST_STOP_REASON = "last_stop_reason"
    private const val KEY_LAST_STOP_FRAMES = "last_stop_frames"
    private const val KEY_LAST_STOP_TIME = "last_stop_time"
    private const val KEY_LAST_STOP_TS = "last_stop_ts"
    private const val KEY_LAST_STOP_UNEXPECTED = "last_stop_unexpected"
    private const val KEY_LAST_OS_EXIT_REASON = "last_os_exit_reason"
    private const val KEY_LAST_OS_EXIT_DESC = "last_os_exit_desc"
    private const val KEY_LAST_OS_EXIT_MEM = "last_os_exit_mem"
    private const val KEY_LAST_OS_EXIT_TS = "last_os_exit_ts"
    private const val KEY_LAST_OS_EXIT_TIME = "last_os_exit_time"
    private const val KEY_RING_BUFFER = "ring_buffer"
    private const val MAX_EVENTS = 15

    private val lock = Any()

    private fun timeNow(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun captureCallerFrames(): String {
        return try {
            val frames = Throwable().stackTrace
                .filter { ste ->
                    val cls = ste.className.orEmpty()
                    val fn = ste.fileName.orEmpty()
                    !cls.contains("StopDiagnostics") &&
                        !(cls.endsWith("PrSocialEngine") && (ste.methodName == "stopEngine" || ste.methodName == "stop")) &&
                        fn.isNotBlank()
                }
                .take(2)
                .map { ste ->
                    val name = ste.fileName ?: ste.className.substringAfterLast('.')
                    "$name:${ste.lineNumber}"
                }
            if (frames.isEmpty()) "unknown" else frames.joinToString(" -> ")
        } catch (_: Throwable) {
            "unknown"
        }
    }

    fun recordEvent(context: Context, event: String, detail: String = "") {
        synchronized(lock) {
            try {
                val p = prefs(context)
                val tsLabel = timeNow()
                val entry = if (detail.isBlank()) "[$tsLabel] $event" else "[$tsLabel] $event: $detail"
                val arr = try {
                    JSONArray(p.getString(KEY_RING_BUFFER, "[]"))
                } catch (_: Throwable) {
                    JSONArray()
                }
                arr.put(entry)
                val trimmed = JSONArray()
                val startIdx = (arr.length() - MAX_EVENTS).coerceAtLeast(0)
                for (i in startIdx until arr.length()) {
                    trimmed.put(arr.getString(i))
                }
                p.edit()
                    .putString(KEY_RING_BUFFER, trimmed.toString())
                    .commit()
            } catch (_: Throwable) {
            }
        }
    }

    fun recordStopCalled(context: Context, reason: String, isExpected: Boolean = false) {
        synchronized(lock) {
            try {
                val cleanReason = reason.trim().ifBlank { "Unspecified stop" }
                val frames = captureCallerFrames()
                val nowMs = System.currentTimeMillis()
                val tsLabel = timeNow()
                val p = prefs(context)

                val arr = try {
                    JSONArray(p.getString(KEY_RING_BUFFER, "[]"))
                } catch (_: Throwable) {
                    JSONArray()
                }
                arr.put("[$tsLabel] STOP_CALLED($cleanReason @ $frames)")
                val trimmed = JSONArray()
                val startIdx = (arr.length() - MAX_EVENTS).coerceAtLeast(0)
                for (i in startIdx until arr.length()) {
                    trimmed.put(arr.getString(i))
                }

                p.edit()
                    .putString(KEY_LAST_STOP_REASON, cleanReason)
                    .putString(KEY_LAST_STOP_FRAMES, frames)
                    .putString(KEY_LAST_STOP_TIME, tsLabel)
                    .putLong(KEY_LAST_STOP_TS, nowMs)
                    .putBoolean(KEY_LAST_STOP_UNEXPECTED, !isExpected)
                    .putString(KEY_RING_BUFFER, trimmed.toString())
                    .commit()
            } catch (_: Throwable) {
            }
        }
    }

    fun captureHistoricalExitIfUnexpected(context: Context, serviceRunning: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (serviceRunning) return
        if (!AutomationForegroundService.isPersistedRunning(context)) return

        synchronized(lock) {
            try {
                val am = context.applicationContext.getSystemService(ActivityManager::class.java) ?: return
                val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 3)
                val latest = exits.firstOrNull() ?: return
                val p = prefs(context)
                val prevTs = p.getLong(KEY_LAST_OS_EXIT_TS, 0L)
                if (latest.timestamp <= prevTs) return

                val reasonName = mapExitReason(latest.reason)
                val desc = latest.description?.trim().orEmpty().take(180)
                val pssMb = latest.pss / 1024L
                val rssMb = latest.rss / 1024L
                val memInfo = "pss=${pssMb}MB rss=${rssMb}MB"
                val exitTimeLabel = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(latest.timestamp))

                val arr = try {
                    JSONArray(p.getString(KEY_RING_BUFFER, "[]"))
                } catch (_: Throwable) {
                    JSONArray()
                }
                arr.put("[$exitTimeLabel] OS_EXIT($reasonName | $memInfo${if (desc.isNotBlank()) " | $desc" else ""})")
                val trimmed = JSONArray()
                val startIdx = (arr.length() - MAX_EVENTS).coerceAtLeast(0)
                for (i in startIdx until arr.length()) {
                    trimmed.put(arr.getString(i))
                }

                p.edit()
                    .putString(KEY_LAST_OS_EXIT_REASON, reasonName)
                    .putString(KEY_LAST_OS_EXIT_DESC, desc)
                    .putString(KEY_LAST_OS_EXIT_MEM, memInfo)
                    .putLong(KEY_LAST_OS_EXIT_TS, latest.timestamp)
                    .putString(KEY_LAST_OS_EXIT_TIME, exitTimeLabel)
                    .putBoolean(KEY_LAST_STOP_UNEXPECTED, true)
                    .putString(KEY_RING_BUFFER, trimmed.toString())
                    .commit()
            } catch (_: Throwable) {
            }
        }
    }

    fun getDiagnosticSnapshot(context: Context): StopDiagnosticSnapshot? {
        return try {
            val p = prefs(context)
            val isUnexpected = p.getBoolean(KEY_LAST_STOP_UNEXPECTED, false)
            val stopReason = p.getString(KEY_LAST_STOP_REASON, "").orEmpty()
            val stopFrames = p.getString(KEY_LAST_STOP_FRAMES, "").orEmpty()
            val stopTime = p.getString(KEY_LAST_STOP_TIME, "").orEmpty()
            val stopTs = p.getLong(KEY_LAST_STOP_TS, 0L)

            val osReason = p.getString(KEY_LAST_OS_EXIT_REASON, "").orEmpty()
            val osDesc = p.getString(KEY_LAST_OS_EXIT_DESC, "").orEmpty()
            val osMem = p.getString(KEY_LAST_OS_EXIT_MEM, "").orEmpty()
            val osTime = p.getString(KEY_LAST_OS_EXIT_TIME, "").orEmpty()
            val osTs = p.getLong(KEY_LAST_OS_EXIT_TS, 0L)

            if (!isUnexpected && osReason.isBlank()) return null

            val osIsNewer = osTs > 0L && osTs >= stopTs
            val primaryLabel = if (osIsNewer && osReason.isNotBlank()) {
                "$osReason • $osMem"
            } else if (stopReason.isNotBlank()) {
                val frameShort = stopFrames.substringBefore(" -> ").ifBlank { "unknown" }
                "$stopReason • $frameShort"
            } else if (osReason.isNotBlank()) {
                "$osReason • $osMem"
            } else {
                return null
            }

            val eventsList = mutableListOf<String>()
            val arr = try {
                JSONArray(p.getString(KEY_RING_BUFFER, "[]"))
            } catch (_: Throwable) {
                JSONArray()
            }
            for (i in 0 until arr.length()) {
                eventsList.add(arr.optString(i))
            }

            val detail = buildString {
                if (osReason.isNotBlank()) {
                    append("OS Exit ($osTime): $osReason ($osMem)")
                    if (osDesc.isNotBlank()) append("\nExit Info: $osDesc")
                }
                if (stopReason.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append("Kotlin Stop ($stopTime): $stopReason")
                    if (stopFrames.isNotBlank()) append("\nCaller: $stopFrames")
                }
            }

            val report = buildString {
                appendLine("=== PR Social Pro Stop Diagnostic ===")
                if (detail.isNotBlank()) appendLine(detail)
                appendLine("--- Last $MAX_EVENTS Lifecycle Events ---")
                eventsList.forEach { appendLine(it) }
            }.trim()

            StopDiagnosticSnapshot(
                shortLine = "Last Stop: $primaryLabel",
                detailText = detail,
                fullReport = report,
                isUnexpected = isUnexpected,
                timestampMs = maxOf(stopTs, osTs)
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun mapExitReason(code: Int): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        when (code) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "REASON_LOW_MEMORY"
            ApplicationExitInfo.REASON_CRASH -> "REASON_CRASH"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "REASON_CRASH_NATIVE"
            ApplicationExitInfo.REASON_ANR -> "REASON_ANR"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "REASON_EXCESSIVE_RESOURCE_USAGE"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "REASON_USER_REQUESTED"
            ApplicationExitInfo.REASON_USER_STOPPED -> "REASON_USER_STOPPED"
            ApplicationExitInfo.REASON_SIGNALED -> "REASON_SIGNALED"
            ApplicationExitInfo.REASON_EXIT_SELF -> "REASON_EXIT_SELF"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "REASON_INITIALIZATION_FAILURE"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "REASON_PERMISSION_CHANGE"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "REASON_DEPENDENCY_DIED"
            ApplicationExitInfo.REASON_FREEZER -> "REASON_FREEZER"
            ApplicationExitInfo.REASON_OTHER -> "REASON_OTHER"
            else -> "REASON_UNKNOWN($code)"
        }
    } else {
        "REASON_UNKNOWN($code)"
    }
}
