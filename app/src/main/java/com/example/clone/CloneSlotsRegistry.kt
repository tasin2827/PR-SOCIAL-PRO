package com.example.clone

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

object CloneSlotsRegistry {

    private val workerClasses: List<Class<out BaseCloneWorkerService>> = listOf(
        CloneWorkerService1::class.java,
        CloneWorkerService2::class.java,
        CloneWorkerService3::class.java,
        CloneWorkerService4::class.java,
        CloneWorkerService5::class.java,
        CloneWorkerService6::class.java,
        CloneWorkerService7::class.java,
        CloneWorkerService8::class.java,
        CloneWorkerService9::class.java,
        CloneWorkerService10::class.java,
        CloneWorkerService11::class.java,
        CloneWorkerService12::class.java,
        CloneWorkerService13::class.java,
        CloneWorkerService14::class.java,
        CloneWorkerService15::class.java,
        CloneWorkerService16::class.java,
        CloneWorkerService17::class.java,
        CloneWorkerService18::class.java,
        CloneWorkerService19::class.java,
        CloneWorkerService20::class.java,
        CloneWorkerService21::class.java,
        CloneWorkerService22::class.java,
        CloneWorkerService23::class.java,
        CloneWorkerService24::class.java,
        CloneWorkerService25::class.java,
        CloneWorkerService26::class.java,
        CloneWorkerService27::class.java,
        CloneWorkerService28::class.java,
        CloneWorkerService29::class.java,
        CloneWorkerService30::class.java
    )

    private val workspaceClasses: List<Class<out BaseCloneWorkspaceActivity>> = listOf(
        CloneWorkspaceActivity1::class.java,
        CloneWorkspaceActivity2::class.java,
        CloneWorkspaceActivity3::class.java,
        CloneWorkspaceActivity4::class.java,
        CloneWorkspaceActivity5::class.java,
        CloneWorkspaceActivity6::class.java,
        CloneWorkspaceActivity7::class.java,
        CloneWorkspaceActivity8::class.java,
        CloneWorkspaceActivity9::class.java,
        CloneWorkspaceActivity10::class.java,
        CloneWorkspaceActivity11::class.java,
        CloneWorkspaceActivity12::class.java,
        CloneWorkspaceActivity13::class.java,
        CloneWorkspaceActivity14::class.java,
        CloneWorkspaceActivity15::class.java,
        CloneWorkspaceActivity16::class.java,
        CloneWorkspaceActivity17::class.java,
        CloneWorkspaceActivity18::class.java,
        CloneWorkspaceActivity19::class.java,
        CloneWorkspaceActivity20::class.java,
        CloneWorkspaceActivity21::class.java,
        CloneWorkspaceActivity22::class.java,
        CloneWorkspaceActivity23::class.java,
        CloneWorkspaceActivity24::class.java,
        CloneWorkspaceActivity25::class.java,
        CloneWorkspaceActivity26::class.java,
        CloneWorkspaceActivity27::class.java,
        CloneWorkspaceActivity28::class.java,
        CloneWorkspaceActivity29::class.java,
        CloneWorkspaceActivity30::class.java
    )

    fun workerClass(slotId: Int): Class<out BaseCloneWorkerService> =
        workerClasses[(slotId - 1).coerceIn(0, MAX_CLONE_SLOTS - 1)]

    fun workspaceClass(slotId: Int): Class<out BaseCloneWorkspaceActivity> =
        workspaceClasses[(slotId - 1).coerceIn(0, MAX_CLONE_SLOTS - 1)]

    fun launchWorkspace(context: Context, slotId: Int) {
        val intent = Intent(context, workspaceClass(slotId)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun startCloneService(context: Context, slotId: Int, hours: Int) {
        val intent = Intent(context, workerClass(slotId)).apply {
            action = BaseCloneWorkerService.ACTION_START
            putExtra(BaseCloneWorkerService.EXTRA_HOURS, hours)
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun stopCloneService(context: Context, slotId: Int, reason: String) {
        val intent = Intent(context, workerClass(slotId)).apply {
            action = BaseCloneWorkerService.ACTION_STOP
            putExtra(BaseCloneWorkerService.EXTRA_STOP_REASON, reason)
        }
        runCatching { context.startService(intent) }
    }

    fun stopAllClones(context: Context, reason: String) {
        CloneProfileRepository.loadProfiles(context).forEach { profile ->
            stopCloneService(context, profile.slotId, reason)
        }
    }
}
