package com.example.config

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import java.io.File

object FirebaseBootstrap {

    private val firestoreLock = Any()
    private val configuredSecondaryDbIds = mutableSetOf<String>()

    private fun currentProcessName(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val name = runCatching { Application.getProcessName() }.getOrNull()
            if (!name.isNullOrBlank()) return name
        }
        val procFile = runCatching {
            File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n', '\r')
        }.getOrNull()
        if (!procFile.isNullOrBlank()) return procFile
        return runCatching {
            val pid = Process.myPid()
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName.orEmpty()
        }.getOrDefault("")
    }

    fun isMainProcess(context: Context): Boolean {
        val appCtx = context.applicationContext
        val name = currentProcessName(appCtx)
        if (name.isBlank()) return true
        return !name.contains(':') && name == appCtx.packageName
    }

    fun ensureInitialized(context: Context): Boolean {
        val appCtx = context.applicationContext
        return try {
            val targetProjectId = appCtx.getString(R.string.firebase_project_id).trim()
            val existing = FirebaseApp.getApps(appCtx).firstOrNull {
                it.name == FirebaseApp.DEFAULT_APP_NAME
            }
            if (existing != null) {
                if (targetProjectId.isEmpty() || existing.options.projectId == targetProjectId) {
                    return true
                }
                try {
                    existing.delete()
                } catch (_: Exception) {
                }
            }

            val apiKey = appCtx.getString(R.string.firebase_api_key).trim()
            val appId = appCtx.getString(R.string.firebase_app_id).trim()
            val storageBucket = appCtx.getString(R.string.firebase_storage_bucket).trim()
            val senderId = appCtx.getString(R.string.firebase_sender_id).trim()

            if (apiKey.isNotEmpty() && appId.isNotEmpty() && targetProjectId.isNotEmpty()) {
                val options = FirebaseOptions.Builder()
                    .setApiKey(apiKey)
                    .setApplicationId(appId)
                    .setProjectId(targetProjectId)
                    .apply {
                        if (storageBucket.isNotEmpty()) setStorageBucket(storageBucket)
                        if (senderId.isNotEmpty()) setGcmSenderId(senderId)
                    }
                    .build()
                return FirebaseApp.initializeApp(appCtx, options) != null
            }

            FirebaseApp.initializeApp(appCtx) != null
        } catch (_: Exception) {
            try {
                FirebaseApp.getApps(appCtx).isNotEmpty()
            } catch (_: Exception) {
                false
            }
        }
    }

    fun auth(context: Context): FirebaseAuth? = try {
        if (ensureInitialized(context)) FirebaseAuth.getInstance() else null
    } catch (_: Exception) {
        null
    }

    fun firestore(context: Context): FirebaseFirestore? = try {
        if (!ensureInitialized(context)) {
            null
        } else {
            val appCtx = context.applicationContext
            val dbId = appCtx.getString(R.string.firestore_database_id).trim()
            val dbKey = if (dbId.isBlank() || dbId == "(default)") "(default)" else dbId
            synchronized(firestoreLock) {
                val db = if (dbKey == "(default)") {
                    FirebaseFirestore.getInstance()
                } else {
                    FirebaseFirestore.getInstance(dbKey)
                }
                // Secondary processes (:clone1..:clone30) MUST use in-memory cache so they never
                // collide with the main process's exclusive SQLite offline persistence lock.
                if (!isMainProcess(appCtx) && dbKey !in configuredSecondaryDbIds) {
                    try {
                        db.firestoreSettings = FirebaseFirestoreSettings.Builder()
                            .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                            .build()
                    } catch (_: IllegalStateException) {
                        // Settings already locked by an earlier call in this process.
                    }
                    configuredSecondaryDbIds.add(dbKey)
                }
                db
            }
        }
    } catch (_: Exception) {
        null
    }
}
