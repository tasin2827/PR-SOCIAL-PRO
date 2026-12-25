package com.example.clone

import android.content.Context
import com.example.proxy.LocalProxyBridge
import com.example.proxy.NordCountry
import com.example.proxy.ProxyUiState
import com.example.proxy.UpstreamProxyConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/**
 * Multi-process safe per-clone proxy storage (filesDir/clone_proxy_${slotId}.json),
 * NordVPN SSL proxy resolver, duplicate IP checker, and dynamic-port real IP tester.
 */
object CloneProxyRepository {

    private val baseClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private fun proxyFile(context: Context, slotId: Int): File =
        File(context.applicationContext.filesDir, "clone_proxy_$slotId.json")

    fun loadProxy(context: Context, slotId: Int): CloneProxyConfig {
        val raw = CloneProfileRepository.readTextSafe(proxyFile(context, slotId)) ?: return CloneProxyConfig()
        return try {
            val o = JSONObject(raw)
            val type = CloneProxyType.entries.firstOrNull { it.name == o.optString("type") }
                ?: CloneProxyType.SOCKS5
            CloneProxyConfig(
                proxyEnabled = o.optBoolean("proxyEnabled", false),
                type = type,
                host = o.optString("host", ""),
                port = o.optInt("port", 0),
                username = o.optString("username", ""),
                password = o.optString("password", ""),
                countryLabel = o.optString("countryLabel", ""),
                nordCountryId = o.optInt("nordCountryId", 228),
                nordCountryName = o.optString("nordCountryName", "United States"),
                nordCountryCode = o.optString("nordCountryCode", "US"),
                verifiedIp = o.optString("verifiedIp", ""),
                verifiedCountry = o.optString("verifiedCountry", ""),
                verifiedCountryCode = o.optString("verifiedCountryCode", ""),
                verifiedLatencyMs = o.optLong("verifiedLatencyMs", 0L),
                lastVerifiedAtMs = o.optLong("lastVerifiedAtMs", 0L)
            )
        } catch (_: Exception) {
            CloneProxyConfig()
        }
    }

    fun saveProxy(context: Context, slotId: Int, config: CloneProxyConfig) {
        val json = JSONObject().apply {
            put("proxyEnabled", config.proxyEnabled)
            put("type", config.type.name)
            put("host", config.host.trim())
            put("port", config.port)
            put("username", config.username.trim())
            put("password", config.password)
            put("countryLabel", config.countryLabel.trim())
            put("nordCountryId", config.nordCountryId)
            put("nordCountryName", config.nordCountryName)
            put("nordCountryCode", config.nordCountryCode)
            put("verifiedIp", config.verifiedIp)
            put("verifiedCountry", config.verifiedCountry)
            put("verifiedCountryCode", config.verifiedCountryCode)
            put("verifiedLatencyMs", config.verifiedLatencyMs)
            put("lastVerifiedAtMs", config.lastVerifiedAtMs)
        }
        CloneProfileRepository.atomicWriteText(proxyFile(context, slotId), json.toString())
    }

    fun deleteProxy(context: Context, slotId: Int) {
        runCatching { proxyFile(context, slotId).delete() }
    }

    fun loadAllProxies(context: Context): Map<Int, CloneProxyConfig> {
        val profiles = CloneProfileRepository.loadProfiles(context)
        return profiles.associate { it.slotId to loadProxy(context, it.slotId) }
    }

    fun findDuplicateSlots(context: Context, slotId: Int, host: String, port: Int): List<Int> {
        val key = "${host.trim().lowercase()}:$port"
        if (host.trim().isBlank() || port !in 1..65535) return emptyList()
        return CloneProfileRepository.loadProfiles(context)
            .map { it.slotId }
            .filter { it != slotId && loadProxy(context, it).hostPortKey() == key }
    }

    /**
     * Bulk assigns up to 30 lines of quick-paste proxies across existing clones in slot order.
     * Creates new clones up to MAX_CLONE_SLOTS if more lines than clones are provided.
     */
    fun bulkAssignProxies(context: Context, rawLines: String): Int {
        val parsed = rawLines.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .mapNotNull { parseQuickPasteProxy(it, CloneProxyType.SOCKS5) }
            .take(MAX_CLONE_SLOTS)
            .toList()
        if (parsed.isEmpty()) return 0

        val existing = CloneProfileRepository.loadProfiles(context).toMutableList()
        var assigned = 0
        for (p in parsed) {
            val targetProfile = if (assigned < existing.size) {
                existing[assigned]
            } else {
                CloneProfileRepository.createClone(context)?.also { existing.add(it) } ?: break
            }
            saveProxy(
                context,
                targetProfile.slotId,
                CloneProxyConfig(
                    proxyEnabled = true,
                    type = p.type,
                    host = p.host,
                    port = p.port,
                    username = p.username,
                    password = p.password
                )
            )
            assigned++
        }
        return assigned
    }

