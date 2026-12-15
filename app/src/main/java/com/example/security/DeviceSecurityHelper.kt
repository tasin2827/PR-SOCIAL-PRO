package com.example.security

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaDrm
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.example.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class CloneCheckResult(
    val isSafe: Boolean,
    val reason: String? = null
)

object DeviceSecurityHelper {

    private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)

    private val CLONER_SIGNATURES = listOf(
        "parallel",
        "dualspace",
        "virtual",
        "exposed",
        "lbe",
        "cloner",
        "shelter",
        "island",
        "sandhook"
    )

    fun verifyAppIntegrity(context: Context): CloneCheckResult {
        return CloneCheckResult(isSafe = true)
    }

    private fun scanProcMaps(): String? {
        return try {
            val mapsFile = File("/proc/self/maps")
            if (!mapsFile.exists() || !mapsFile.canRead()) return null
            mapsFile.bufferedReader().useLines { lines ->
                for (line in lines) {
                    val lower = line.lowercase()
                    for (sig in CLONER_SIGNATURES) {
                        if (lower.contains(sig)) {
                            return sig
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("HardwareIds")
    fun getHardwareDeviceId(context: Context): String {
        return try {
            val widevineId = readWidevineId()
            val androidId = try {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
            } catch (_: Exception) {
                ""
            }

            val rawFingerprint = buildString {
                append(widevineId)
                append("|")
                append(androidId)
                append("|")
                append(Build.BRAND)
                append("|")
                append(Build.MODEL)
                append("|")
                append(Build.HARDWARE)
                append("|")
                append(Build.BOARD)
            }

            val digest = MessageDigest.getInstance("SHA-256").digest(rawFingerprint.toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
            "hw_$hex"
        } catch (e: Exception) {
            "hw_fallback_device_id"
        }
    }

    private fun readWidevineId(): String {
        var mediaDrm: MediaDrm? = null
        return try {
            mediaDrm = MediaDrm(WIDEVINE_UUID)
            val bytes = mediaDrm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID)
            bytes.joinToString("") { "%02x".format(it) }
        } catch (_: Throwable) {
            "no_drm"
        } finally {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    mediaDrm?.close()
                } else {
                    @Suppress("DEPRECATION")
                    mediaDrm?.release()
                }
            } catch (_: Exception) {
            }
        }
    }
}
