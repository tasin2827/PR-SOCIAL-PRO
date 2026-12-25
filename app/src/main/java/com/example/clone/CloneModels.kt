package com.example.clone

import com.example.automation.AutomationSpeed
import com.example.proxy.UpstreamProxyType
import java.net.URI
import java.util.Locale

const val MAX_CLONE_SLOTS = 30

enum class CloneProxyType(val label: String) {
    SOCKS5("SOCKS5"),
    HTTP("HTTP"),
    HTTPS("HTTPS"),
    NORD_VPN("NordVPN");

    fun toUpstreamType(): UpstreamProxyType = when (this) {
        SOCKS5 -> UpstreamProxyType.SOCKS5
        HTTP -> UpstreamProxyType.HTTP
        HTTPS, NORD_VPN -> UpstreamProxyType.HTTPS_TLS
    }
}

data class CloneProxyConfig(
    val proxyEnabled: Boolean = false,
    val type: CloneProxyType = CloneProxyType.SOCKS5,
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = "",
    val countryLabel: String = "",
    val nordCountryId: Int = 228,
    val nordCountryName: String = "United States",
    val nordCountryCode: String = "US",
    val verifiedIp: String = "",
    val verifiedCountry: String = "",
    val verifiedCountryCode: String = "",
    val verifiedLatencyMs: Long = 0L,
    val lastVerifiedAtMs: Long = 0L
) {
    fun isConfigured(): Boolean {
        return when (type) {
            CloneProxyType.NORD_VPN -> username.isNotBlank() && password.isNotBlank()
            CloneProxyType.SOCKS5, CloneProxyType.HTTP, CloneProxyType.HTTPS ->
                host.trim().isNotBlank() && port in 1..65535
        }
    }

    fun isActiveProxy(): Boolean = proxyEnabled && isConfigured()

    fun hostPortKey(): String {
        if (!proxyEnabled) return ""
        val h = host.trim().lowercase(Locale.US)
        return if (h.isNotBlank() && port in 1..65535) "$h:$port" else ""
    }

    fun shortLabel(): String {
        val flag = countryCodeToFlag(verifiedCountryCode.ifBlank { if (type == CloneProxyType.NORD_VPN) nordCountryCode else "" })
        val displayIp = verifiedIp.ifBlank { host.trim() }
        return when {
            !proxyEnabled -> "Direct IP"
            !isConfigured() -> "Proxy Incomplete"
            displayIp.isNotBlank() && flag.isNotBlank() -> "$displayIp • $flag ${verifiedCountryCode.ifBlank { nordCountryCode }}"
            displayIp.isNotBlank() -> displayIp
            type == CloneProxyType.NORD_VPN -> "Nord ${nordCountryCode.ifBlank { "VPN" }}"
            else -> "$host:$port"
        }
    }
}

data class CloneExtraSettings(
    val userAgentPresetId: String = UserAgentPresets.ID_DEVICE_DEFAULT,
    val customUserAgent: String = "",
    val humanTouchEnabled: Boolean = true,
    val hourlyFollowLimit: Int = 30, // -1 = Unlimited
    val smartIgCooldownEnabled: Boolean = true,
    val speedId: String = AutomationSpeed.FAST.id
) {
    fun speed(): AutomationSpeed = AutomationSpeed.fromId(speedId)
}

data class CloneProfile(
    val slotId: Int,
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val settings: CloneExtraSettings = CloneExtraSettings()
)

data class CloneLiveStatus(
    val slotId: Int,
    val isRunning: Boolean = false,
    val isProxyRequired: Boolean = true,
    val isProxyDown: Boolean = false,
    val stateLabel: String = "Stopped",
    val stepText: String = "Ready",
    val followsDone: Int = 0,
    val balanceText: String = "$0.0000",
    val verifiedIp: String = "",
    val countryCode: String = "",
    val countryFlag: String = "",
    val lastStopReason: String = "",
    val lastStopTimeLabel: String = "",
    val remainingTimerMs: Long = 0L,
    val isNonStop: Boolean = false,
    val updatedAtMs: Long = 0L
)

data class CloneProxyTestResult(
    val success: Boolean,
    val ip: String = "",
    val country: String = "",
    val countryCode: String = "",
    val countryFlag: String = "",
    val latencyMs: Long = 0L,
    val errorMessage: String = ""
)

data class ParsedQuickProxy(
    val type: CloneProxyType,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = ""
)

fun countryCodeToFlag(code: String): String {
    val clean = code.trim().uppercase(Locale.US)
    if (clean.length != 2 || !clean[0].isLetter() || !clean[1].isLetter()) return ""
    val first = Character.codePointAt(clean, 0) - 0x41 + 0x1F1E6
    val second = Character.codePointAt(clean, 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(first)) + String(Character.toChars(second))
}

/**
 * Parses:
 *  - ip:port
 *  - ip:port:user:pass
 *  - user:pass@ip:port
 *  - socks5://user:pass@ip:port
 *  - http://user:pass@ip:port
 *  - https://user:pass@ip:port
 */
fun parseQuickPasteProxy(rawInput: String, fallbackType: CloneProxyType = CloneProxyType.SOCKS5): ParsedQuickProxy? {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) return null

    // Scheme format: socks5://... / http://... / https://...
    if (trimmed.contains("://")) {
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
            val type = when {
                scheme.startsWith("socks") -> CloneProxyType.SOCKS5
                scheme == "https" -> CloneProxyType.HTTPS
                scheme == "http" -> CloneProxyType.HTTP
                else -> fallbackType
            }
            val host = uri.host?.trim().orEmpty()
            val port = uri.port
            if (host.isBlank() || port !in 1..65535) return null
            val userInfo = uri.userInfo.orEmpty()
            val user = if (userInfo.contains(":")) userInfo.substringBefore(":") else userInfo
            val pass = if (userInfo.contains(":")) userInfo.substringAfter(":") else ""
            ParsedQuickProxy(type = type, host = host, port = port, username = user, password = pass)
        } catch (_: Exception) {
            null
        }
    }

    // user:pass@ip:port format
    if (trimmed.contains("@")) {
        val creds = trimmed.substringBefore("@")
        val hostPort = trimmed.substringAfter("@")
        val hpParts = hostPort.split(":")
        val host = hpParts.getOrNull(0)?.trim().orEmpty()
        val port = hpParts.getOrNull(1)?.trim()?.toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535) return null
        val user = creds.substringBefore(":").trim()
        val pass = if (creds.contains(":")) creds.substringAfter(":") else ""
        return ParsedQuickProxy(type = fallbackType, host = host, port = port, username = user, password = pass)
    }

    // ip:port or ip:port:user:pass format (password may contain colons)
    val parts = trimmed.split(":")
    if (parts.size < 2) return null
    val host = parts[0].trim()
    val port = parts[1].trim().toIntOrNull() ?: return null
    if (host.isBlank() || port !in 1..65535) return null
    val user = if (parts.size >= 3) parts[2].trim() else ""
    val pass = if (parts.size >= 4) parts.subList(3, parts.size).joinToString(":") else ""
    return ParsedQuickProxy(type = fallbackType, host = host, port = port, username = user, password = pass)
}
