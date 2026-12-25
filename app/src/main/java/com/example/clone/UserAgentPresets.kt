package com.example.clone

import android.content.Context
import android.webkit.WebSettings
import com.example.automation.WebViewManager

data class UserAgentPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val userAgent: String
)

object UserAgentPresets {
    const val ID_DEVICE_DEFAULT = "DEVICE_DEFAULT_CLEAN"
    const val ID_SAMSUNG_S24 = "SAMSUNG_S24"
    const val ID_PIXEL_8_PRO = "PIXEL_8_PRO"
    const val ID_XIAOMI_14 = "XIAOMI_14"
    const val ID_ONEPLUS_12 = "ONEPLUS_12"
    const val ID_CUSTOM = "CUSTOM"

    val ALL: List<UserAgentPreset> = listOf(
        UserAgentPreset(
            id = ID_DEVICE_DEFAULT,
            label = "Device Default Clean Chrome",
            subtitle = "Matches your phone WebView engine (recommended)",
            userAgent = ""
        ),
        UserAgentPreset(
            id = ID_SAMSUNG_S24,
            label = "Samsung S24",
            subtitle = "Android 14 • SM-S921B • Chrome 131",
            userAgent = "Mozilla/5.0 (Linux; Android 14; SM-S921B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.200 Mobile Safari/537.36"
        ),
        UserAgentPreset(
            id = ID_PIXEL_8_PRO,
            label = "Pixel 8 Pro",
            subtitle = "Android 14 • Pixel 8 Pro • Chrome 131",
            userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36"
        ),
        UserAgentPreset(
            id = ID_XIAOMI_14,
            label = "Xiaomi 14",
            subtitle = "Android 14 • 23127PN0CG • Chrome 130",
            userAgent = "Mozilla/5.0 (Linux; Android 14; 23127PN0CG) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.6723.107 Mobile Safari/537.36"
        ),
        UserAgentPreset(
            id = ID_ONEPLUS_12,
            label = "OnePlus 12",
            subtitle = "Android 14 • CPH2581 • Chrome 131",
            userAgent = "Mozilla/5.0 (Linux; Android 14; CPH2581) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.104 Mobile Safari/537.36"
        ),
        UserAgentPreset(
            id = ID_CUSTOM,
            label = "Custom UA",
            subtitle = "Enter your own mobile Chrome User-Agent",
            userAgent = ""
        )
    )

    fun byId(id: String): UserAgentPreset = ALL.firstOrNull { it.id == id } ?: ALL.first()

    fun resolveCleanDeviceChromeUa(context: Context): String {
        return try {
            val rawUa = WebSettings.getDefaultUserAgent(context)
            if (rawUa.isBlank()) {
                WebViewManager.MOBILE_UA
            } else {
                val pkg = context.packageName.orEmpty()
                val cleaned = rawUa
                    .replace("; wv)", ")")
                    .replace("; wv;", ";")
                    .replace("; wv", "")
                    .replace(Regex("""Version/\d+\.\d+(?:\.\d+)*\s+"""), "")
                    .let { if (pkg.isNotBlank()) it.replace(pkg, "") else it }
                    .replace(Regex("""\s{2,}"""), " ")
                    .trim()
                if (cleaned.contains("; wv", ignoreCase = true) || cleaned.contains("Version/4.0")) {
                    WebViewManager.MOBILE_UA
                } else {
                    cleaned
                }
            }
        } catch (_: Exception) {
            WebViewManager.MOBILE_UA
        }
    }

    fun resolveUserAgent(context: Context, presetId: String, customUa: String): String {
        return when (presetId) {
            ID_CUSTOM -> customUa.trim().ifBlank { resolveCleanDeviceChromeUa(context) }
            ID_DEVICE_DEFAULT -> resolveCleanDeviceChromeUa(context)
            else -> byId(presetId).userAgent.ifBlank { resolveCleanDeviceChromeUa(context) }
        }
    }
}
