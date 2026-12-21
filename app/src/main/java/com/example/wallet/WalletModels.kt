package com.example.wallet

import androidx.annotation.Keep
import com.example.config.AppConfig
import com.example.subscription.DynamicPaymentSettings
import com.google.firebase.firestore.IgnoreExtraProperties
import java.util.Locale

@Keep
@IgnoreExtraProperties
data class ReferralSettings(
    val commissionPercent: Double = AppConfig.DEFAULT_REFERRAL_COMMISSION_PERCENT,
    val fixedRewardBdt: Double = AppConfig.DEFAULT_REFERRAL_REWARD_BDT,
    val minDepositBdt: Double = AppConfig.DEFAULT_MIN_DEPOSIT_BDT,
    val minWithdrawBdt: Double = AppConfig.DEFAULT_MIN_WITHDRAW_BDT
)

@Keep
@IgnoreExtraProperties
data class WalletUserProfile(
    val referralCode: String = "",
    val referredBy: String = "",
    val walletBalanceBdt: Double = 0.0,
    val referralEarningsBdt: Double = 0.0,
    val totalReferrals: Int = 0
) {
    fun balanceUsd(): Double = walletBalanceBdt / AppConfig.BDT_PER_USD
    fun formattedBalanceBdt(): String = formatBdtAmount(walletBalanceBdt)
    fun formattedBalanceUsd(): String = formatUsdOrCents(balanceUsd())
}

@Keep
@IgnoreExtraProperties
data class ReferralRecord(
    val id: String = "",
    val referrerUid: String = "",
    val referredUid: String = "",
    val referredEmail: String = "",
    val rewardCredited: Boolean = false,
    val rewardAmountBdt: Double = 0.0,
    val createdAtMillis: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class WalletDepositRequest(
    val id: String = "",
    val uid: String = "",
    val userEmail: String = "",
    val method: String = "",
    val senderNumber: String = "",
    val trxId: String = "",
    val amountBdt: Double = 0.0,
    val status: String = "pending",
    val rejectReason: String = "",
    val createdAtMillis: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class WithdrawalRequest(
    val id: String = "",
    val uid: String = "",
    val userEmail: String = "",
    val method: String = "",
    val receiverAccount: String = "",
    val amountBdt: Double = 0.0,
    val amountUsd: Double = 0.0,
    val status: String = "pending",
    val rejectReason: String = "",
    val createdAtMillis: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class IgShopCategory(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val priceBdt: Double = 0.0,
    val postPurchaseNote: String = "",
    val active: Boolean = true,
    val sortOrder: Int = 0,
    val availableStock: Int = 0
) {
    fun priceUsd(): Double = priceBdt / AppConfig.BDT_PER_USD
    fun formattedPriceBdt(): String = formatBdtAmount(priceBdt)
    fun formattedPriceUsd(): String = formatUsdOrCents(priceUsd())
}

@Keep
@IgnoreExtraProperties
data class PurchasedIgAccount(
    val id: String = "",
    val categoryId: String = "",
    val title: String = "",
    val username: String = "",
    val password: String = "",
    val twoFactorCode: String = "",
    val postPurchaseNote: String = "",
    val priceBdt: Double = 0.0,
    val purchasedAtMillis: Long = 0L
)

data class WalletUiState(
    val profile: WalletUserProfile = WalletUserProfile(),
    val referralSettings: ReferralSettings = ReferralSettings(),
    val paymentSettings: DynamicPaymentSettings = DynamicPaymentSettings(),
    val referrals: List<ReferralRecord> = emptyList(),
    val deposits: List<WalletDepositRequest> = emptyList(),
    val withdrawals: List<WithdrawalRequest> = emptyList(),
    val shopCategories: List<IgShopCategory> = emptyList(),
    val purchasedAccounts: List<PurchasedIgAccount> = emptyList(),
    val isBusy: Boolean = false,
    val isLoadingShop: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val lastPurchasedAccount: PurchasedIgAccount? = null
)

fun formatBdtAmount(bdt: Double): String {
    return if (bdt % 1.0 == 0.0) {
        "৳${bdt.toLong()}"
    } else {
        String.format(Locale.US, "৳%.2f", bdt)
    }
}

fun formatUsdOrCents(usd: Double): String {
    return if (usd < 1.0 && usd > 0.0) {
        val cents = Math.round(usd * 100.0)
        "${cents}¢"
    } else {
        String.format(Locale.US, "$%.2f", usd)
    }
}
