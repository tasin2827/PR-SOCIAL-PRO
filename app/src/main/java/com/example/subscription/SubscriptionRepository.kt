package com.example.subscription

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
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.google.firebase.firestore.ListenerRegistration
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.round

data class AuthoritativePlanSnapshot(
    val uid: String = "",
    val isFromCache: Boolean = true,
    val exists: Boolean = false,
    val isBlocked: Boolean = false,
    val isRevoked: Boolean = false,
    val planType: String = "none",
    val planStatus: String = "none",
    val activePackageName: String = "Free Tier",
    val expiresAtMs: Long = 0L,
    val revokedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val hasUsedTrial: Boolean = false,
    val isFamsUpRevoked: Boolean = false,
    val planTypeFamsUp: String = "none",
    val planStatusFamsUp: String = "free",
    val activePackageNameFamsUp: String = "Free Tier",
    val expiresAtFamsUpMs: Long = 0L,
    val revokedAtFamsUpMs: Long = 0L,
    val updatedAtFamsUpMs: Long = 0L,
    val hasUsedTrialFamsUp: Boolean = false,
    val rawDoc: DocumentSnapshot? = null
) {
    fun isPrSocialActive(serverNowMs: Long): Boolean {
        if (isBlocked || isRevoked || serverNowMs <= 0L) return false
        val lowerType = planType.trim().lowercase(Locale.US)
        val lowerStatus = planStatus.trim().lowercase(Locale.US)
        val activeLabel = lowerType == "combo" || lowerStatus == "combo" || lowerType != "none"
        return activeLabel && expiresAtMs > serverNowMs
    }

    fun isFamsUpActive(serverNowMs: Long): Boolean {
        if (isBlocked || serverNowMs <= 0L) return false
        val lowerType = planType.trim().lowercase(Locale.US)
        val lowerStatus = planStatus.trim().lowercase(Locale.US)
        val comboActive = !isRevoked &&
            (lowerType == "combo" || lowerStatus == "combo") &&
            expiresAtMs > serverNowMs
        if (comboActive) return true
        val famsType = planTypeFamsUp.trim().lowercase(Locale.US)
        return !isFamsUpRevoked && famsType != "none" && expiresAtFamsUpMs > serverNowMs
    }

    fun isExplicitlyInactive(): Boolean {
        return isBlocked || (
            (isRevoked || planType == "none" || planStatus in setOf("none", "revoked", "expired", "free") || expiresAtMs <= 0L) &&
                (isFamsUpRevoked || planTypeFamsUp == "none" || planStatusFamsUp in setOf("none", "revoked", "expired", "free") || expiresAtFamsUpMs <= 0L)
            )
    }
}

