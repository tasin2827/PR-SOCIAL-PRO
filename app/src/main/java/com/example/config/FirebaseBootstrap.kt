package com.example.config

import android.content.Context
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

object FirebaseBootstrap {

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
            val dbId = context.applicationContext.getString(R.string.firestore_database_id).trim()
            if (dbId.isBlank() || dbId == "(default)") {
                FirebaseFirestore.getInstance()
            } else {
                FirebaseFirestore.getInstance(dbId)
            }
        }
    } catch (_: Exception) {
        null
    }
}
