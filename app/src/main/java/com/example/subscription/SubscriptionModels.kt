package com.example.subscription

import com.example.config.AppConfig
import java.util.Locale

import kotlin.math.roundToInt

data class SubscriptionPackage(
    val id: String,
    val packageType: String = "",
    val module: String = "pr_social",
    val name: String,
    val description: String,
    val priceBdt: Double,
    val durationDays: Int,
    val isActive: Boolean = true
) {
    val usdAmount: Double
        get() = priceBdt / AppConfig.BDT_PER_USD

    fun normalizedModule(): String = normalizeModuleId(module)

    fun isCombo(): Boolean = normalizedModule() == "combo"

    fun matchesTabModule(tabModule: String): Boolean {
        val normTab = normalizeModuleId(tabModule)
        val normPkg = normalizedModule()
        return normPkg == "combo" || normPkg == normTab
    }

    fun formattedBdt(): String {
        return if (priceBdt % 1.0 == 0.0) {
            "${priceBdt.toLong()} TK"
        } else {
            String.format(Locale.US, "%.2f TK", priceBdt)
        }
    }

    fun formattedUsdOrCents(): String {
        val usd = usdAmount
        val cents = (usd * 100.0).roundToInt().coerceAtLeast(1)
        return String.format(Locale.US, "$%.2f / %d Cents", usd, cents)
    }

    companion object {
        const val MODULE_PR_SOCIAL = "pr_social"
        const val MODULE_FAMSUP = "famsup"
        const val MODULE_COMBO = "combo"

        fun normalizeModuleId(raw: String?): String {
            val clean = raw?.trim()?.lowercase(Locale.US).orEmpty()
            return when {
                clean == "combo" || clean == "both" || clean == "all" || clean.contains("combo") -> MODULE_COMBO
                clean == "famsup" || clean == "famsuptasks" || clean == "famsup_tasks" || clean.contains("fams") -> MODULE_FAMSUP
                else -> MODULE_PR_SOCIAL
            }
        }

        val FALLBACK_PACKAGES: List<SubscriptionPackage> = listOf(
            SubscriptionPackage(
                id = "pkg_15d",
                packageType = "15d",
                module = MODULE_PR_SOCIAL,
                name = "15 Days Pro Plan",
                description = "Full 24/7 PR Social & Instagram Automation",
                priceBdt = 60.0,
                durationDays = 15,
                isActive = true
            ),
            SubscriptionPackage(
                id = "pkg_30d",
                packageType = "30d",
                module = MODULE_PR_SOCIAL,
                name = "30 Days Pro Plan",
                description = "Best Value 30-Day 24/7 Automation",
                priceBdt = 150.0,
                durationDays = 30,
                isActive = true
            )
        )
    }
}

enum class PaymentMethod(val id: String, val displayName: String, val accountLabel: String, val accountNumber: String) {
    NAGAD("nagad", "Nagad", "Nagad Personal", AppConfig.NAGAD_NUMBER),
    BKASH("bkash", "bKash", "bKash Personal", AppConfig.BKASH_NUMBER),
    BINANCE("binance", "Binance Pay", "Binance Pay ID", AppConfig.BINANCE_PAY_ID)
}

data class DynamicPaymentSettings(
    val nagadNumber: String = AppConfig.NAGAD_NUMBER,
    val bkashNumber: String = AppConfig.BKASH_NUMBER,
    val binanceId: String = AppConfig.BINANCE_PAY_ID,
    val paymentNote: String = ""
) {
    fun numberFor(method: PaymentMethod): String = when (method) {
        PaymentMethod.NAGAD -> nagadNumber.ifBlank { AppConfig.NAGAD_NUMBER }
        PaymentMethod.BKASH -> bkashNumber.ifBlank { AppConfig.BKASH_NUMBER }
        PaymentMethod.BINANCE -> binanceId.ifBlank { AppConfig.BINANCE_PAY_ID }
    }
}

data class PaymentRequestRecord(
    val id: String,
    val packageName: String,
    val amountBdt: Double,
    val durationDays: Int,
    val method: String,
    val trxId: String,
    val status: String,
    val targetModule: String = SubscriptionPackage.MODULE_PR_SOCIAL,
    val rejectReason: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val explicitExpiresAtMs: Long? = null
)

data class SubscriptionState(
    val isPlanActive: Boolean = false,
    val planStatus: String = "free",
    val activePackageName: String = "Free Tier",
    val expiresAtMs: Long = 0L,
    val remainingTimeMs: Long = 0L,
    val isFamsUpPlanActive: Boolean = false,
    val famsUpPlanStatus: String = "free",
    val activeFamsUpPackageName: String = "Free Tier",
    val famsUpExpiresAtMs: Long = 0L,
    val famsUpRemainingTimeMs: Long = 0L,
    val hasUsedTrial: Boolean = false,
    val deviceTrialClaimed: Boolean = false,
    val hasUsedTrialFamsUp: Boolean = false,
    val deviceFamsUpTrialClaimed: Boolean = false,
    val selectedPackageModule: String = SubscriptionPackage.MODULE_PR_SOCIAL,
    val serverTimeOffsetMs: Long = 0L,
    val packages: List<SubscriptionPackage> = SubscriptionPackage.FALLBACK_PACKAGES,
    val paymentRequests: List<PaymentRequestRecord> = emptyList(),
    val paymentSettings: DynamicPaymentSettings = DynamicPaymentSettings(),
    val syncDiagnostic: String = "Default plans active • Syncing...",
    val isLoadingPackages: Boolean = false
)
