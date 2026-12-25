package com.example.clone

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.example.proxy.LocalProxyBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class CloneProxyRuntimeState(
    val slotId: Int,
    val proxyEnabled: Boolean = false,
    val hasConfig: Boolean = false,
    val isConnected: Boolean = false,
    val isProxyDown: Boolean = false,
    val localPort: Int = -1,
    val verifiedIp: String = "",
    val country: String = "",
    val countryCode: String = "",
    val countryFlag: String = "",
    val latencyMs: Long = 0L,
    val statusText: String = "Direct IP mode"
)

/**
 * Process-local proxy controller inside `:cloneN`.
 * - When proxyEnabled == false: runs in Direct IP mode (clearProxyOverride safely).
 * - When proxyEnabled == true: STRICT NO-LEAK fail-safe routes dropped/invalid proxies to 127.0.0.1:1.
 */
class CloneProxyController(
    private val context: Context,
    private val slotId: Int
) {
    private val bridge = LocalProxyBridge()
    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(CloneProxyRuntimeState(slotId = slotId))
    val state: StateFlow<CloneProxyRuntimeState> = _state.asStateFlow()

    init {
        val initialCfg = CloneProxyRepository.loadProxy(context, slotId)
        if (initialCfg.proxyEnabled) {
            engageBlackhole("Proxy enabled — awaiting verified connection")
            _state.value = CloneProxyRuntimeState(
                slotId = slotId,
                proxyEnabled = true,
                hasConfig = initialCfg.isConfigured(),
                isConnected = false,
                isProxyDown = false,
                statusText = "Connecting proxy..."
            )
        } else {
            clearWebViewOverride()
            _state.value = CloneProxyRuntimeState(
                slotId = slotId,
                proxyEnabled = false,
                hasConfig = initialCfg.isConfigured(),
                isConnected = true,
                isProxyDown = false,
                statusText = "Direct IP mode"
            )
        }
    }

    suspend fun applySavedProxy(verifyExitIp: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        val cfg = CloneProxyRepository.loadProxy(context, slotId)
        if (!cfg.proxyEnabled) {
            bridge.stop()
            clearWebViewOverride()
            _state.value = CloneProxyRuntimeState(
                slotId = slotId,
                proxyEnabled = false,
                hasConfig = cfg.isConfigured(),
                isConnected = true,
                isProxyDown = false,
                localPort = -1,
                statusText = "Direct IP mode"
            )
            return@withContext true
        }

        if (!cfg.isConfigured()) {
            bridge.stop()
            engageBlackhole("Proxy enabled but incomplete — traffic blocked")
            _state.value = CloneProxyRuntimeState(
                slotId = slotId,
                proxyEnabled = true,
                hasConfig = false,
                isConnected = false,
                isProxyDown = true,
                statusText = "Proxy Enabled — Enter Host & Port in Settings"
            )
            return@withContext false
        }

        val upstream = CloneProxyRepository.resolveUpstreamConfig(cfg)
        if (upstream == null) {
            bridge.stop()
            engageBlackhole("Proxy resolution failed — traffic blocked (retrying)")
            _state.value = _state.value.copy(
                proxyEnabled = true,
                hasConfig = true,
                isConnected = false,
                isProxyDown = true,
                localPort = -1,
                statusText = "Proxy Down — Traffic Blocked (Retrying...)"
            )
            return@withContext false
        }

        return@withContext try {
            val port = bridge.start(upstream)
            applyWebViewOverride("127.0.0.1:$port")

            var ip = cfg.verifiedIp
            var country = cfg.verifiedCountry
            var cc = cfg.verifiedCountryCode.ifBlank { if (cfg.type == CloneProxyType.NORD_VPN) cfg.nordCountryCode else "" }
            var latency = cfg.verifiedLatencyMs

            if (verifyExitIp) {
                val probed = probeThroughLocalPort(port, cfg)
                if (!probed.success) {
                    // Fail-safe: keep blackhole engaged and NEVER fall back to direct IP while proxyEnabled == true
                    bridge.stop()
                    engageBlackhole("Proxy health check failed — traffic blocked")
                    _state.value = _state.value.copy(
                        proxyEnabled = true,
                        hasConfig = true,
                        isConnected = false,
                        isProxyDown = true,
                        localPort = -1,
                        statusText = "Proxy Down — Traffic Blocked (${probed.errorMessage})"
                    )
                    return@withContext false
                }
                ip = probed.ip
                country = probed.country
                cc = probed.countryCode.ifBlank { cc }
                latency = probed.latencyMs

                CloneProxyRepository.saveProxy(
                    context,
                    slotId,
                    cfg.copy(
                        verifiedIp = ip,
                        verifiedCountry = country,
                        verifiedCountryCode = cc,
                        verifiedLatencyMs = latency,
                        lastVerifiedAtMs = System.currentTimeMillis()
                    )
                )
            }

            _state.value = CloneProxyRuntimeState(
                slotId = slotId,
                proxyEnabled = true,
                hasConfig = true,
                isConnected = true,
                isProxyDown = false,
                localPort = port,
                verifiedIp = ip,
                country = country,
                countryCode = cc,
                countryFlag = countryCodeToFlag(cc),
                latencyMs = latency,
                statusText = "Connected via ${cfg.type.label} (${ip.ifBlank { upstream.host }})"
            )
            true
        } catch (e: Exception) {
            bridge.stop()
            engageBlackhole("Proxy bridge error — traffic blocked")
            _state.value = _state.value.copy(
                proxyEnabled = true,
                hasConfig = true,
                isConnected = false,
                isProxyDown = true,
                localPort = -1,
                statusText = "Proxy Down — Traffic Blocked (${e.localizedMessage ?: "error"})"
            )
            false
        }
    }

    suspend fun healthCheckActiveBridge(): Boolean = withContext(Dispatchers.IO) {
        val port = bridge.localPort
        val cfg = CloneProxyRepository.loadProxy(context, slotId)
        if (!cfg.proxyEnabled) {
            bridge.stop()
            clearWebViewOverride()
            _state.value = CloneProxyRuntimeState(
                slotId = slotId,
                proxyEnabled = false,
                hasConfig = cfg.isConfigured(),
                isConnected = true,
                isProxyDown = false,
                statusText = "Direct IP mode"
            )
            return@withContext true
        }
        if (!cfg.isConfigured()) {
            engageBlackhole("Proxy incomplete — traffic blocked")
            _state.value = CloneProxyRuntimeState(
                slotId = slotId,
                proxyEnabled = true,
                hasConfig = false,
                isProxyDown = true,
                statusText = "Proxy Incomplete"
            )
            return@withContext false
        }
        if (port <= 0) {
            return@withContext applySavedProxy(verifyExitIp = true)
        }
        val probed = probeThroughLocalPort(port, cfg)
        if (probed.success) {
            val cc = probed.countryCode.ifBlank { cfg.verifiedCountryCode }
            _state.value = _state.value.copy(
                proxyEnabled = true,
                hasConfig = true,
                isConnected = true,
                isProxyDown = false,
                verifiedIp = probed.ip,
                country = probed.country,
                countryCode = cc,
                countryFlag = countryCodeToFlag(cc),
                latencyMs = probed.latencyMs,
                statusText = "Connected (${probed.ip})"
            )
            true
        } else {
            // Keep blackhole engaged while proxyEnabled == true!
            bridge.stop()
            engageBlackhole("Proxy dropped — traffic blocked")
            _state.value = _state.value.copy(
                proxyEnabled = true,
                hasConfig = true,
                isConnected = false,
                isProxyDown = true,
                localPort = -1,
                statusText = "Proxy Down — Traffic Blocked (Retrying...)"
            )
            false
        }
    }

    private fun probeThroughLocalPort(localPort: Int, cfg: CloneProxyConfig): CloneProxyTestResult {
        return try {
            val client = probeClient.newBuilder()
                .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", localPort)))
                .build()
            val startNs = System.nanoTime()
            try {
                val req = Request.Builder().url("https://ipwho.is/").build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.contains("{")) {
                        val o = JSONObject(body)
                        val ip = o.optString("ip", "")
                        if (o.optBoolean("success", true) && ip.isNotBlank()) {
                            val cc = o.optString("country_code", "")
                            return CloneProxyTestResult(
                                success = true,
                                ip = ip,
                                country = o.optString("country", cfg.countryLabel.ifBlank { cc }),
                                countryCode = cc,
                                countryFlag = countryCodeToFlag(cc),
                                latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                // fallback to ipify below
            }

            val req2 = Request.Builder().url("https://api.ipify.org?format=json").build()
            client.newCall(req2).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return CloneProxyTestResult(success = false, errorMessage = "HTTP ${resp.code}")
                }
                val ip = JSONObject(body).optString("ip", "").trim()
                if (ip.isBlank()) {
                    return CloneProxyTestResult(success = false, errorMessage = "Empty IP")
                }
                val cc = cfg.nordCountryCode.takeIf { cfg.type == CloneProxyType.NORD_VPN }.orEmpty()
                CloneProxyTestResult(
                    success = true,
                    ip = ip,
                    country = cfg.countryLabel.ifBlank { cfg.nordCountryName },
                    countryCode = cc,
                    countryFlag = countryCodeToFlag(cc),
                    latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                )
            }
        } catch (e: Exception) {
            CloneProxyTestResult(success = false, errorMessage = e.localizedMessage ?: "Connection failed")
        }
    }

    private fun engageBlackhole(reason: String) {
        applyWebViewOverride("127.0.0.1:1")
        Log.w("CloneProxyCtrl#$slotId", reason)
    }

    private fun applyWebViewOverride(hostPort: String) {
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
            Log.e("CloneProxyCtrl#$slotId", "setProxyOverride failed", e)
        }
    }

    private fun clearWebViewOverride() {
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
        val cfg = CloneProxyRepository.loadProxy(context, slotId)
        if (cfg.proxyEnabled) {
            engageBlackhole("Clone service stopped")
        } else {
            clearWebViewOverride()
        }
    }
}
