package com.example.proxy

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class ProxyMode(val label: String) {
    DIRECT("Direct / VPN Split-Tunnel"),
    CUSTOM("Custom HTTP/SOCKS5 Proxy"),
    NORD_VPN("NordVPN Proxy SSL (Port 89)")
}

data class NordCountry(
    val id: Int,
    val name: String,
    val code: String
)

data class SavedProxyProfile(
    val id: String = UUID.randomUUID().toString().take(8),
    val label: String,
    val type: UpstreamProxyType,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = ""
)

data class ProxyUiState(
    val mode: ProxyMode = ProxyMode.DIRECT,
    val customType: UpstreamProxyType = UpstreamProxyType.HTTP,
    val customHost: String = "",
    val customPort: String = "8080",
    val customUsername: String = "",
    val customPassword: String = "",
    val nordUsername: String = "",
    val nordPassword: String = "",
    val selectedNordCountry: NordCountry = NordCountry(228, "United States", "US"),
    val nordCountries: List<NordCountry> = DEFAULT_NORD_COUNTRIES,
    val savedProfiles: List<SavedProxyProfile> = emptyList(),
    val isBridgeActive: Boolean = false,
    val isFailSafeBlocked: Boolean = false,
    val statusText: String = "Direct connection active (or system VPN Split-Tunnel)",
    val verifiedIpText: String = "Not checked yet",
    val isVerifyingIp: Boolean = false
) {
    companion object {
        val DEFAULT_NORD_COUNTRIES = listOf(
            NordCountry(228, "United States", "US"),
            NordCountry(227, "United Kingdom", "GB"),
            NordCountry(38, "Canada", "CA"),
            NordCountry(81, "Germany", "DE"),
            NordCountry(153, "Netherlands", "NL"),
            NordCountry(74, "France", "FR"),
            NordCountry(195, "Singapore", "SG"),
            NordCountry(106, "Japan", "JP"),
            NordCountry(13, "Australia", "AU"),
            NordCountry(209, "Switzerland", "CH"),
            NordCountry(208, "Sweden", "SE"),
            NordCountry(163, "Norway", "NO"),
            NordCountry(73, "Finland", "FI"),
            NordCountry(58, "Denmark", "DK"),
            NordCountry(104, "Italy", "IT"),
            NordCountry(202, "Spain", "ES"),
            NordCountry(174, "Poland", "PL"),
            NordCountry(175, "Portugal", "PT"),
            NordCountry(103, "Ireland", "IE"),
            NordCountry(21, "Belgium", "BE"),
            NordCountry(14, "Austria", "AT"),
            NordCountry(57, "Czechia", "CZ"),
            NordCountry(99, "India", "IN"),
            NordCountry(96, "Hong Kong", "HK"),
            NordCountry(200, "South Korea", "KR"),
            NordCountry(212, "Taiwan", "TW"),
            NordCountry(214, "Thailand", "TH"),
            NordCountry(130, "Malaysia", "MY"),
            NordCountry(101, "Indonesia", "ID"),
            NordCountry(236, "Vietnam", "VN"),
            NordCountry(30, "Brazil", "BR"),
            NordCountry(140, "Mexico", "MX"),
            NordCountry(10, "Argentina", "AR"),
            NordCountry(43, "Chile", "CL"),
            NordCountry(47, "Colombia", "CO"),
            NordCountry(220, "Turkey", "TR"),
            NordCountry(225, "United Arab Emirates", "AE"),
            NordCountry(105, "Israel", "IL"),
            NordCountry(199, "South Africa", "ZA"),
            NordCountry(154, "New Zealand", "NZ"),
            NordCountry(84, "Greece", "GR"),
            NordCountry(97, "Hungary", "HU"),
            NordCountry(179, "Romania", "RO"),
            NordCountry(33, "Bulgaria", "BG"),
            NordCountry(54, "Croatia", "HR"),
            NordCountry(196, "Slovakia", "SK"),
            NordCountry(197, "Slovenia", "SI"),
            NordCountry(68, "Estonia", "EE"),
            NordCountry(119, "Latvia", "LV"),
            NordCountry(125, "Lithuania", "LT"),
            NordCountry(226, "Ukraine", "UA"),
            NordCountry(192, "Serbia", "RS"),
            NordCountry(2, "Albania", "AL"),
            NordCountry(27, "Bosnia and Herzegovina", "BA"),
            NordCountry(139, "Moldova", "MD"),
            NordCountry(158, "North Macedonia", "MK"),
            NordCountry(56, "Cyprus", "CY"),
            NordCountry(133, "Malta", "MT"),
            NordCountry(126, "Luxembourg", "LU"),
            NordCountry(98, "Iceland", "IS"),
            NordCountry(171, "Philippines", "PH"),
            NordCountry(168, "Peru", "PE"),
            NordCountry(52, "Costa Rica", "CR"),
            NordCountry(166, "Panama", "PA"),
            NordCountry(63, "Egypt", "EG")
        )
    }
}

class ProxyManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("pr_social_proxy_prefs", Context.MODE_PRIVATE)
    private val bridge = LocalProxyBridge()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(loadSavedState())
    val state: StateFlow<ProxyUiState> = _state.asStateFlow()

    private fun loadSavedState(): ProxyUiState {
        val modeName = prefs.getString("mode", ProxyMode.DIRECT.name) ?: ProxyMode.DIRECT.name
        val mode = ProxyMode.entries.firstOrNull { it.name == modeName } ?: ProxyMode.DIRECT
        val customTypeName = prefs.getString("custom_type", UpstreamProxyType.HTTP.name)
        val customType = UpstreamProxyType.entries.firstOrNull { it.name == customTypeName } ?: UpstreamProxyType.HTTP
        val profiles = parseProfiles(prefs.getString("saved_profiles", null))
        val cId = prefs.getInt("nord_country_id", 228)
        val cName = prefs.getString("nord_country_name", "United States") ?: "United States"
        val cCode = prefs.getString("nord_country_code", "US") ?: "US"

        return ProxyUiState(
            mode = mode,
            customType = customType,
            customHost = prefs.getString("custom_host", "") ?: "",
            customPort = prefs.getString("custom_port", "8080") ?: "8080",
            customUsername = prefs.getString("custom_user", "") ?: "",
            customPassword = prefs.getString("custom_pass", "") ?: "",
            nordUsername = prefs.getString("nord_user", "") ?: "",
            nordPassword = prefs.getString("nord_pass", "") ?: "",
            selectedNordCountry = NordCountry(cId, cName, cCode),
            savedProfiles = profiles
        )
    }

    fun updateDraft(transform: (ProxyUiState) -> ProxyUiState) {
        val updated = transform(_state.value)
        _state.value = updated
        prefs.edit()
            .putString("mode", updated.mode.name)
            .putString("custom_type", updated.customType.name)
            .putString("custom_host", updated.customHost)
            .putString("custom_port", updated.customPort)
            .putString("custom_user", updated.customUsername)
            .putString("custom_pass", updated.customPassword)
            .putString("nord_user", updated.nordUsername)
            .putString("nord_pass", updated.nordPassword)
            .putInt("nord_country_id", updated.selectedNordCountry.id)
            .putString("nord_country_name", updated.selectedNordCountry.name)
            .putString("nord_country_code", updated.selectedNordCountry.code)
            .apply()
    }

    fun saveCustomProfile(label: String) {
        val s = _state.value
        val host = s.customHost.trim()
        val port = s.customPort.trim().toIntOrNull() ?: return
        if (host.isBlank()) return
        val profile = SavedProxyProfile(
            label = label.ifBlank { "$host:$port" },
            type = s.customType,
            host = host,
            port = port,
            username = s.customUsername.trim(),
            password = s.customPassword
        )
        val list = listOf(profile) + s.savedProfiles.filterNot { it.host == host && it.port == port }
        prefs.edit().putString("saved_profiles", encodeProfiles(list)).apply()
        _state.value = s.copy(savedProfiles = list)
    }

    fun deleteProfile(id: String) {
        val list = _state.value.savedProfiles.filterNot { it.id == id }
        prefs.edit().putString("saved_profiles", encodeProfiles(list)).apply()
        _state.value = _state.value.copy(savedProfiles = list)
    }

    fun applyProfile(profile: SavedProxyProfile) {
        updateDraft {
            it.copy(
                mode = ProxyMode.CUSTOM,
                customType = profile.type,
                customHost = profile.host,
                customPort = profile.port.toString(),
                customUsername = profile.username,
                customPassword = profile.password
            )
        }
    }

    suspend fun refreshNordCountries() = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://api.nordvpn.com/v1/servers/countries")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext
                val body = resp.body?.string() ?: return@withContext
                val arr = JSONArray(body)
                val parsed = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optInt("id", -1)
                    val name = o.optString("name")
                    val code = o.optString("code")
                    if (id > 0 && name.isNotBlank()) NordCountry(id, name, code) else null
                }.sortedBy { it.name }
                if (parsed.isNotEmpty()) {
                    _state.value = _state.value.copy(nordCountries = parsed)
                }
            }
        } catch (e: Exception) {
            Log.w("ProxyManager", "Nord countries fetch failed: ${e.message}")
        }
    }

    suspend fun applyProxy(): Boolean = withContext(Dispatchers.IO) {
        val s = _state.value
        when (s.mode) {
            ProxyMode.DIRECT -> {
                bridge.stop()
                clearWebViewProxyOverride()
                _state.value = _state.value.copy(
                    isBridgeActive = false,
                    isFailSafeBlocked = false,
                    statusText = "Direct / VPN Split-Tunnel active"
                )
                true
            }
            ProxyMode.CUSTOM -> {
                val host = s.customHost.trim()
                val port = s.customPort.trim().toIntOrNull()
                if (host.isBlank() || port == null || port !in 1..65535) {
                    activateFailSafe("Invalid custom proxy host/port. IP Leak Fail-Safe engaged.")
                    return@withContext false
                }
                try {
                    val localPort = bridge.start(
                        UpstreamProxyConfig(
                            type = s.customType,
                            host = host,
                            port = port,
                            username = s.customUsername.trim(),
                            password = s.customPassword
                        )
                    )
                    applyWebViewProxyOverride("127.0.0.1:$localPort")
                    _state.value = _state.value.copy(
                        isBridgeActive = true,
                        isFailSafeBlocked = false,
                        statusText = "${s.customType.name} active via 127.0.0.1:$localPort -> $host:$port"
                    )
                    true
                } catch (e: Exception) {
                    activateFailSafe("Proxy bridge failed: ${e.localizedMessage}")
                    false
                }
            }
            ProxyMode.NORD_VPN -> {
                val user = s.nordUsername.trim()
                val pass = s.nordPassword
                if (user.isBlank() || pass.isBlank()) {
                    activateFailSafe("Enter NordVPN service username & password.")
                    return@withContext false
                }
                val hostname = fetchBestNordProxyHost(s.selectedNordCountry.id)
                if (hostname.isNullOrBlank()) {
                    activateFailSafe("No NordVPN SSL proxy server found for ${s.selectedNordCountry.name}.")
                    return@withContext false
                }
                try {
                    val localPort = bridge.start(
                        UpstreamProxyConfig(
                            type = UpstreamProxyType.HTTPS_TLS,
                            host = hostname,
                            port = 89,
                            username = user,
                            password = pass
                        )
                    )
                    applyWebViewProxyOverride("127.0.0.1:$localPort")
                    _state.value = _state.value.copy(
                        isBridgeActive = true,
                        isFailSafeBlocked = false,
                        statusText = "NordVPN ${s.selectedNordCountry.name} ($hostname:89) via 127.0.0.1:$localPort"
                    )
                    true
                } catch (e: Exception) {
                    activateFailSafe("NordVPN bridge failed: ${e.localizedMessage}")
                    false
                }
            }
        }
    }

    private fun fetchBestNordProxyHost(countryId: Int): String? {
        return try {
            val url = "https://api.nordvpn.com/v1/servers?filters[country_id]=$countryId&filters[servers_technologies][identifier]=proxy_ssl&limit=5"
            val req = Request.Builder().url(url).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val arr = JSONArray(resp.body?.string() ?: return null)
                if (arr.length() == 0) return null
                arr.getJSONObject(0).optString("hostname").takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun verifyCurrentIp() = withContext(Dispatchers.IO) {
        _state.value = _state.value.copy(isVerifyingIp = true, verifiedIpText = "Checking exit IP...")
        val s = _state.value
        try {
            val client = if (s.mode != ProxyMode.DIRECT && bridge.localPort > 0) {
                httpClient.newBuilder()
                    .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", bridge.localPort)))
                    .build()
            } else if (s.mode != ProxyMode.DIRECT) {
                _state.value = _state.value.copy(
                    isVerifyingIp = false,
                    verifiedIpText = "Fail-Safe: Proxy bridge not connected!"
                )
                return@withContext
            } else {
                httpClient
            }

            val req = Request.Builder().url("https://api.ipify.org?format=json").build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val ip = JSONObject(body).optString("ip", body)
                _state.value = _state.value.copy(
                    isVerifyingIp = false,
                    verifiedIpText = "Exit IP: $ip"
                )
            }
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                isVerifyingIp = false,
                verifiedIpText = "IP check failed: ${e.localizedMessage}"
            )
        }
    }

    private fun activateFailSafe(reason: String) {
        bridge.stop()
        // Point WebView proxy to closed blackhole port 127.0.0.1:1 so real IP never leaks
        applyWebViewProxyOverride("127.0.0.1:1")
        _state.value = _state.value.copy(
            isBridgeActive = false,
            isFailSafeBlocked = true,
            statusText = reason
        )
    }

    private fun applyWebViewProxyOverride(hostPort: String) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                val cfg = ProxyConfig.Builder()
                    .addProxyRule(hostPort)
                    .build()
                ProxyController.getInstance().setProxyOverride(
                    cfg,
                    ContextCompat.getMainExecutor(context),
                    Runnable { }
                )
            }
        } catch (e: Exception) {
            Log.e("ProxyManager", "setProxyOverride failed", e)
        }
    }

    private fun clearWebViewProxyOverride() {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                ProxyController.getInstance().clearProxyOverride(
                    ContextCompat.getMainExecutor(context),
                    Runnable { }
                )
            }
        } catch (_: Exception) {
        }
    }

    fun shutdown() {
        bridge.stop()
        clearWebViewProxyOverride()
    }

    private fun parseProfiles(raw: String?): List<SavedProxyProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val type = UpstreamProxyType.entries.firstOrNull { it.name == o.optString("type") }
                    ?: UpstreamProxyType.HTTP
                SavedProxyProfile(
                    id = o.optString("id"),
                    label = o.optString("label"),
                    type = type,
                    host = o.optString("host"),
                    port = o.optInt("port", 8080),
                    username = o.optString("username"),
                    password = o.optString("password")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeProfiles(list: List<SavedProxyProfile>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("label", p.label)
                    put("type", p.type.name)
                    put("host", p.host)
                    put("port", p.port)
                    put("username", p.username)
                    put("password", p.password)
                }
            )
        }
        return arr.toString()
    }
}