class SubscriptionRepository(
    private val context: Context,
    private val db: FirebaseFirestore? = FirebaseBootstrap.firestore(context),
    private val auth: FirebaseAuth? = FirebaseBootstrap.auth(context)
) {
    companion object {
        const val DEFAULT_REFERRAL_COMMISSION_PERCENT = 10.0
        private val inFlightCommissions = ConcurrentHashMap.newKeySet<String>()
        private val APPROVED_STATUSES = setOf(
            "approved", "accepted", "active", "verified", "completed", "success"
        )
        private val PACKAGE_COLLECTIONS = listOf(
            "packages", "plans", "subscription_packages", "app_packages", "app_config", "settings"
        )

        private val sharedLock = Any()
        private val _sharedPlanState = MutableStateFlow<AuthoritativePlanSnapshot?>(null)
        val sharedPlanState: StateFlow<AuthoritativePlanSnapshot?> = _sharedPlanState.asStateFlow()

        private val _sharedServerTimeOffsetMs = MutableStateFlow(0L)
        val sharedServerTimeOffsetMs: StateFlow<Long> = _sharedServerTimeOffsetMs.asStateFlow()

        private val _sharedHasVerifiedServerTime = MutableStateFlow(false)
        val sharedHasVerifiedServerTime: StateFlow<Boolean> = _sharedHasVerifiedServerTime.asStateFlow()

        private val _sharedLastSyncError = MutableStateFlow<String?>(null)
        val sharedLastSyncError: StateFlow<String?> = _sharedLastSyncError.asStateFlow()

        private var sharedUserListener: ListenerRegistration? = null
        private var sharedListenedUid: String? = null
        private val sharedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun updateSharedServerTimeOffset(offsetMs: Long) {
            _sharedServerTimeOffsetMs.value = offsetMs
            _sharedHasVerifiedServerTime.value = true
        }

        fun formatDiagTime(ms: Long): String {
            if (ms <= 0L) return "none"
            return try {
                SimpleDateFormat("MMM d HH:mm", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.format(Date(ms)) + "Z"
            } catch (_: Exception) {
                ms.toString()
            }
        }

        fun startSharedUserListener(context: Context, uid: String?) {
            if (uid.isNullOrBlank()) {
                stopSharedUserListener()
                return
            }
            val appCtx = context.applicationContext
            synchronized(sharedLock) {
                if (sharedListenedUid == uid && sharedUserListener != null) return
                sharedUserListener?.remove()
                sharedUserListener = null
                sharedListenedUid = uid
                if (_sharedPlanState.value?.uid != uid) {
                    _sharedPlanState.value = null
                }
                val firestore = FirebaseBootstrap.firestore(appCtx) ?: return
                val ref = firestore.collection("users").document(uid)
                sharedUserListener = ref.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                    // NEVER revoke/clear on transient offline, UNAVAILABLE, or timeout errors
                    if (err != null) {
                        _sharedLastSyncError.value = err.code.name
                        handleFirestoreError(err, OperationType.GET, ref.path)
                        return@addSnapshotListener
                    }
                    if (snap == null) return@addSnapshotListener
                    publishUserSnapshot(uid, snap)
                }
            }
        }

        fun stopSharedUserListener() {
            synchronized(sharedLock) {
                sharedUserListener?.remove()
                sharedUserListener = null
                sharedListenedUid = null
                _sharedPlanState.value = null
                _sharedLastSyncError.value = null
            }
        }

        fun publishUserSnapshot(uid: String, snap: DocumentSnapshot) {
            if (uid.isBlank()) return
            val parsed = parseAuthoritativePlan(uid, snap)
            val current = _sharedPlanState.value
            // Never let a stale local cache snapshot overwrite an already-verified server snapshot for the same user
            if (parsed.isFromCache && current != null && current.uid == uid && !current.isFromCache) {
                return
            }
            // If cached and document doesn't exist locally yet, ignore so UI doesn't flash revoked offline
            if (parsed.isFromCache && !parsed.exists) {
                return
            }
            if (!parsed.isFromCache) {
                _sharedLastSyncError.value = null
            }
            _sharedPlanState.value = parsed
        }

        suspend fun refreshSharedUserFromServer(context: Context, uid: String): AuthoritativePlanSnapshot? {
            if (uid.isBlank()) return null
            val firestore = FirebaseBootstrap.firestore(context.applicationContext) ?: return null
            return try {
                val snap = firestore.collection("users").document(uid).get(Source.SERVER).await()
                val parsed = parseAuthoritativePlan(uid, snap)
                _sharedLastSyncError.value = null
                _sharedPlanState.value = parsed
                parsed
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _sharedLastSyncError.value = (e as? com.google.firebase.firestore.FirebaseFirestoreException)?.code?.name
                    ?: e.javaClass.simpleName
                null
            }
        }

        fun parseAuthoritativePlan(uid: String, doc: DocumentSnapshot): AuthoritativePlanSnapshot {
            val isFromCache = doc.metadata.isFromCache
            if (!doc.exists()) {
                return AuthoritativePlanSnapshot(
                    uid = uid,
                    isFromCache = isFromCache,
                    exists = false,
                    planType = "none",
                    planStatus = "free",
                    activePackageName = "Free Tier",
                    expiresAtMs = 0L,
                    planTypeFamsUp = "none",
                    planStatusFamsUp = "free",
                    activePackageNameFamsUp = "Free Tier",
                    expiresAtFamsUpMs = 0L,
                    rawDoc = doc
                )
            }

            val isBlocked = (doc.getBoolean("isBlocked") == true) || (doc.getBoolean("banned") == true)
            val updatedAtMs = parseExpiryMillis(doc.get("updatedAt")) ?: 0L
            val hasUsedTrial = doc.getBoolean("hasUsedTrial") == true
            val hasUsedTrialFamsUp = doc.getBoolean("hasUsedTrialFamsUp") == true

            if (isBlocked) {
                return AuthoritativePlanSnapshot(
                    uid = uid,
                    isFromCache = isFromCache,
                    exists = true,
                    isBlocked = true,
                    isRevoked = true,
                    planType = "none",
                    planStatus = "blocked",
                    activePackageName = "Free Tier",
                    expiresAtMs = 0L,
                    revokedAtMs = parseExpiryMillis(doc.get("revokedAt")) ?: 0L,
                    updatedAtMs = updatedAtMs,
                    hasUsedTrial = hasUsedTrial,
                    isFamsUpRevoked = true,
                    planTypeFamsUp = "none",
                    planStatusFamsUp = "blocked",
                    activePackageNameFamsUp = "Free Tier",
                    expiresAtFamsUpMs = 0L,
                    revokedAtFamsUpMs = parseExpiryMillis(doc.get("revokedAtFamsUp")) ?: 0L,
                    updatedAtFamsUpMs = parseExpiryMillis(doc.get("updatedAtFamsUp")) ?: updatedAtMs,
                    hasUsedTrialFamsUp = hasUsedTrialFamsUp,
                    rawDoc = doc
                )
            }

            val inactivePlanLabels = setOf("none", "revoked", "free", "expired", "blocked", "banned", "")

            // 1. Parse PR Social (and Combo) fields cleanly
            val rawPlanType = doc.getString("planType")?.trim()?.lowercase(Locale.US).orEmpty()
            val rawPlanStatus = doc.getString("planStatus")?.trim()?.lowercase(Locale.US).orEmpty()
            val revokedAtMs = parseExpiryMillis(doc.get("revokedAt")) ?: 0L
            val expPrimary = parseExpiryMillis(doc.get("expiresAt"))
            val expSecondary = parseExpiryMillis(doc.get("planExpiresAt"))
            val rawExpMs = maxOf(expPrimary ?: 0L, expSecondary ?: 0L)

            val explicitlyNone = rawPlanType == "none" ||
                rawPlanType == "revoked" ||
                rawPlanStatus == "none" ||
                rawPlanStatus == "revoked"
            val explicitlyActive = !explicitlyNone && (
                rawPlanType !in inactivePlanLabels ||
                    rawPlanStatus !in inactivePlanLabels
                )
            val reapprovedAfterRevoke = revokedAtMs > 0L &&
                explicitlyActive &&
                rawExpMs > 0L &&
                (updatedAtMs == 0L || updatedAtMs >= revokedAtMs)
            val isRevoked = explicitlyNone || (revokedAtMs > 0L && !reapprovedAfterRevoke)

            val resolvedPrType: String
            val resolvedPrStatus: String
            val resolvedPrPkgName: String
            val resolvedPrExpMs: Long
            if (isRevoked) {
                resolvedPrType = "none"
                resolvedPrStatus = "revoked"
                resolvedPrPkgName = "Free Tier"
                resolvedPrExpMs = 0L
            } else if (rawExpMs <= 0L || !explicitlyActive) {
                resolvedPrType = "none"
                resolvedPrStatus = if (rawExpMs > 0L) "expired" else "free"
                resolvedPrPkgName = "Free Tier"
                resolvedPrExpMs = rawExpMs
            } else {
                val chosenStatus = rawPlanStatus.takeIf { it !in inactivePlanLabels }
                    ?: rawPlanType.takeIf { it !in inactivePlanLabels }
                    ?: "active"
                resolvedPrType = rawPlanType.takeIf { it !in inactivePlanLabels } ?: chosenStatus
                resolvedPrStatus = when (chosenStatus) {
                    "trial" -> "trial"
                    "combo" -> "combo"
                    else -> "active"
                }
                resolvedPrPkgName = doc.getString("activePackageName")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: when {
                        resolvedPrStatus == "trial" -> "4-Hour Free Trial"
                        resolvedPrType == "combo" || resolvedPrStatus == "combo" -> "Combo Pro Plan"
                        else -> "Pro Plan"
                    }
                resolvedPrExpMs = rawExpMs
            }

            // 2. Independently parse FamsUpTasks fields (NEVER skipped even if PR Social is none/revoked!)
            val rawFamsType = doc.getString("planTypeFamsUp")?.trim()?.lowercase(Locale.US).orEmpty()
            val rawFamsStatus = doc.getString("planStatusFamsUp")?.trim()?.lowercase(Locale.US).orEmpty()
            val revokedAtFamsMs = parseExpiryMillis(doc.get("revokedAtFamsUp")) ?: 0L
            val updatedAtFamsMs = parseExpiryMillis(doc.get("updatedAtFamsUp")) ?: updatedAtMs
            val expFamsPrimary = parseExpiryMillis(doc.get("expiresAtFamsUp"))
            val expFamsSecondary = parseExpiryMillis(doc.get("planExpiresAtFamsUp"))
            val rawFamsExpMs = maxOf(expFamsPrimary ?: 0L, expFamsSecondary ?: 0L)

            val famsExplicitlyNone = rawFamsType == "none" ||
                rawFamsType == "revoked" ||
                rawFamsStatus == "none" ||
                rawFamsStatus == "revoked"
            val famsExplicitlyActive = !famsExplicitlyNone && (
                rawFamsType !in inactivePlanLabels ||
                    rawFamsStatus !in inactivePlanLabels
                )
            val famsReapprovedAfterRevoke = revokedAtFamsMs > 0L &&
                famsExplicitlyActive &&
                rawFamsExpMs > 0L &&
                (updatedAtFamsMs == 0L || updatedAtFamsMs >= revokedAtFamsMs)
            val isFamsRevoked = famsExplicitlyNone || (revokedAtFamsMs > 0L && !famsReapprovedAfterRevoke)

            var resolvedFamsType: String
            var resolvedFamsStatus: String
            var resolvedFamsPkgName: String
            var resolvedFamsExpMs: Long
            if (isFamsRevoked) {
                resolvedFamsType = "none"
                resolvedFamsStatus = "revoked"
                resolvedFamsPkgName = "Free Tier"
                resolvedFamsExpMs = 0L
            } else if (rawFamsExpMs <= 0L || !famsExplicitlyActive) {
                resolvedFamsType = "none"
                resolvedFamsStatus = if (rawFamsExpMs > 0L) "expired" else "free"
                resolvedFamsPkgName = "Free Tier"
                resolvedFamsExpMs = rawFamsExpMs
            } else {
                val chosenFamsStatus = rawFamsStatus.takeIf { it !in inactivePlanLabels }
                    ?: rawFamsType.takeIf { it !in inactivePlanLabels }
                    ?: "active"
                resolvedFamsType = rawFamsType.takeIf { it !in inactivePlanLabels } ?: chosenFamsStatus
                resolvedFamsStatus = if (chosenFamsStatus == "trial") "trial" else "active"
                resolvedFamsPkgName = doc.getString("activePackageNameFamsUp")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: if (resolvedFamsStatus == "trial") "FamsUp 4-Hour Free Trial" else "FamsUp Pro Plan"
                resolvedFamsExpMs = rawFamsExpMs
            }

            // Combo on PR Social unlocks FamsUpTasks too unless explicitly revoked via FamsUp revoke
            val comboUnlocked = !isRevoked &&
                (resolvedPrType == "combo" || resolvedPrStatus == "combo") &&
                resolvedPrExpMs > 0L
            if (comboUnlocked && resolvedFamsExpMs < resolvedPrExpMs) {
                resolvedFamsType = "combo"
                resolvedFamsStatus = "combo"
                resolvedFamsPkgName = resolvedPrPkgName
                resolvedFamsExpMs = resolvedPrExpMs
            }

            return AuthoritativePlanSnapshot(
                uid = uid,
                isFromCache = isFromCache,
                exists = true,
                isBlocked = false,
                isRevoked = isRevoked,
                planType = resolvedPrType,
                planStatus = resolvedPrStatus,
                activePackageName = resolvedPrPkgName,
                expiresAtMs = resolvedPrExpMs,
                revokedAtMs = revokedAtMs,
                updatedAtMs = updatedAtMs,
                hasUsedTrial = hasUsedTrial,
                isFamsUpRevoked = isFamsRevoked && !comboUnlocked,
                planTypeFamsUp = resolvedFamsType,
                planStatusFamsUp = resolvedFamsStatus,
                activePackageNameFamsUp = resolvedFamsPkgName,
                expiresAtFamsUpMs = resolvedFamsExpMs,
                revokedAtFamsUpMs = revokedAtFamsMs,
                updatedAtFamsUpMs = updatedAtFamsMs,
                hasUsedTrialFamsUp = hasUsedTrialFamsUp,
                rawDoc = doc
            )
        }

        fun parseExpiryMillis(raw: Any?): Long? {
            return when (raw) {
                is Timestamp -> raw.toDate().time
                is Double -> {
                    if (!raw.isFinite() || raw <= 0.0) null
                    else {
                        val v = raw.toLong()
                        if (v in 1L until 1_000_000_000_000L) v * 1000L else v
                    }
                }
                is Float -> {
                    if (!raw.isFinite() || raw <= 0f) null
                    else {
                        val v = raw.toLong()
                        if (v in 1L until 1_000_000_000_000L) v * 1000L else v
                    }
                }
                is Number -> {
                    val v = raw.toLong()
                    if (v <= 0L) null
                    else if (v in 1L until 1_000_000_000_000L) v * 1000L else v
                }
                is String -> {
                    val trimmed = raw.trim()
                    if (trimmed.isEmpty()) return null
                    trimmed.toLongOrNull()?.let { v ->
                        return if (v <= 0L) null
                        else if (v in 1L until 1_000_000_000_000L) v * 1000L else v
                    }
                    trimmed.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }?.let { d ->
                        val v = d.toLong()
                        return if (v in 1L until 1_000_000_000_000L) v * 1000L else v
                    }
                    val patterns = listOf(
                        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                        "yyyy-MM-dd'T'HH:mm:ss'Z'",
                        "yyyy-MM-dd'T'HH:mm:ssXXX",
                        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                        "yyyy-MM-dd HH:mm:ss",
                        "yyyy-MM-dd"
                    )
                    for (p in patterns) {
                        try {
                            val sdf = SimpleDateFormat(p, Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("UTC")
                            }
                            sdf.parse(trimmed)?.let { return it.time }
                        } catch (_: Exception) {
                        }
                    }
                    null
                }
                else -> null
            }
        }
    }

    private fun requireUid(): String =
        auth?.currentUser?.uid ?: throw IllegalStateException("User must be signed in.")

    fun hardwareDeviceId(): String = DeviceSecurityHelper.getHardwareDeviceId(context)

    suspend fun checkDeviceTrialClaimed(deviceId: String): Boolean {
        val firestore = db ?: return false
        return try {
            val doc = firestore.collection("trial_devices").document(deviceId).get(Source.SERVER).await()
            doc.exists()
        } catch (_: Exception) {
            try {
                firestore.collection("trial_devices").document(deviceId).get().await().exists()
            } catch (_: Exception) {
                false
            }
        }
    }

    suspend fun checkFamsUpDeviceTrialClaimed(deviceId: String): Boolean {
        val firestore = db ?: return false
        return try {
            val doc = firestore.collection("trial_devices_famsup").document(deviceId).get(Source.SERVER).await()
            doc.exists()
        } catch (_: Exception) {
            try {
                firestore.collection("trial_devices_famsup").document(deviceId).get().await().exists()
            } catch (_: Exception) {
                false
            }
        }
    }

    suspend fun measureServerTimeOffsetMs(uid: String): Long {
        val firestore = db ?: return 0L
        return try {
            val pingRef = firestore.collection("users")
                .document(uid)
                .collection("meta")
                .document("time")
            val before = System.currentTimeMillis()
            pingRef.set(
                mapOf("serverPing" to FieldValue.serverTimestamp()),
                SetOptions.merge()
            ).await()
            val snap = pingRef.get(Source.SERVER).await()
            val after = System.currentTimeMillis()
            val serverMs = snap.getTimestamp("serverPing")?.toDate()?.time
                ?: return _sharedServerTimeOffsetMs.value
            val localMid = (before + after) / 2L
            val offset = serverMs - localMid
            updateSharedServerTimeOffset(offset)
            offset
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Strict rules may deny client writes to meta/time; fall back cleanly to local/last known clock
            // so serverPing errors NEVER block plan unlock.
            _sharedServerTimeOffsetMs.value
        }
    }

    fun observeUserDocument(uid: String): Flow<DocumentSnapshot?> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val ref = firestore.collection("users").document(uid)
        val reg = ref.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
            if (err != null) {
                handleFirestoreError(err, OperationType.GET, ref.path)
                return@addSnapshotListener
            }
            if (snap != null) {
                publishUserSnapshot(uid, snap)
            }
            trySend(snap)
        }
        awaitClose { reg.remove() }
    }

    suspend fun fetchUserDocumentFromServer(uid: String): DocumentSnapshot? {
        val firestore = db ?: return null
        return try {
            val snap = firestore.collection("users").document(uid).get(Source.SERVER).await()
            _sharedLastSyncError.value = null
            publishUserSnapshot(uid, snap)
            snap
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _sharedLastSyncError.value = (e as? com.google.firebase.firestore.FirebaseFirestoreException)?.code?.name
                ?: e.javaClass.simpleName
            null
        }
    }

    fun observePaymentSettings(): Flow<DynamicPaymentSettings> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            trySend(DynamicPaymentSettings())
            awaitClose { }
            return@callbackFlow
        }
        var primarySnap: DocumentSnapshot? = null
        var fallbackSnap: DocumentSnapshot? = null

        fun emitMerged() {
            trySend(mergePaymentSettings(primarySnap, fallbackSnap))
        }

        val regPrimary = firestore.collection("app_config").document("payment_settings")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ ->
                if (snap != null) {
                    primarySnap = snap
                    emitMerged()
                }
            }
        val regFallback = firestore.collection("settings").document("payment")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ ->
                if (snap != null) {
                    fallbackSnap = snap
                    emitMerged()
                }
            }
        awaitClose {
            regPrimary.remove()
            regFallback.remove()
        }
    }

    suspend fun fetchPaymentSettingsFromServer(): DynamicPaymentSettings {
        val firestore = db ?: return DynamicPaymentSettings()
        val primary = try {
            firestore.collection("app_config").document("payment_settings").get(Source.SERVER).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val fallback = try {
            firestore.collection("settings").document("payment").get(Source.SERVER).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return mergePaymentSettings(primary, fallback)
    }

    private fun mergePaymentSettings(
        primary: DocumentSnapshot?,
        fallback: DocumentSnapshot?
    ): DynamicPaymentSettings {
        fun pickString(vararg keys: String): String {
            for (snap in listOfNotNull(primary, fallback)) {
                if (!snap.exists()) continue
                for (k in keys) {
                    val v = snap.getString(k)?.trim()
                    if (!v.isNullOrEmpty()) return v
                }
            }
            return ""
        }
        return DynamicPaymentSettings(
            nagadNumber = pickString("nagadNumber", "nagad", "nagadPersonal").ifBlank { AppConfig.NAGAD_NUMBER },
            bkashNumber = pickString("bkashNumber", "bkash", "bkashPersonal").ifBlank { AppConfig.BKASH_NUMBER },
            binanceId = pickString("binanceId", "binancePayId", "binance").ifBlank { AppConfig.BINANCE_PAY_ID },
            paymentNote = pickString("paymentNote", "note", "instructions")
        )
    }

    suspend fun fetchReferralCommissionPercent(): Double {
        val firestore = db ?: return DEFAULT_REFERRAL_COMMISSION_PERCENT
        val primary = try {
            firestore.collection("app_config").document("referral_settings").get(Source.SERVER).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            try {
                firestore.collection("app_config").document("referral_settings").get().await()
            } catch (_: Exception) {
                null
            }
        }
        val primaryRate = readOptionalDouble(primary, "commissionPercent")
        if (primaryRate != null && primaryRate in 0.0..50.0) {
            return primaryRate
        }
        val fallback = try {
            firestore.collection("settings").document("referral").get(Source.SERVER).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            try {
                firestore.collection("settings").document("referral").get().await()
            } catch (_: Exception) {
                null
            }
        }
        val fallbackRate = readOptionalDouble(fallback, "commissionPercent")
        if (fallbackRate != null && fallbackRate in 0.0..50.0) {
            return fallbackRate
        }
        return DEFAULT_REFERRAL_COMMISSION_PERCENT
    }

    private fun readOptionalDouble(snap: DocumentSnapshot?, key: String): Double? {
        if (snap == null || !snap.exists()) return null
        return when (val v = snap.get(key)) {
            is Number -> v.toDouble().takeIf { it.isFinite() }
            is String -> v.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            else -> null
        }
    }

    private fun readDocDouble(snap: DocumentSnapshot, key: String, default: Double): Double {
        return readOptionalDouble(snap, key) ?: default
    }

    private fun roundTwoDecimals(value: Double): Double =
        round(value * 100.0) / 100.0

    fun observePackages(): Flow<Pair<List<SubscriptionPackage>, String>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            trySend(SubscriptionPackage.FALLBACK_PACKAGES to "Default plans active (offline)")
            awaitClose { }
            return@callbackFlow
        }
        val reg = firestore.collection("packages")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, "packages")
                    trySend(
                        SubscriptionPackage.FALLBACK_PACKAGES to
                            "Default plans active (${err.code.name})"
                    )
                    return@addSnapshotListener
                }
                val parsed = parsePackageDocs(snapshot?.documents.orEmpty())
                val sourceTag = if (snapshot?.metadata?.isFromCache == true) "cache" else "server"
                trySend(parsed to "packages ($sourceTag): ${parsed.size} active")
            }
        awaitClose { reg.remove() }
    }

    suspend fun fetchPackagesFromServerWithFallbacks(): Pair<List<SubscriptionPackage>, String> {
        val firestore = db ?: return SubscriptionPackage.FALLBACK_PACKAGES to "Default plans active (offline)"
        var lastErrorCode: String? = null
        for (colName in PACKAGE_COLLECTIONS) {
            try {
                val snap = firestore.collection(colName).get(Source.SERVER).await()
                val direct = parsePackageDocs(snap.documents)
                if (direct.isNotEmpty()) {
                    return direct to "$colName (server): ${direct.size} active"
                }
                if (colName == "app_config" || colName == "settings") {
                    for (doc in snap.documents) {
                        val nested = parseNestedPackages(doc)
                        if (nested.isNotEmpty()) {
                            return nested to "$colName/${doc.id} (server): ${nested.size} active"
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErrorCode = e.localizedMessage
            }
        }
        val diag = if (lastErrorCode != null) {
            "Default plans active (Firestore fallback)"
        } else {
            "Default plans active (ready)"
        }
        return SubscriptionPackage.FALLBACK_PACKAGES to diag
    }

    fun observePaymentRequests(uid: String): Flow<List<PaymentRequestRecord>> = callbackFlow {
        val firestore = db
        if (firestore == null) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val reg = try {
            firestore.collection("payment_requests")
                .whereEqualTo("uid", uid)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                    if (err != null) {
                        handleFirestoreError(err, OperationType.LIST, "payment_requests")
                        return@addSnapshotListener
                    }
                    val docs = snap?.documents.orEmpty()
                    val list = docs.mapNotNull { parsePaymentRequest(it) }
                        .sortedByDescending { it.createdAtMs }
                    for (doc in docs) {
                        val status = doc.getString("status")?.trim()?.lowercase(Locale.US).orEmpty()
                        val category = doc.getString("requestCategory")?.trim()?.lowercase(Locale.US).orEmpty()
                        val credited = doc.getBoolean("commissionCredited") == true
                        val refUid = doc.getString("referredBy")?.trim().orEmpty()
                        if (status in APPROVED_STATUSES &&
                            category != "wallet_deposit" &&
                            !credited &&
                            refUid.isNotEmpty() &&
                            refUid != uid
                        ) {
                            sharedScope.launch {
                                creditReferralCommissionIfPending(doc.id, uid)
                            }
                        }
                    }
                    trySend(list)
                }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "payment_requests")
            trySend(emptyList())
            null
        }
        awaitClose { reg?.remove() }
    }

    suspend fun fetchFallbackPaymentRequests(uid: String, email: String?): List<PaymentRequestRecord> {
        val firestore = db ?: return emptyList()
        val combined = linkedMapOf<String, PaymentRequestRecord>()
        val queries = buildList {
            add(firestore.collection("payment_requests").whereEqualTo("uid", uid))
            add(firestore.collection("payment_requests").whereEqualTo("userId", uid))
            if (!email.isNullOrBlank()) {
                add(firestore.collection("payment_requests").whereEqualTo("userEmail", email))
            }
        }
        for (q in queries) {
            try {
                val snap = q.get(Source.SERVER).await()
                for (doc in snap.documents) {
                    parsePaymentRequest(doc)?.let { combined[it.id] = it }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Isolated: PERMISSION_DENIED on secondary queries must never block users/{uid} sync
            }
        }
        return combined.values.sortedByDescending { it.createdAtMs }
    }

    /**
     * Atomically credits the referrer's walletBalanceBdt, totalReferralEarningsBdt, and
     * referralEarningsBdt when a referred buyer's subscription payment request is approved.
     * Guarded by both inFlightCommissions and referral_commissions/{requestId} existence
     * so each approved purchase is credited strictly once.
     */
    suspend fun creditReferralCommissionIfPending(requestId: String, buyerUid: String): Result<Boolean> {
        val firestore = db ?: return Result.success(false)
        if (requestId.isBlank() || buyerUid.isBlank()) return Result.success(false)
        if (!inFlightCommissions.add(requestId)) return Result.success(false)

        return try {
            val reqRef = firestore.collection("payment_requests").document(requestId)
            val commRef = firestore.collection("referral_commissions").document(requestId)
            val buyerRef = firestore.collection("users").document(buyerUid)
            val referralDocRef = firestore.collection("referrals").document(buyerUid)

            val preReq = reqRef.get().await()
            if (!preReq.exists()) return Result.success(false)
            val status = preReq.getString("status")?.trim()?.lowercase(Locale.US).orEmpty()
            val category = preReq.getString("requestCategory")?.trim()?.lowercase(Locale.US).orEmpty()
            val alreadyCredited = preReq.getBoolean("commissionCredited") == true
            val amountBdt = readDocDouble(preReq, "amountBdt", 0.0)
            if (status !in APPROVED_STATUSES || category == "wallet_deposit" || alreadyCredited || amountBdt <= 0.0) {
                return Result.success(false)
            }

            var referrerUid = preReq.getString("referredBy")?.trim().orEmpty()
            if (referrerUid.isBlank()) {
                val buyerSnap = buyerRef.get().await()
                referrerUid = buyerSnap.getString("referredBy")?.trim().orEmpty()
            }
            if (referrerUid.isBlank() || referrerUid == buyerUid) {
                return Result.success(false)
            }

            val ratePercent = readOptionalDouble(preReq, "commissionPercent")
                ?.takeIf { it in 0.0..50.0 }
                ?: fetchReferralCommissionPercent()
            val presetAmount = readOptionalDouble(preReq, "commissionAmountBdt")
                ?.takeIf { it > 0.0 }
            val commissionAmount = roundTwoDecimals(
                (presetAmount ?: (amountBdt * (ratePercent / 100.0)))
                    .coerceAtMost(amountBdt * 0.5)
            )
            if (commissionAmount <= 0.0) return Result.success(false)

            val packageName = preReq.getString("packageName")?.trim().orEmpty().ifBlank { "Package" }
            val buyerEmail = preReq.getString("userEmail")?.trim().orEmpty()
                .ifBlank { auth?.currentUser?.email.orEmpty() }
            val referrerRef = firestore.collection("users").document(referrerUid)

            val credited = firestore.runTransaction { tx ->
                val freshReq = tx.get(reqRef)
                val freshComm = tx.get(commRef)
                val freshReferrer = tx.get(referrerRef)
                val freshReferralDoc = tx.get(referralDocRef)
                if (!freshReq.exists() || freshComm.exists() || !freshReferrer.exists()) {
                    return@runTransaction false
                }
                if (freshReq.getBoolean("commissionCredited") == true) {
                    return@runTransaction false
                }
                val prevBal = readDocDouble(freshReferrer, "walletBalanceBdt", 0.0)
                val prevTotalEarn = readDocDouble(freshReferrer, "totalReferralEarningsBdt", 0.0)
                val prevEarn = readDocDouble(freshReferrer, "referralEarningsBdt", 0.0)
                val prevRefTotal = if (freshReferralDoc.exists()) {
                    readDocDouble(freshReferralDoc, "totalCommissionsBdt", 0.0)
                } else 0.0

                tx.set(
                    commRef,
                    mapOf(
                        "type" to "referral_bonus",
                        "requestId" to requestId,
                        "referrerUid" to referrerUid,
                        "referredUid" to buyerUid,
                        "fromUserEmail" to buyerEmail,
                        "packageName" to packageName,
                        "packagePriceBdt" to amountBdt,
                        "percent" to ratePercent,
                        "amountBdt" to commissionAmount,
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )

                val existingReqReferrer = freshReq.getString("referredBy")?.trim().orEmpty()
                val reqUpdates = if (existingReqReferrer.isBlank()) {
                    mapOf(
                        "referredBy" to referrerUid,
                        "commissionPercent" to ratePercent,
                        "commissionAmountBdt" to commissionAmount,
                        "commissionCredited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                } else {
                    mapOf(
                        "commissionCredited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                }
                tx.update(reqRef, reqUpdates)
                tx.update(
                    referrerRef,
                    mapOf(
                        "walletBalanceBdt" to roundTwoDecimals(prevBal + commissionAmount),
                        "totalReferralEarningsBdt" to roundTwoDecimals(prevTotalEarn + commissionAmount),
                        "referralEarningsBdt" to roundTwoDecimals(prevEarn + commissionAmount),
                        "lastCommissionReqId" to requestId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (freshReferralDoc.exists()) {
                    val newRefTotal = roundTwoDecimals(prevRefTotal + commissionAmount)
                    tx.update(
                        referralDocRef,
                        mapOf(
                            "totalCommissionsBdt" to newRefTotal,
                            "rewardCredited" to true,
                            "rewardAmountBdt" to newRefTotal,
                            "lastCommissionReqId" to requestId,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                true
            }.await()
            Result.success(credited)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "referral_commissions/$requestId")
            Result.failure(e)
        } finally {
            inFlightCommissions.remove(requestId)
        }
    }

    /**
     * Disabled as a plan-unlock override: users/{uid} is the single authoritative source of truth.
     * Old "approved" payment_requests documents MUST NEVER re-enable a plan when Admin sets
     * planType == "none", sets revokedAt, blocks the user, or clears expiresAt/planExpiresAt.
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun selfHealApprovedPlan(
        uid: String,
        request: PaymentRequestRecord,
        currentExpiresAtMs: Long
    ): Result<Unit> = Result.success(Unit)

    suspend fun activateFourHourTrial(serverOffsetMs: Long = 0L): Result<Long> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firebase not initialized."))
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val effectiveOffset = if (serverOffsetMs != 0L) serverOffsetMs else measureServerTimeOffsetMs(uid)
        val deviceId = hardwareDeviceId()
        val trialRef = firestore.collection("trial_devices").document(deviceId)
        val userRef = firestore.collection("users").document(uid)
        val email = auth?.currentUser?.email ?: ""
        val displayName = auth?.currentUser?.displayName?.trim().orEmpty()

        return try {
            val expiresAtMs = firestore.runTransaction { tx ->
                val existingTrial = tx.get(trialRef)
                if (existingTrial.exists()) {
                    throw IllegalStateException("This device has already used its 1-time free trial.")
                }
                val userSnap = tx.get(userRef)
                if (userSnap.exists() && userSnap.getBoolean("hasUsedTrial") == true) {
                    throw IllegalStateException("This account has already claimed its free trial.")
                }

                val computedExpiryMs = System.currentTimeMillis() + effectiveOffset + AppConfig.TRIAL_DURATION_MS
                val expiryTs = Timestamp(Date(computedExpiryMs))

                tx.set(
                    trialRef,
                    mapOf(
                        "deviceId" to deviceId,
                        "uid" to uid,
                        "claimedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (userSnap.exists()) {
                    tx.update(
                        userRef,
                        mapOf(
                            "hasUsedTrial" to true,
                            "planStatus" to "trial",
                            "planType" to "trial",
                            "activePackageName" to "4-Hour Free Trial",
                            "planExpiresAt" to expiryTs,
                            "expiresAt" to expiryTs,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    val token = "sess_${UUID.randomUUID().toString().replace("-", "").take(20)}"
                    val createMap = buildMap<String, Any> {
                        put("uid", uid)
                        if (displayName.isNotEmpty()) put("displayName", displayName.take(100))
                        put("email", email)
                        put("boundDeviceId", deviceId)
                        put("activeSessionToken", token)
                        put("hasUsedTrial", true)
                        put("planStatus", "trial")
                        put("planType", "trial")
                        put("activePackageName", "4-Hour Free Trial")
                        put("planExpiresAt", expiryTs)
                        put("expiresAt", expiryTs)
                        put("createdAt", FieldValue.serverTimestamp())
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                    tx.set(userRef, createMap)
                }
                computedExpiryMs
            }.await()
            Result.success(expiresAtMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, trialRef.path)
            Result.failure(e)
        }
    }

    suspend fun activateFamsUpFourHourTrial(serverOffsetMs: Long = 0L): Result<Long> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firebase not initialized."))
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val effectiveOffset = if (serverOffsetMs != 0L) serverOffsetMs else measureServerTimeOffsetMs(uid)
        val deviceId = hardwareDeviceId()
        val trialRef = firestore.collection("trial_devices_famsup").document(deviceId)
        val userRef = firestore.collection("users").document(uid)
        val email = auth?.currentUser?.email ?: ""
        val displayName = auth?.currentUser?.displayName?.trim().orEmpty()

        return try {
            val expiresAtMs = firestore.runTransaction { tx ->
                val existingTrial = tx.get(trialRef)
                if (existingTrial.exists()) {
                    throw IllegalStateException("This device has already used its FamsUpTasks 4-Hour Free Trial.")
                }
                val userSnap = tx.get(userRef)
                if (userSnap.exists() && userSnap.getBoolean("hasUsedTrialFamsUp") == true) {
                    throw IllegalStateException("This account has already claimed its FamsUpTasks free trial.")
                }

                val computedExpiryMs = System.currentTimeMillis() + effectiveOffset + AppConfig.TRIAL_DURATION_MS
                val expiryTs = Timestamp(Date(computedExpiryMs))

                tx.set(
                    trialRef,
                    mapOf(
                        "deviceId" to deviceId,
                        "uid" to uid,
                        "claimedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (userSnap.exists()) {
                    tx.update(
                        userRef,
                        mapOf(
                            "hasUsedTrialFamsUp" to true,
                            "planStatusFamsUp" to "trial",
                            "planTypeFamsUp" to "trial",
                            "activePackageNameFamsUp" to "FamsUp 4-Hour Free Trial",
                            "planExpiresAtFamsUp" to expiryTs,
                            "expiresAtFamsUp" to expiryTs,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    val token = "sess_${UUID.randomUUID().toString().replace("-", "").take(20)}"
                    val createMap = buildMap<String, Any> {
                        put("uid", uid)
                        if (displayName.isNotEmpty()) put("displayName", displayName.take(100))
                        put("email", email)
                        put("boundDeviceId", deviceId)
                        put("activeSessionToken", token)
                        put("hasUsedTrial", false)
                        put("hasUsedTrialFamsUp", true)
                        put("planStatus", "free")
                        put("planStatusFamsUp", "trial")
                        put("planTypeFamsUp", "trial")
                        put("activePackageNameFamsUp", "FamsUp 4-Hour Free Trial")
                        put("planExpiresAtFamsUp", expiryTs)
                        put("expiresAtFamsUp", expiryTs)
                        put("createdAt", FieldValue.serverTimestamp())
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                    tx.set(userRef, createMap)
                }
                computedExpiryMs
            }.await()
            Result.success(expiresAtMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, trialRef.path)
            Result.failure(e)
        }
    }

    suspend fun submitPaymentRequest(
        pkg: SubscriptionPackage,
        method: PaymentMethod,
        senderInput: String,
        trxIdInput: String,
        screenshotUri: Uri?
    ): Result<String> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firebase not initialized."))
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val email = auth?.currentUser?.email ?: "user@prsocial.app"
        val cleanSender = senderInput.trim()
        val rawTrx = trxIdInput.trim()
        val sanitizedTrxId = rawTrx.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")

        if (cleanSender.length < 3) {
            return Result.failure(IllegalArgumentException("Enter a valid sender number or Binance ID."))
        }
        if (sanitizedTrxId.length < 3) {
            return Result.failure(IllegalArgumentException("Enter a valid Transaction / Order ID."))
        }

        val screenshotBase64: String? = if (method == PaymentMethod.BINANCE) {
            if (screenshotUri == null) {
                return Result.failure(IllegalArgumentException("Binance Pay requires a payment screenshot."))
            }
            compressUriToJpegBase64(screenshotUri)
                ?: return Result.failure(IllegalStateException("Unable to compress payment screenshot under 150KB."))
        } else {
            screenshotUri?.let { compressUriToJpegBase64(it) }
        }

        val trxDocRef = firestore.collection("used_trx_ids").document(sanitizedTrxId)
        val requestId = "pay_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        val reqRef = firestore.collection("payment_requests").document(requestId)
        val deviceId = hardwareDeviceId()

        return try {
            val existingTrx = trxDocRef.get(Source.SERVER).await()
            if (existingTrx.exists()) {
                return Result.failure(IllegalStateException("This Transaction ID has already been submitted."))
            }

            // Read permanent referrer link so every package purchase/renewal rewards the referrer
            val buyerSnap = try {
                firestore.collection("users").document(uid).get(Source.SERVER).await()
            } catch (_: Exception) {
                try {
                    firestore.collection("users").document(uid).get().await()
                } catch (_: Exception) {
                    null
                }
            }
            val referrerUid = buyerSnap?.getString("referredBy")?.trim().orEmpty()
            val hasValidReferrer = referrerUid.isNotEmpty() && referrerUid != uid
            val commissionPercent = if (hasValidReferrer) fetchReferralCommissionPercent() else 0.0
            val commissionBdt = if (hasValidReferrer) {
                roundTwoDecimals(pkg.priceBdt * (commissionPercent / 100.0))
            } else {
                0.0
            }

            val targetModule = pkg.normalizedModule()
            val reqPayload = buildMap<String, Any> {
                put("uid", uid)
                put("userId", uid)
                put("userEmail", email)
                put("packageId", pkg.id)
                put("packageName", pkg.name.take(100))
                put("targetModule", targetModule)
                put("amountBdt", pkg.priceBdt)
                put("durationDays", pkg.durationDays.coerceAtLeast(1))
                put("method", method.id)
                put("senderNumber", cleanSender.take(80))
                if (method == PaymentMethod.BINANCE) {
                    put("senderBinanceId", cleanSender.take(80))
                }
                put("trxId", rawTrx.take(80))
                if (!screenshotBase64.isNullOrBlank()) {
                    put("screenshotBase64", screenshotBase64)
                }
                if (hasValidReferrer) {
                    put("referredBy", referrerUid)
                    put("commissionPercent", commissionPercent)
                    put("commissionAmountBdt", commissionBdt)
                    put("commissionCredited", false)
                }
                put("status", "pending")
                put("deviceId", deviceId)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = firestore.batch()
            batch.set(
                trxDocRef,
                mapOf(
                    "trxId" to sanitizedTrxId,
                    "uid" to uid,
                    "method" to method.id,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(reqRef, reqPayload)
            batch.commit().await()
            Result.success(requestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, reqRef.path)
            Result.failure(e)
        }
    }

    suspend fun redeemActivationCode(
        rawCode: String,
        targetPackage: SubscriptionPackage,
        serverOffsetMs: Long = 0L
    ): Result<String> {
        val firestore = db ?: return Result.failure(IllegalStateException("Firebase not initialized."))
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanCode = rawCode.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "")
        if (cleanCode.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter an activation code first."))
        }

        val effectiveOffset = if (serverOffsetMs != 0L) serverOffsetMs else measureServerTimeOffsetMs(uid)
        val codeRef = firestore.collection("activation_codes").document(cleanCode)
        val userRef = firestore.collection("users").document(uid)

        return try {
            val finalDays = firestore.runTransaction { tx ->
                val codeSnap = tx.get(codeRef)
                if (!codeSnap.exists()) {
                    throw IllegalArgumentException("Invalid or unknown activation code.")
                }

                val isActive = codeSnap.getBoolean("active")
                    ?: codeSnap.getBoolean("isActive")
                    ?: false
                val isUsed = codeSnap.getBoolean("isUsed") ?: false
                val maxUses = (codeSnap.get("maxUses") as? Number)?.toLong()
                val usedCount = (codeSnap.get("usedCount") as? Number)?.toLong() ?: 0L

                if (!isActive || isUsed || (maxUses != null && maxUses > 0L && usedCount >= maxUses)) {
                    throw IllegalStateException("This activation code is expired or already used.")
                }

                val targetScope = codeSnap.getString("targetPackage")?.trim().orEmpty()
                if (targetScope.isNotEmpty() &&
                    !targetScope.equals("any", ignoreCase = true) &&
                    !targetScope.equals(targetPackage.id, ignoreCase = true) &&
                    !targetScope.equals(targetPackage.packageType, ignoreCase = true) &&
                    !targetScope.equals(targetPackage.name, ignoreCase = true)
                ) {
                    throw IllegalArgumentException("This code is not valid for ${targetPackage.name}.")
                }

                val rawCodeModule = ((codeSnap.getString("targetModule")
                    ?: codeSnap.getString("module"))?.trim()?.lowercase(Locale.US)).orEmpty()
                val pkgModule = targetPackage.normalizedModule()
                if (rawCodeModule.isNotEmpty() && rawCodeModule != "any") {
                    val normCodeModule = SubscriptionPackage.normalizeModuleId(rawCodeModule)
                    if (normCodeModule != pkgModule) {
                        val expectedLabel = when (normCodeModule) {
                            SubscriptionPackage.MODULE_COMBO -> "Combo"
                            SubscriptionPackage.MODULE_FAMSUP -> "FamsUpTasks"
                            else -> "PR Social"
                        }
                        throw IllegalArgumentException("This code is only valid for $expectedLabel packages.")
                    }
                }
                val effectiveModule = if (rawCodeModule.isNotEmpty() && rawCodeModule != "any") {
                    SubscriptionPackage.normalizeModuleId(rawCodeModule)
                } else {
                    pkgModule
                }

                val codeDays = (codeSnap.get("durationDays") as? Number)?.toInt()
                val days = if (targetScope.equals("any", ignoreCase = true)) {
                    targetPackage.durationDays.coerceAtLeast(1)
                } else {
                    (codeDays ?: targetPackage.durationDays).coerceAtLeast(1)
                }
                val expiresAtMs = System.currentTimeMillis() + effectiveOffset + days * 86_400_000L
                val expiryTs = Timestamp(Date(expiresAtMs))

                val nextUsedCount = usedCount + 1L
                val remainsActive = maxUses != null && maxUses > 0L && nextUsedCount < maxUses
                val nowUsed = !remainsActive

                tx.update(
                    codeRef,
                    mapOf(
                        "usedCount" to nextUsedCount,
                        "active" to remainsActive,
                        "isActive" to remainsActive,
                        "isUsed" to nowUsed,
                        "usedByUid" to uid,
                        "usedAt" to FieldValue.serverTimestamp()
                    )
                )
                val userUpdateFields = when (effectiveModule) {
                    SubscriptionPackage.MODULE_FAMSUP -> mapOf(
                        "planStatusFamsUp" to "active",
                        "planTypeFamsUp" to "active",
                        "activePackageNameFamsUp" to targetPackage.name.take(100),
                        "planExpiresAtFamsUp" to expiryTs,
                        "expiresAtFamsUp" to expiryTs,
                        "redeemedCodeFamsUp" to cleanCode,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    SubscriptionPackage.MODULE_COMBO -> mapOf(
                        "planStatus" to "combo",
                        "planType" to "combo",
                        "activePackageName" to targetPackage.name.take(100),
                        "planExpiresAt" to expiryTs,
                        "expiresAt" to expiryTs,
                        "planStatusFamsUp" to "active",
                        "planTypeFamsUp" to "active",
                        "activePackageNameFamsUp" to targetPackage.name.take(100),
                        "planExpiresAtFamsUp" to expiryTs,
                        "expiresAtFamsUp" to expiryTs,
                        "redeemedCode" to cleanCode,
                        "activatedByCode" to cleanCode,
                        "redeemedCodeFamsUp" to cleanCode,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    else -> mapOf(
                        "planStatus" to "active",
                        "planType" to "active",
                        "activePackageName" to targetPackage.name.take(100),
                        "planExpiresAt" to expiryTs,
                        "expiresAt" to expiryTs,
                        "redeemedCode" to cleanCode,
                        "activatedByCode" to cleanCode,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                }
                tx.update(userRef, userUpdateFields)
                days
            }.await()
            Result.success("${targetPackage.name} activated for $finalDays days!")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, codeRef.path)
            Result.failure(e)
        }
    }

    private fun compressUriToJpegBase64(uri: Uri): String? {
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            val original = input.use { BitmapFactory.decodeStream(it) } ?: return null
            val maxDim = 800
            val scale = minOf(1.0f, maxDim.toFloat() / maxOf(original.width, original.height).coerceAtLeast(1))
            val scaled = if (scale < 1.0f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * scale).toInt().coerceAtLeast(1),
                    (original.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                original
            }

            var quality = 65
            var bytes: ByteArray
            do {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                bytes = out.toByteArray()
                quality -= 10
            } while (bytes.size > AppConfig.MAX_SCREENSHOT_BYTES && quality >= 25)

            if (scaled !== original) scaled.recycle()
            original.recycle()

            if (bytes.size > AppConfig.MAX_SCREENSHOT_BYTES) null
            else Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun parsePackageDocs(docs: List<DocumentSnapshot>): List<SubscriptionPackage> {
        return docs.mapNotNull { doc ->
            val data = doc.data ?: return@mapNotNull null
            val activeFlag = (data["active"] as? Boolean)
                ?: (data["isActive"] as? Boolean)
                ?: (data["enabled"] as? Boolean)
                ?: true
            if (!activeFlag) return@mapNotNull null

            val name = (data["name"] as? String)
                ?: (data["title"] as? String)
                ?: (data["packageName"] as? String)
                ?: return@mapNotNull null
            val desc = (data["description"] as? String)
                ?: (data["details"] as? String)
                ?: (data["subtitle"] as? String)
                ?: "Full 24/7 Automation Access"
            val price = ((data["price"] as? Number)
                ?: (data["amount"] as? Number)
                ?: (data["priceBdt"] as? Number)
                ?: (data["bdt"] as? Number))?.toDouble() ?: return@mapNotNull null
            val days = ((data["durationDays"] as? Number)
                ?: (data["days"] as? Number)
                ?: (data["validityDays"] as? Number))?.toInt() ?: 30
            val pkgType = (data["packageType"] as? String) ?: ""
            val rawModule = (data["module"] as? String)
                ?: (data["targetModule"] as? String)
                ?: (data["appModule"] as? String)
            val normModule = SubscriptionPackage.normalizeModuleId(rawModule)

            SubscriptionPackage(
                id = doc.id,
                packageType = pkgType,
                module = normModule,
                name = name,
                description = desc,
                priceBdt = price,
                durationDays = days.coerceAtLeast(1),
                isActive = activeFlag
            )
        }.sortedBy { it.priceBdt }
    }

    private fun parseNestedPackages(doc: DocumentSnapshot): List<SubscriptionPackage> {
        val rawList = doc.get("packages") as? List<*> ?: return emptyList()
        return rawList.mapIndexedNotNull { idx, item ->
            val map = item as? Map<*, *> ?: return@mapIndexedNotNull null
            val activeFlag = (map["active"] as? Boolean)
                ?: (map["isActive"] as? Boolean)
                ?: true
            if (!activeFlag) return@mapIndexedNotNull null
            val name = (map["name"] as? String) ?: (map["title"] as? String) ?: return@mapIndexedNotNull null
            val desc = (map["description"] as? String) ?: (map["details"] as? String) ?: "Automation Plan"
            val price = ((map["price"] as? Number)
                ?: (map["amount"] as? Number)
                ?: (map["priceBdt"] as? Number))?.toDouble() ?: return@mapIndexedNotNull null
            val days = ((map["durationDays"] as? Number) ?: (map["days"] as? Number))?.toInt() ?: 30
            val pkgType = (map["packageType"] as? String) ?: ""
            val rawModule = (map["module"] as? String)
                ?: (map["targetModule"] as? String)
                ?: (map["appModule"] as? String)
            val normModule = SubscriptionPackage.normalizeModuleId(rawModule)
            SubscriptionPackage(
                id = (map["id"] as? String) ?: "pkg_$idx",
                packageType = pkgType,
                module = normModule,
                name = name,
                description = desc,
                priceBdt = price,
                durationDays = days.coerceAtLeast(1),
                isActive = activeFlag
            )
        }.sortedBy { it.priceBdt }
    }

    private fun parsePaymentRequest(doc: DocumentSnapshot): PaymentRequestRecord? {
        val data = doc.data ?: return null
        val status = (data["status"] as? String)?.trim()?.lowercase() ?: "pending"
        val pkgName = (data["packageName"] as? String) ?: "Subscription"
        val amount = (data["amountBdt"] as? Number)?.toDouble()
            ?: (data["amount"] as? Number)?.toDouble() ?: 0.0
        val days = (data["durationDays"] as? Number)?.toInt() ?: 30
        val method = (data["method"] as? String) ?: "bkash"
        val trxId = (data["trxId"] as? String) ?: ""
        val targetModule = SubscriptionPackage.normalizeModuleId(
            (data["targetModule"] as? String) ?: (data["module"] as? String)
        )
        val rejectReason = ((data["rejectReason"] as? String)
            ?: (data["rejectionReason"] as? String)
            ?: (data["reason"] as? String))?.trim().orEmpty()
        val createdAtMs = parseFlexibleTimeMs(data["createdAt"]) ?: 0L
        val updatedAtMs = parseFlexibleTimeMs(data["updatedAt"]) ?: createdAtMs
        val explicitExpires = parseFlexibleTimeMs(data["planExpiresAt"])
            ?: parseFlexibleTimeMs(data["expiresAt"])

        return PaymentRequestRecord(
            id = doc.id,
            packageName = pkgName,
            amountBdt = amount,
            durationDays = days,
            method = method,
            trxId = trxId,
            status = status,
            targetModule = targetModule,
            rejectReason = rejectReason,
            createdAtMs = createdAtMs,
            updatedAtMs = updatedAtMs,
            explicitExpiresAtMs = explicitExpires
        )
    }

    fun parseFlexibleTimeMs(raw: Any?): Long? = parseExpiryMillis(raw)
}
