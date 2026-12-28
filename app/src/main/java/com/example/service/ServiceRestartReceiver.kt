package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class ServiceRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        try {
            val prefs = context.getSharedPreferences(AutomationForegroundService.PREFS_RUN, Context.MODE_PRIVATE)
            val shouldBeRunning = prefs.getBoolean(
                AutomationForegroundService.KEY_SHOULD_BE_RUNNING,
                prefs.getBoolean("is_active", false)
            )
            if (!shouldBeRunning) return

            val isNonStop = prefs.getBoolean(AutomationForegroundService.KEY_IS_NON_STOP, false)
            val endAtMs = prefs.getLong(
                AutomationForegroundService.KEY_HOUR_END_TIME_MS,
                prefs.getLong("end_at_ms", 0L)
            )
            val timerOk = isNonStop || endAtMs == 0L || endAtMs > System.currentTimeMillis()
            if (!timerOk) {
                StopDiagnostics.recordEvent(context, "RESTART_SKIPPED", "Finite hour timer expired")
                return
            }

            StopDiagnostics.recordEvent(context, "RESUME_AFTER_KILL", "AlarmManager restart triggered")
            val restartIntent = Intent(context, AutomationForegroundService::class.java)
            ContextCompat.startForegroundService(context, restartIntent)
        } catch (e: Exception) {
            StopDiagnostics.recordEvent(
                context,
                "RESTART_BLOCKED",
                "${e::class.java.simpleName}: ${e.message.orEmpty().take(120)}"
            )
        }
    }
}
