package com.example.auth

import android.content.Context
import android.util.Log
import com.example.config.FirebaseBootstrap
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.security.DeviceSecurityHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class UserSecurityStatus(
    val isBlocked: Boolean = false,
    val banReason: String = "",
    val isPlanRevoked: Boolean = false,
    val boundDeviceId: String = "",
    val activeSessionToken: String = "",
    val fromServer: Boolean = false
)

class AccountBlockedException(message: String) : IllegalStateException(message)

class DeviceMismatchException(message: String) : IllegalStateException(message)

class AuthRepository(
    private val context: Context,
    private val auth: FirebaseAuth? = FirebaseBootstrap.auth(context),
    private val db: FirebaseFirestore? = FirebaseBootstrap.firestore(context)
) {
    companion object {
        const val SESSION_CONFLICT_MESSAGE =
            "This account is already logged in on another device. To log in here, please log out from that device first."
        const val EMAIL_ALREADY_REGISTERED_MESSAGE =
            "Email already registered. Please Login."
        private const val PREFS_SESSION = "pr_social_active_session"
        private const val KEY_PREFIX_TOKEN = "session_token_"
        private const val ACTIVE_SESSION_TIMEOUT_MS = 3L * 60L * 1000L
        private val authFlowActive = AtomicBoolean(false)

        fun isAuthFlowInProgress(): Boolean = authFlowActive.get()
    }

    private val sessionPrefs = context.applicationContext
        .getSharedPreferences(PREFS_SESSION, Context.MODE_PRIVATE)

    private val missingFirebaseMessage =
        "Firebase is not initialized in this APK. Ensure app/google-services.json for com.tasin.prsocialpro is included in the build."

    fun getLocalSessionToken(uid: String): String {
        if (uid.isBlank()) return ""
        return sessionPrefs.getString("$KEY_PREFIX_TOKEN$uid", "").orEmpty()
    }

    private fun saveLocalSessionToken(uid: String, token: String) {
        if (uid.isBlank()) return
        sessionPrefs.edit().putString("$KEY_PREFIX_TOKEN$uid", token).apply()
    }

    fun clearLocalSessionToken(uid: String) {
        if (uid.isBlank()) return
        sessionPrefs.edit().remove("$KEY_PREFIX_TOKEN$uid").apply()
    }

    fun observeAuthState(): Flow<FirebaseUser?> = callbackFlow {
        val firebaseAuth = auth
        if (firebaseAuth == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { fa ->
            trySend(fa.currentUser)
        }
        firebaseAuth.addAuthStateListener(listener)
        awaitClose { firebaseAuth.removeAuthStateListener(listener) }
    }

    fun currentUser(): FirebaseUser? = auth?.currentUser

    fun observeUserSecurityStatus(uid: String): Flow<UserSecurityStatus> = callbackFlow {
        val firestore = db
        if (firestore == null || uid.isBlank()) {
            trySend(UserSecurityStatus())
            awaitClose { }
            return@callbackFlow
        }
        val ref = firestore.collection("users").document(uid)
        val reg = ref.addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
            if (err != null || snap == null || !snap.exists()) {
                return@addSnapshotListener
            }
            trySend(parseSecurityStatus(snap))
        }
        awaitClose { reg.remove() }
    }

    suspend fun fetchServerSecurityStatus(uid: String): UserSecurityStatus? {
        val firestore = db ?: return null
        if (uid.isBlank()) return null
        return try {
            val snap = firestore.collection("users").document(uid).get(Source.SERVER).await()
            if (!snap.exists()) null else parseSecurityStatus(snap)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun parseSecurityStatus(snap: DocumentSnapshot): UserSecurityStatus {
        val isBlocked = (snap.getBoolean("isBlocked") == true) || (snap.getBoolean("banned") == true)
        val banReason = snap.getString("banReason")?.trim().orEmpty()
        val status = (snap.getString("planStatus") ?: snap.getString("planType"))?.lowercase().orEmpty()
        val hasExpiry = snap.get("planExpiresAt") != null || snap.get("expiresAt") != null
        val isPlanRevoked = !snap.metadata.isFromCache && !hasExpiry && status in setOf("none", "revoked", "free")
        val boundDeviceId = snap.getString("boundDeviceId").orEmpty()
        val activeSessionToken = snap.getString("activeSessionToken").orEmpty()
        return UserSecurityStatus(
            isBlocked = isBlocked,
            banReason = banReason,
            isPlanRevoked = isPlanRevoked,
            boundDeviceId = boundDeviceId,
            activeSessionToken = activeSessionToken,
            fromServer = !snap.metadata.isFromCache
        )
    }

    suspend fun loginWithEmail(
        email: String,
        password: String,
        forceLogin: Boolean = false
    ): Result<FirebaseUser> {
        val firebaseAuth = auth ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        val integrity = DeviceSecurityHelper.verifyAppIntegrity(context)
        if (!integrity.isSafe) {
            return Result.failure(IllegalStateException(integrity.reason ?: "Unsupported cloned environment."))
        }

        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@") || password.length < 6) {
            return Result.failure(IllegalArgumentException("Enter a valid email and password (min 6 characters)."))
        }

        authFlowActive.set(true)
        return try {
            val result = firebaseAuth.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: error("Authentication failed: user missing.")
            val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
            verifyAndBindDevice(
                user = user,
                hardwareId = hardwareId,
                isFreshLogin = true,
                forceLogin = forceLogin
            )
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            authFlowActive.set(false)
        }
    }

    suspend fun signUpWithEmail(
        name: String,
        email: String,
        password: String,
        telegramUsername: String = "",
        referralCodeInput: String = ""
    ): Result<FirebaseUser> {
        val firebaseAuth = auth ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        val integrity = DeviceSecurityHelper.verifyAppIntegrity(context)
        if (!integrity.isSafe) {
            return Result.failure(IllegalStateException(integrity.reason ?: "Unsupported cloned environment."))
        }

        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your name."))
        }

        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }

        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
        }

        val cleanTelegram = telegramUsername.trim()
        val normalizedReferral = referralCodeInput.trim().uppercase()
            .replace(Regex("[^A-Z0-9_-]"), "")

        authFlowActive.set(true)
        return try {
            val result = firebaseAuth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: error("Account creation failed.")
            // Save local session token immediately BEFORE creating Firestore doc so listeners never collide
            val freshSessionToken = UUID.randomUUID().toString()
            saveLocalSessionToken(user.uid, freshSessionToken)
            try {
                val profileUpdates = UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanName)
                    .build()
                user.updateProfile(profileUpdates).await()
            } catch (_: Exception) {
                // Non-fatal if Auth profile update fails; Firestore still stores displayName
            }
            val referrerUid = resolveReferrerUid(normalizedReferral, user.uid)
            val linkedCode = if (referrerUid != null) normalizedReferral else null
            val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
            createUserDocument(
                user = user,
                hardwareId = hardwareId,
                displayName = cleanName,
                telegramUsername = cleanTelegram,
                referredBy = referrerUid,
                referredByCode = linkedCode,
                sessionTokenOverride = freshSessionToken
            )
            if (referrerUid != null) {
                recordReferralSignup(referrerUid, user.uid, cleanEmail, normalizedReferral)
            }
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (_: FirebaseAuthUserCollisionException) {
            Result.failure(IllegalStateException(EMAIL_ALREADY_REGISTERED_MESSAGE))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            authFlowActive.set(false)
        }
    }

    private suspend fun resolveReferrerUid(code: String, selfUid: String): String? {
        val cleanCode = code.trim().uppercase()
        if (cleanCode.length < 4) return null
        val firestore = db ?: return null
        return try {
            val snap = firestore.collection("referral_codes").document(cleanCode).get().await()
            val ownerUid = snap.getString("uid")?.trim().orEmpty()
            if (snap.exists() && ownerUid.isNotEmpty() && ownerUid != selfUid) ownerUid else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun ensureReferralCodeIndex(uid: String, email: String, snap: DocumentSnapshot) {
        val firestore = db ?: return
        if (uid.isBlank()) return
        try {
            val existingCode = snap.getString("referralCode")?.trim().orEmpty().uppercase()
            val code = existingCode.ifBlank { "PRS" + uid.take(6).uppercase() }
            if (existingCode.isBlank()) {
                firestore.collection("users").document(uid).update(
                    mapOf(
                        "referralCode" to code,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val cleanEmail = email.trim().ifBlank { snap.getString("email")?.trim().orEmpty() }
            val codeRef = firestore.collection("referral_codes").document(code)
            codeRef.set(
                mapOf(
                    "uid" to uid,
                    "code" to code,
                    "email" to cleanEmail,
                    "createdAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best-effort index backfill for legacy accounts
        }
    }

    private suspend fun recordReferralSignup(
        referrerUid: String,
        newUid: String,
        newEmail: String,
        referredByCode: String
    ) {
        val firestore = db ?: return
        try {
            firestore.collection("referrals").document(newUid).set(
                buildMap<String, Any> {
                    put("referrerUid", referrerUid)
                    put("referredUid", newUid)
                    put("referredEmail", newEmail)
                    if (referredByCode.isNotBlank()) {
                        put("referredByCode", referredByCode)
                    }
                    put("totalCommissionsBdt", 0.0)
                    put("rewardCredited", false)
                    put("rewardAmountBdt", 0.0)
                    put("createdAt", FieldValue.serverTimestamp())
                }
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best-effort; sign-up itself succeeded
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        val firebaseAuth = auth ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your account email first."))
        }
        return try {
            firebaseAuth.sendPasswordResetEmail(cleanEmail).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyActiveDeviceLock(): Result<Unit> {
        if (isAuthFlowInProgress()) {
            return Result.success(Unit)
        }
        val firebaseAuth = auth ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        val integrity = DeviceSecurityHelper.verifyAppIntegrity(context)
        if (!integrity.isSafe) {
            firebaseAuth.signOut()
            return Result.failure(IllegalStateException(integrity.reason ?: "Cloned app detected."))
        }
        val user = firebaseAuth.currentUser ?: return Result.failure(IllegalStateException("Not signed in."))
        return try {
            val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
            verifyAndBindDevice(user, hardwareId, isFreshLogin = false, forceLogin = false)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AccountBlockedException) {
            Result.failure(e)
        } catch (e: DeviceMismatchException) {
            Result.failure(e)
        } catch (_: Exception) {
            // If offline or temporary Firestore error, allow user to proceed instead of kicking them out
            Result.success(Unit)
        }
    }

    private suspend fun verifyAndBindDevice(
        user: FirebaseUser,
        hardwareId: String,
        isFreshLogin: Boolean = true,
        forceLogin: Boolean = false
    ) {
        val firestore = db ?: throw IllegalStateException(missingFirebaseMessage)
        val docRef = firestore.collection("users").document(user.uid)
        val snap = try {
            docRef.get(Source.SERVER).await()
        } catch (_: Exception) {
            try {
                docRef.get().await()
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.GET, docRef.path)
                throw e
            }
        }

        if (!snap.exists()) {
            createUserDocument(user, hardwareId)
            return
        }

        val isFromServer = !snap.metadata.isFromCache
        val isBlocked = (snap.getBoolean("isBlocked") == true) || (snap.getBoolean("banned") == true)
        if (isBlocked && isFromServer) {
            val reason = snap.getString("banReason")?.trim().orEmpty()
            clearLocalSessionToken(user.uid)
            auth?.signOut()
            throw AccountBlockedException(
                if (reason.isNotBlank()) "Account Suspended by Admin: $reason"
                else "Account Suspended by Admin. Contact Developer Support."
            )
        }

        val remoteToken = snap.getString("activeSessionToken").orEmpty().trim()
        val localToken = getLocalSessionToken(user.uid).trim()
        val heartbeatTs = snap.getTimestamp("lastSessionHeartbeat")
        val heartbeatMs = heartbeatTs?.toDate()?.time ?: 0L
        val isWithinActiveWindow =
            heartbeatMs > 0L && (System.currentTimeMillis() - heartbeatMs) <= ACTIVE_SESSION_TIMEOUT_MS

        if (!forceLogin && isFromServer && remoteToken.isNotBlank() && remoteToken != localToken && isWithinActiveWindow) {
            clearLocalSessionToken(user.uid)
            auth?.signOut()
            throw DeviceMismatchException(SESSION_CONFLICT_MESSAGE)
        }

        if (!isFreshLogin && !forceLogin && localToken.isNotBlank() && remoteToken == localToken) {
            try {
                docRef.update("lastSessionHeartbeat", FieldValue.serverTimestamp()).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            }
            ensureReferralCodeIndex(user.uid, user.email.orEmpty(), snap)
            return
        }

        val newToken = UUID.randomUUID().toString()
        val previousLocalToken = localToken
        // Persist local token BEFORE Firestore update so snapshot listeners never see a false conflict
        saveLocalSessionToken(user.uid, newToken)
        val updates = buildMap<String, Any> {
            put("activeSessionToken", newToken)
            put("lastSessionHeartbeat", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }
        try {
            docRef.update(updates).await()
            ensureReferralCodeIndex(user.uid, user.email.orEmpty(), snap)
        } catch (e: Exception) {
            if (previousLocalToken.isBlank()) {
                clearLocalSessionToken(user.uid)
            } else {
                saveLocalSessionToken(user.uid, previousLocalToken)
            }
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            throw e
        }
    }

    private suspend fun createUserDocument(
        user: FirebaseUser,
        hardwareId: String,
        displayName: String? = null,
        telegramUsername: String = "",
        referredBy: String? = null,
        referredByCode: String? = null,
        sessionTokenOverride: String? = null
    ) {
        val firestore = db ?: throw IllegalStateException(missingFirebaseMessage)
        val docRef = firestore.collection("users").document(user.uid)
        val token = sessionTokenOverride?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        saveLocalSessionToken(user.uid, token)
        val resolvedName = (displayName ?: user.displayName)?.trim().orEmpty()
        val generatedCode = "PRS" + user.uid.take(6).uppercase()
        val cleanEmail = (user.email ?: "").trim()
        val resolvedReferredBy = referredBy?.takeIf { it.isNotBlank() }.orEmpty()
        val resolvedReferredByCode = if (resolvedReferredBy.isNotBlank()) {
            referredByCode?.trim()?.uppercase().orEmpty()
        } else {
            ""
        }
        val payload = hashMapOf<String, Any?>(
            "uid" to user.uid,
            "email" to cleanEmail,
            "displayName" to resolvedName,
            "telegramUsername" to telegramUsername.trim(),
            "referralCode" to generatedCode,
            "referredBy" to resolvedReferredBy,
            "referredByCode" to resolvedReferredByCode,
            "walletBalanceBdt" to 0,
            "totalReferralEarningsBdt" to 0,
            "planType" to "none",
            "hasUsedTrial" to false,
            "expiresAt" to null,
            "planExpiresAt" to null,
            "isBlocked" to false,
            "boundDeviceId" to hardwareId,
            "activeSessionToken" to token,
            "lastSessionHeartbeat" to FieldValue.serverTimestamp(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
            try {
                firestore.collection("referral_codes").document(generatedCode).set(
                    mapOf(
                        "uid" to user.uid,
                        "code" to generatedCode,
                        "email" to cleanEmail,
                        "createdAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            } catch (_: Exception) {
                // Best-effort lookup doc
            }
        } catch (e: Exception) {
            clearLocalSessionToken(user.uid)
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun logout(uid: String? = auth?.currentUser?.uid) = clearSessionAndSignOut(uid)

    suspend fun clearSessionAndSignOut(uid: String? = auth?.currentUser?.uid) =
        withContext(NonCancellable + Dispatchers.IO) {
            val targetUid = uid.orEmpty()
            val firestore = db
            authFlowActive.set(true)
            try {
                if (targetUid.isNotBlank() && firestore != null) {
                    try {
                        val docRef = firestore.collection("users").document(targetUid)
                        docRef.update(
                            "activeSessionToken", "",
                            "lastSessionHeartbeat", null,
                            "updatedAt", FieldValue.serverTimestamp()
                        ).await()
                    } catch (e: Exception) {
                        Log.e("AuthRepository", "Failed to clear active session in Firestore", e)
                    }
                    clearLocalSessionToken(targetUid)
                }
            } finally {
                signOut()
                authFlowActive.set(false)
            }
        }

    fun signOut() {
        try {
            auth?.signOut()
        } catch (_: Exception) {}
    }
}
