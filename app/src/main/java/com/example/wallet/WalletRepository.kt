package com.example.wallet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.config.AppConfig
import com.example.config.FirebaseBootstrap
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.security.DeviceSecurityHelper
import com.example.subscription.DynamicPaymentSettings
import com.example.subscription.PaymentMethod
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID

@Keep
@IgnoreExtraProperties
data class ReferralCommissionRecord(
    val id: String = "",
    val type: String = "referral_bonus",
    val requestId: String = "",
    val referrerUid: String = "",
    val referredUid: String = "",
    val fromUserEmail: String = "",
    val packageName: String = "",
    val packagePriceBdt: Double = 0.0,
    val percent: Double = 10.0,
    val amountBdt: Double = 0.0,
    val timestampMillis: Long = 0L
)

class WalletRepository(
    private val context: Context,
    private val db: FirebaseFirestore? = FirebaseBootstrap.firestore(context)
) {
    private val missingFirebaseMessage =
        "Firebase is not initialized. Please check your connection and try again."

    fun observeWalletProfile(uid: String): Flow<WalletUserProfile> = callbackFlow {
        val firestore = db
        if (firestore == null || uid.isBlank()) {
            trySend(WalletUserProfile())
            awaitClose { }
            return@callbackFlow
        }
        val ref = firestore.collection("users").document(uid)
        val reg = ref.addSnapshotListener { snap, err ->
            if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
            val existingCode = snap.getString("referralCode")?.trim().orEmpty()
            val resolvedCode = existingCode.ifBlank { generateReferralCode(uid) }
            val profile = WalletUserProfile(
                referralCode = resolvedCode,
                referredBy = snap.getString("referredBy")?.trim().orEmpty(),
                walletBalanceBdt = readDouble(snap, "walletBalanceBdt", 0.0).coerceAtLeast(0.0),
                referralEarningsBdt = maxOf(
                    readDouble(snap, "totalReferralEarningsBdt", 0.0),
                    readDouble(snap, "referralEarningsBdt", 0.0)
                ).coerceAtLeast(0.0),
                totalReferrals = (snap.getLong("totalReferrals") ?: 0L).toInt().coerceAtLeast(0)
            )
            trySend(profile)
        }
        awaitClose { reg.remove() }
    }

    suspend fun ensureReferralCodePersisted(uid: String) {
        val firestore = db ?: return
        if (uid.isBlank()) return
        try {
            val userRef = firestore.collection("users").document(uid)
            val snap = userRef.get().await()
            if (!snap.exists()) return
            val existingCode = snap.getString("referralCode")?.trim().orEmpty()
            val code = existingCode.ifBlank { generateReferralCode(uid) }
            if (existingCode.isBlank()) {
                userRef.update(
                    mapOf(
                        "referralCode" to code,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val codeRef = firestore.collection("referral_codes").document(code)
            val codeSnap = codeRef.get().await()
            if (!codeSnap.exists()) {
                codeRef.set(
                    mapOf(
                        "code" to code,
                        "uid" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best-effort backfill for older accounts
        }
    }

    fun observeReferralSettings(): Flow<ReferralSettings> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            trySend(ReferralSettings(commissionPercent = DEFAULT_REFERRAL_COMMISSION_PERCENT))
            awaitClose { }
            return@callbackFlow
        }
        var primarySnap: DocumentSnapshot? = null
        var fallbackSnap: DocumentSnapshot? = null

        fun emitMerged() {
            val activeSnap = when {
                primarySnap != null && primarySnap!!.exists() -> primarySnap
                fallbackSnap != null && fallbackSnap!!.exists() -> fallbackSnap
                else -> null
            }
            if (activeSnap == null) {
                trySend(ReferralSettings(commissionPercent = DEFAULT_REFERRAL_COMMISSION_PERCENT))
                return
            }
            val commissionPercent = when {
                primarySnap != null && primarySnap!!.exists() && primarySnap!!.get("commissionPercent") != null ->
                    readDouble(primarySnap!!, "commissionPercent", DEFAULT_REFERRAL_COMMISSION_PERCENT)
                fallbackSnap != null && fallbackSnap!!.exists() && fallbackSnap!!.get("commissionPercent") != null ->
                    readDouble(fallbackSnap!!, "commissionPercent", DEFAULT_REFERRAL_COMMISSION_PERCENT)
                else -> DEFAULT_REFERRAL_COMMISSION_PERCENT
            }.coerceIn(0.0, 50.0)

            trySend(
                ReferralSettings(
                    commissionPercent = commissionPercent,
                    fixedRewardBdt = readDouble(
                        activeSnap,
                        "fixedRewardBdt",
                        AppConfig.DEFAULT_REFERRAL_REWARD_BDT
                    ).coerceAtLeast(0.0),
                    minDepositBdt = readDouble(
                        activeSnap,
                        "minDepositBdt",
                        AppConfig.DEFAULT_MIN_DEPOSIT_BDT
                    ).coerceAtLeast(20.0),
                    minWithdrawBdt = readDouble(
                        activeSnap,
                        "minWithdrawBdt",
                        AppConfig.DEFAULT_MIN_WITHDRAW_BDT
                    ).coerceAtLeast(10.0)
                )
            )
        }

        val regPrimary = firestore.collection("app_config").document("referral_settings")
            .addSnapshotListener { snap, err ->
                if (err == null && snap != null) {
                    primarySnap = snap
                }
                emitMerged()
            }
        val regFallback = firestore.collection("settings").document("referral")
            .addSnapshotListener { snap, err ->
                if (err == null && snap != null) {
                    fallbackSnap = snap
                }
                emitMerged()
            }
        awaitClose {
            regPrimary.remove()
            regFallback.remove()
        }
    }

    fun observePaymentSettings(): Flow<DynamicPaymentSettings> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            trySend(DynamicPaymentSettings())
            awaitClose { }
            return@callbackFlow
        }
        val ref = firestore.collection("app_config").document("payment_settings")
        val reg = ref.addSnapshotListener { snap, err ->
            if (err != null || snap == null || !snap.exists()) {
                trySend(DynamicPaymentSettings())
                return@addSnapshotListener
            }
            val nagad = snap.getString("nagadNumber")?.trim().orEmpty()
                .ifBlank { snap.getString("nagad")?.trim().orEmpty() }
                .ifBlank { AppConfig.NAGAD_NUMBER }
            val bkash = snap.getString("bkashNumber")?.trim().orEmpty()
                .ifBlank { snap.getString("bkash")?.trim().orEmpty() }
                .ifBlank { AppConfig.BKASH_NUMBER }
            val binance = snap.getString("binanceId")?.trim().orEmpty()
                .ifBlank { snap.getString("binancePayId")?.trim().orEmpty() }
                .ifBlank { AppConfig.BINANCE_PAY_ID }
            val note = snap.getString("paymentNote")?.trim().orEmpty()
            trySend(
                DynamicPaymentSettings(
                    nagadNumber = nagad,
                    bkashNumber = bkash,
                    binanceId = binance,
                    paymentNote = note
                )
            )
        }
        awaitClose { reg.remove() }
    }

    fun observeReferrals(uid: String): Flow<List<ReferralRecord>> = callbackFlow {
        val firestore = db
        if (firestore == null || uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val query = firestore.collection("referrals")
            .whereEqualTo("referrerUid", uid)
        val reg = query.addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            val items = snap.documents.map { doc ->
                val totalComm = maxOf(
                    readDouble(doc, "totalCommissionsBdt", 0.0),
                    readDouble(doc, "rewardAmountBdt", 0.0)
                ).coerceAtLeast(0.0)
                ReferralRecord(
                    id = doc.id,
                    referrerUid = doc.getString("referrerUid").orEmpty(),
                    referredUid = doc.getString("referredUid").orEmpty(),
                    referredEmail = doc.getString("referredEmail").orEmpty(),
                    rewardCredited = (doc.getBoolean("rewardCredited") == true) || totalComm > 0.0,
                    rewardAmountBdt = totalComm,
                    createdAtMillis = readTimeMs(doc, "createdAt")
                )
            }.sortedByDescending { it.createdAtMillis }
            trySend(items)
        }
        awaitClose { reg.remove() }
    }

    fun observeReferralCommissions(uid: String): Flow<List<ReferralCommissionRecord>> = callbackFlow {
        val firestore = db
        if (firestore == null || uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val query = firestore.collection("referral_commissions")
            .whereEqualTo("referrerUid", uid)
        val reg = query.addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            val items = snap.documents.map { doc ->
                ReferralCommissionRecord(
                    id = doc.id,
                    type = doc.getString("type").orEmpty().ifBlank { "referral_bonus" },
                    requestId = doc.getString("requestId").orEmpty().ifBlank { doc.id },
                    referrerUid = doc.getString("referrerUid").orEmpty(),
                    referredUid = doc.getString("referredUid").orEmpty(),
                    fromUserEmail = doc.getString("fromUserEmail").orEmpty(),
                    packageName = doc.getString("packageName").orEmpty(),
                    packagePriceBdt = readDouble(doc, "packagePriceBdt", 0.0),
                    percent = readDouble(doc, "percent", DEFAULT_REFERRAL_COMMISSION_PERCENT),
                    amountBdt = readDouble(doc, "amountBdt", 0.0),
                    timestampMillis = readTimeMs(doc, "timestamp")
                )
            }.sortedByDescending { it.timestampMillis }
            trySend(items)
        }
        awaitClose { reg.remove() }
    }

    fun observeDeposits(uid: String): Flow<List<WalletDepositRequest>> = callbackFlow {
        val firestore = db
        if (firestore == null || uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val query = firestore.collection("wallet_deposits")
            .whereEqualTo("uid", uid)
        val reg = query.addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            val items = snap.documents.map { doc ->
                WalletDepositRequest(
                    id = doc.id,
                    uid = doc.getString("uid").orEmpty(),
                    userEmail = doc.getString("userEmail").orEmpty(),
                    method = doc.getString("method").orEmpty(),
                    senderNumber = doc.getString("senderNumber").orEmpty(),
                    trxId = doc.getString("trxId").orEmpty(),
                    amountBdt = readDouble(doc, "amountBdt", 0.0),
                    status = doc.getString("status").orEmpty().ifBlank { "pending" },
                    rejectReason = doc.getString("rejectReason").orEmpty(),
                    createdAtMillis = readTimeMs(doc, "createdAt")
                )
            }.sortedByDescending { it.createdAtMillis }
            trySend(items)
        }
        awaitClose { reg.remove() }
    }

    fun observeWithdrawals(uid: String): Flow<List<WithdrawalRequest>> = callbackFlow {
        val firestore = db
        if (firestore == null || uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val query = firestore.collection("withdrawal_requests")
            .whereEqualTo("uid", uid)
        val reg = query.addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            val items = snap.documents.map { doc ->
                WithdrawalRequest(
                    id = doc.id,
                    uid = doc.getString("uid").orEmpty(),
                    userEmail = doc.getString("userEmail").orEmpty(),
                    method = doc.getString("method").orEmpty(),
                    receiverAccount = doc.getString("receiverAccount").orEmpty(),
                    amountBdt = readDouble(doc, "amountBdt", 0.0),
                    amountUsd = readDouble(doc, "amountUsd", 0.0),
                    status = doc.getString("status").orEmpty().ifBlank { "pending" },
                    rejectReason = doc.getString("rejectReason").orEmpty(),
                    createdAtMillis = readTimeMs(doc, "createdAt")
                )
            }.sortedByDescending { it.createdAtMillis }
            trySend(items)
        }
        awaitClose { reg.remove() }
    }

    fun observeIgShopCategories(): Flow<List<IgShopCategory>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        var latestCategories: List<IgShopCategory> = emptyList()
        var stockCounts: Map<String, Int> = emptyMap()

        fun emitMerged() {
            trySend(
                latestCategories
                    .filter { it.active }
                    .map { cat -> cat.copy(availableStock = stockCounts[cat.id] ?: 0) }
                    .sortedWith(compareBy<IgShopCategory> { it.sortOrder }.thenBy { it.priceBdt })
            )
        }

        val catReg: ListenerRegistration = firestore.collection("ig_shop_categories")
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                latestCategories = snap.documents.map { doc ->
                    IgShopCategory(
                        id = doc.id,
                        title = doc.getString("title")?.trim().orEmpty().ifBlank { "Instagram ID" },
                        description = doc.getString("description")?.trim().orEmpty(),
                        priceBdt = readDouble(doc, "priceBdt", 0.0).coerceAtLeast(0.0),
                        postPurchaseNote = doc.getString("postPurchaseNote")?.trim().orEmpty(),
                        active = doc.getBoolean("active") ?: true,
                        sortOrder = (doc.getLong("sortOrder") ?: 0L).toInt()
                    )
                }
                emitMerged()
            }

        val stockReg: ListenerRegistration = firestore.collection("ig_stock")
            .whereEqualTo("status", "available")
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                val counts = mutableMapOf<String, Int>()
                for (doc in snap.documents) {
                    val catId = doc.getString("categoryId")?.trim().orEmpty()
                    if (catId.isNotEmpty()) {
                        counts[catId] = (counts[catId] ?: 0) + 1
                    }
                }
                stockCounts = counts
                emitMerged()
            }

        awaitClose {
            catReg.remove()
            stockReg.remove()
        }
    }

    fun observePurchasedAccounts(uid: String): Flow<List<PurchasedIgAccount>> = callbackFlow {
        val firestore = db
        if (firestore == null || uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val query = firestore.collection("users").document(uid)
            .collection("purchased_igs")
            .orderBy("purchasedAt", Query.Direction.DESCENDING)
        val reg = query.addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            val items = snap.documents.map { doc ->
                PurchasedIgAccount(
                    id = doc.id,
                    categoryId = doc.getString("categoryId").orEmpty(),
                    title = doc.getString("title").orEmpty(),
                    username = doc.getString("username").orEmpty(),
                    password = doc.getString("password").orEmpty(),
                    twoFactorCode = doc.getString("twoFactorCode").orEmpty(),
                    postPurchaseNote = doc.getString("postPurchaseNote").orEmpty(),
                    priceBdt = readDouble(doc, "priceBdt", 0.0),
                    purchasedAtMillis = readTimeMs(doc, "purchasedAt")
                )
            }
            trySend(items)
        }
        awaitClose { reg.remove() }
    }

    suspend fun submitWalletDeposit(
        uid: String,
        userEmail: String,
        method: PaymentMethod,
        amountBdt: Double,
        minDepositBdt: Double,
        senderInput: String,
        trxIdInput: String,
        screenshotUri: Uri?
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        val safeMin = minDepositBdt.coerceAtLeast(AppConfig.DEFAULT_MIN_DEPOSIT_BDT)
        if (!amountBdt.isFinite() || amountBdt < safeMin) {
            return Result.failure(IllegalArgumentException("Minimum deposit is ${formatBdtAmount(safeMin)}."))
        }
        val cleanSender = senderInput.trim()
        val cleanTrx = trxIdInput.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9_-]"), "")
        if (cleanSender.length < 3) {
            return Result.failure(
                IllegalArgumentException(
                    if (method == PaymentMethod.BINANCE) "Enter your Binance Pay ID or email."
                    else "Enter the sender ${method.displayName} number."
                )
            )
        }
        if (cleanTrx.length < 4 || cleanTrx.length > 64) {
            return Result.failure(IllegalArgumentException("Enter a valid unique TrxID / Order ID (min 4 chars)."))
        }

        val compressedBase64 = if (screenshotUri != null) {
            compressImageToBase64(screenshotUri)
                ?: return Result.failure(IllegalArgumentException("Could not compress screenshot. Pick a smaller image."))
        } else if (method == PaymentMethod.BINANCE) {
            return Result.failure(IllegalArgumentException("Attach a screenshot for Binance Pay deposit."))
        } else {
            ""
        }

        val deviceId = DeviceSecurityHelper.getHardwareDeviceId(context)
        val depositId = "dep_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val trxRef = firestore.collection("used_trx_ids").document(cleanTrx)
        val depositRef = firestore.collection("wallet_deposits").document(depositId)
        val paymentReqRef = firestore.collection("payment_requests").document(depositId)

        return try {
            firestore.runTransaction { tx ->
                val existingTrx = tx.get(trxRef)
                if (existingTrx.exists()) {
                    throw IllegalStateException("This TrxID has already been used.")
                }
                val trxPayload = mapOf(
                    "trxId" to cleanTrx,
                    "uid" to uid,
                    "method" to method.id,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                val depositPayload = buildMap<String, Any> {
                    put("uid", uid)
                    put("userEmail", userEmail.trim())
                    put("method", method.id)
                    put("senderNumber", cleanSender)
                    put("trxId", cleanTrx)
                    put("amountBdt", amountBdt)
                    put("amountUsd", amountBdt / AppConfig.BDT_PER_USD)
                    if (compressedBase64.isNotEmpty()) {
                        put("screenshotBase64", compressedBase64)
                    }
                    put("status", "pending")
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                val paymentReqPayload = buildMap<String, Any> {
                    put("uid", uid)
                    put("userId", uid)
                    put("userEmail", userEmail.trim().ifBlank { "user@prsocial.app" })
                    put("packageId", "wallet_deposit")
                    put("packageName", "Wallet Deposit • ${formatBdtAmount(amountBdt)}")
                    put("amountBdt", amountBdt)
                    put("durationDays", 1)
                    put("method", method.id)
                    put("senderNumber", cleanSender)
                    if (method == PaymentMethod.BINANCE) {
                        put("senderBinanceId", cleanSender)
                    }
                    put("trxId", cleanTrx)
                    if (compressedBase64.isNotEmpty()) {
                        put("screenshotBase64", compressedBase64)
                    }
                    put("requestCategory", "wallet_deposit")
                    put("status", "pending")
                    put("deviceId", deviceId)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.set(trxRef, trxPayload)
                tx.set(depositRef, depositPayload)
                tx.set(paymentReqRef, paymentReqPayload)
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "wallet_deposits/$depositId")
            Result.failure(e)
        }
    }

    suspend fun submitWithdrawal(
        uid: String,
        userEmail: String,
        method: PaymentMethod,
        receiverAccount: String,
        amountBdt: Double,
        minWithdrawBdt: Double
    ): Result<Unit> {
        val firestore = db ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        val cleanReceiver = receiverAccount.trim()
        if (cleanReceiver.length < 3 || cleanReceiver.length > 100) {
            return Result.failure(
                IllegalArgumentException(
                    if (method == PaymentMethod.BINANCE) "Enter a valid Binance Pay ID / Email."
                    else "Enter a valid ${method.displayName} account number."
                )
            )
        }
        val safeMin = minWithdrawBdt.coerceAtLeast(10.0)
        if (!amountBdt.isFinite() || amountBdt < safeMin) {
            return Result.failure(IllegalArgumentException("Minimum withdraw amount is ${formatBdtAmount(safeMin)}."))
        }

        val reqId = "wd_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val userRef = firestore.collection("users").document(uid)
        val reqRef = firestore.collection("withdrawal_requests").document(reqId)

        return try {
            firestore.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val currentBalance = readDouble(userSnap, "walletBalanceBdt", 0.0)
                if (currentBalance < amountBdt) {
                    throw IllegalStateException(
                        "Insufficient wallet balance (${formatBdtAmount(currentBalance)} available)."
                    )
                }
                val newBalance = (currentBalance - amountBdt).coerceAtLeast(0.0)
                tx.update(
                    userRef,
                    mapOf(
                        "walletBalanceBdt" to newBalance,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    reqRef,
                    mapOf(
                        "uid" to uid,
                        "userEmail" to userEmail.trim(),
                        "method" to method.id,
                        "receiverAccount" to cleanReceiver,
                        "amountBdt" to amountBdt,
                        "amountUsd" to (amountBdt / AppConfig.BDT_PER_USD),
                        "status" to "pending",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "withdrawal_requests/$reqId")
            Result.failure(e)
        }
    }

    suspend fun purchaseInstagramAccount(
        uid: String,
        category: IgShopCategory
    ): Result<PurchasedIgAccount> {
        val firestore = db ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        if (uid.isBlank()) return Result.failure(IllegalStateException("Please sign in first."))
        if (category.priceBdt <= 0.0) {
            return Result.failure(IllegalStateException("Invalid package price."))
        }

        return try {
            val stockQuerySnap = firestore.collection("ig_stock")
                .whereEqualTo("categoryId", category.id)
                .whereEqualTo("status", "available")
                .limit(5)
                .get()
                .await()

            val candidateDocs = stockQuerySnap.documents
            if (candidateDocs.isEmpty()) {
                return Result.failure(IllegalStateException("Out of stock right now. Please try again later."))
            }

            var lastError: Exception? = null
            for (candidate in candidateDocs) {
                try {
                    val purchased = attemptPurchaseCandidate(firestore, uid, category, candidate.id)
                    return Result.success(purchased)
                } catch (e: StockAlreadyClaimedException) {
                    lastError = e
                    continue
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return Result.failure(e)
                }
            }
            Result.failure(lastError ?: IllegalStateException("Stock just sold out. Please refresh and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "ig_stock/${category.id}")
            Result.failure(e)
        }
    }

    private class StockAlreadyClaimedException : IllegalStateException("Stock already sold")

    private suspend fun attemptPurchaseCandidate(
        firestore: FirebaseFirestore,
        uid: String,
        category: IgShopCategory,
        stockId: String
    ): PurchasedIgAccount {
        val orderId = "ord_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val userRef = firestore.collection("users").document(uid)
        val stockRef = firestore.collection("ig_stock").document(stockId)
        val orderRef = userRef.collection("purchased_igs").document(orderId)

        return firestore.runTransaction { tx ->
            val userSnap = tx.get(userRef)
            val currentBalance = readDouble(userSnap, "walletBalanceBdt", 0.0)
            if (currentBalance < category.priceBdt) {
                throw IllegalStateException(
                    "Insufficient wallet balance (${formatBdtAmount(currentBalance)} available, need ${category.formattedPriceBdt()})."
                )
            }

            val stockSnap = tx.get(stockRef)
            if (!stockSnap.exists() || stockSnap.getString("status") != "available") {
                throw StockAlreadyClaimedException()
            }

            val username = stockSnap.getString("username")?.trim().orEmpty()
            val password = stockSnap.getString("password")?.trim().orEmpty()
            val twoFactor = stockSnap.getString("twoFactorCode")?.trim().orEmpty()
                .ifBlank { stockSnap.getString("twoFa")?.trim().orEmpty() }
                .ifBlank { stockSnap.getString("totp")?.trim().orEmpty() }
            val note = stockSnap.getString("postPurchaseNote")?.trim().orEmpty()
                .ifBlank { category.postPurchaseNote }

            if (username.isBlank() || password.isBlank()) {
                throw StockAlreadyClaimedException()
            }

            val newBalance = (currentBalance - category.priceBdt).coerceAtLeast(0.0)
            tx.update(
                userRef,
                mapOf(
                    "walletBalanceBdt" to newBalance,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            tx.update(
                stockRef,
                mapOf(
                    "status" to "sold",
                    "soldToUid" to uid,
                    "soldAt" to FieldValue.serverTimestamp()
                )
            )
            val orderPayload = mapOf(
                "uid" to uid,
                "categoryId" to category.id,
                "stockId" to stockId,
                "title" to category.title,
                "username" to username,
                "password" to password,
                "twoFactorCode" to twoFactor,
                "postPurchaseNote" to note,
                "priceBdt" to category.priceBdt,
                "purchasedAt" to FieldValue.serverTimestamp()
            )
            tx.set(orderRef, orderPayload)

            PurchasedIgAccount(
                id = orderId,
                categoryId = category.id,
                title = category.title,
                username = username,
                password = password,
                twoFactorCode = twoFactor,
                postPurchaseNote = note,
                priceBdt = category.priceBdt,
                purchasedAtMillis = System.currentTimeMillis()
            )
        }.await()
    }

    private suspend fun compressImageToBase64(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
            var sampleSize = 1
            while (opts.outWidth / sampleSize > 1080 || opts.outHeight / sampleSize > 1080) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@withContext null
            var quality = 78
            val out = ByteArrayOutputStream()
            while (quality >= 20) {
                out.reset()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (out.size() <= AppConfig.MAX_SCREENSHOT_BYTES) {
                    bitmap.recycle()
                    return@withContext Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                }
                quality -= 10
            }
            val finalBytes = out.toByteArray()
            bitmap.recycle()
            if (finalBytes.size <= AppConfig.MAX_SCREENSHOT_BYTES) {
                Base64.encodeToString(finalBytes, Base64.NO_WRAP)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readDouble(snap: DocumentSnapshot, key: String, default: Double): Double {
        return when (val v = snap.get(key)) {
            is Number -> v.toDouble()
            is String -> v.toDoubleOrNull() ?: default
            else -> default
        }
    }

    private fun readTimeMs(snap: DocumentSnapshot, key: String): Long {
        return when (val v = snap.get(key)) {
            is Timestamp -> v.toDate().time
            is Number -> v.toLong()
            else -> 0L
        }
    }

    companion object {
        const val DEFAULT_REFERRAL_COMMISSION_PERCENT = 10.0

        fun generateReferralCode(uid: String): String {
            val clean = uid.replace(Regex("[^A-Za-z0-9]"), "").uppercase(Locale.US)
            return "PRS" + clean.take(6).padEnd(6, 'X')
        }
    }
}