    suspend fun refreshNordCountries(): List<NordCountry> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://api.nordvpn.com/v1/servers/countries")
                .build()
            baseClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext ProxyUiState.DEFAULT_NORD_COUNTRIES
                val body = resp.body?.string() ?: return@withContext ProxyUiState.DEFAULT_NORD_COUNTRIES
                val arr = JSONArray(body)
                val parsed = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optInt("id", -1)
                    val name = o.optString("name")
                    val code = o.optString("code")
                    if (id > 0 && name.isNotBlank()) NordCountry(id, name, code) else null
                }.sortedBy { it.name }
                if (parsed.isNotEmpty()) parsed else ProxyUiState.DEFAULT_NORD_COUNTRIES
            }
        } catch (_: Exception) {
            ProxyUiState.DEFAULT_NORD_COUNTRIES
        }
    }

    suspend fun fetchBestNordProxyHost(countryId: Int): String? = withContext(Dispatchers.IO) {
        try {
            val url =
                "https://api.nordvpn.com/v1/servers?filters[country_id]=$countryId&filters[servers_technologies][identifier]=proxy_ssl&limit=5"
            val req = Request.Builder().url(url).build()
            baseClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val arr = JSONArray(resp.body?.string() ?: return@withContext null)
                if (arr.length() == 0) return@withContext null
                arr.getJSONObject(0).optString("hostname").takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun resolveUpstreamConfig(config: CloneProxyConfig): UpstreamProxyConfig? {
        return when (config.type) {
            CloneProxyType.NORD_VPN -> {
                if (config.username.isBlank() || config.password.isBlank()) return null
                val host = config.host.trim().ifBlank {
                    fetchBestNordProxyHost(config.nordCountryId) ?: return null
                }
                UpstreamProxyConfig(
                    type = CloneProxyType.NORD_VPN.toUpstreamType(),
                    host = host,
                    port = 89,
                    username = config.username.trim(),
                    password = config.password
                )
            }
            else -> {
                val h = config.host.trim()
                if (h.isBlank() || config.port !in 1..65535) return null
                UpstreamProxyConfig(
                    type = config.type.toUpstreamType(),
                    host = h,
                    port = config.port,
                    username = config.username.trim(),
                    password = config.password
                )
            }
        }
    }

    /**
     * Tests proxy strictly through a temporary dynamic-port LocalProxyBridge (127.0.0.1:0).
     * Never falls back to direct IP!
     */
    suspend fun testProxy(config: CloneProxyConfig): CloneProxyTestResult = withContext(Dispatchers.IO) {
        val upstream = resolveUpstreamConfig(config)
            ?: return@withContext CloneProxyTestResult(
                success = false,
                errorMessage = if (config.type == CloneProxyType.NORD_VPN) {
                    "NordVPN credentials missing or no SSL proxy server found for ${config.nordCountryName}"
                } else {
                    "Enter a valid host and port (1–65535)"
                }
            )

        val tempBridge = LocalProxyBridge()
        try {
            val localPort = tempBridge.start(upstream)
            val proxiedClient = baseClient.newBuilder()
                .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", localPort)))
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()

            val startNs = System.nanoTime()
            // Primary: ipwho.is (returns IP + country + country_code)
            try {
                val req = Request.Builder().url("https://ipwho.is/").build()
                proxiedClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.contains("{")) {
                        val o = JSONObject(body)
                        val ok = o.optBoolean("success", true)
                        val ip = o.optString("ip", "")
                        if (ok && ip.isNotBlank()) {
                            val cc = o.optString("country_code", "")
                            val country = o.optString("country", config.countryLabel.ifBlank { cc })
                            val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                            return@withContext CloneProxyTestResult(
                                success = true,
                                ip = ip,
                                country = country,
                                countryCode = cc,
                                countryFlag = countryCodeToFlag(cc),
                                latencyMs = ms
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                // Fallback below
            }

            // Fallback: api.ipify.org
            val fallbackStart = System.nanoTime()
            val req = Request.Builder().url("https://api.ipify.org?format=json").build()
            proxiedClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext CloneProxyTestResult(
                        success = false,
                        errorMessage = "Proxy HTTP ${resp.code}: check credentials or host"
                    )
                }
                val ip = JSONObject(body).optString("ip", "").trim()
                if (ip.isBlank()) {
                    return@withContext CloneProxyTestResult(
                        success = false,
                        errorMessage = "Empty IP response from proxy"
                    )
                }
                val ms = ((System.nanoTime() - fallbackStart) / 1_000_000L).coerceAtLeast(1L)
                val cc = config.nordCountryCode.takeIf { config.type == CloneProxyType.NORD_VPN }.orEmpty()
                CloneProxyTestResult(
                    success = true,
                    ip = ip,
                    country = config.countryLabel.ifBlank { if (config.type == CloneProxyType.NORD_VPN) config.nordCountryName else "" },
                    countryCode = cc,
                    countryFlag = countryCodeToFlag(cc),
                    latencyMs = ms
                )
            }
        } catch (e: Exception) {
            CloneProxyTestResult(
                success = false,
                errorMessage = e.localizedMessage ?: "Proxy connection failed"
            )
        } finally {
            tempBridge.stop()
        }
    }
}
