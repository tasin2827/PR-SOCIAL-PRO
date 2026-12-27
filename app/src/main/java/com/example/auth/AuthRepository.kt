package com.example.auth

import android.content.Context
import android.util.Log
import com.example.config.AppConfig
import com.example.config.AuthMode
import com.example.config.FirebaseBootstrap
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.security.DeviceSecurityHelper
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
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
        private const val ACTIVE_SESSION_TIMEOUT_MS = 24L * 60L * 60L * 1000L
        private val authFlowActive = AtomicBoolean(false)

        fun isAuthFlowInProgress(): Boolean = authFlowActive.get()

        fun resolveDefaultWebClientId(context: Context): String {
            return try {
                val resId = context.resources.getIdentifier(
                    "default_web_client_id",
                    "string",
                    context.packageName
                )
                val fromGoogleServices = if (resId != 0) context.getString(resId).trim() else ""
                if (fromGoogleServices.isNotBlank()) {
                    fromGoogleServices
                } else {
                    context.getString(com.example.R.string.firebase_web_client_id).trim()
                }
            } catch (_: Exception) {
                try {
                    context.getString(com.example.R.string.firebase_web_client_id).trim()
                } catch (_: Exception) {
                    ""
                }
            }
        }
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

    suspend fun login(email: String, password: String): Result<FirebaseUser> {
        val firebaseAuth = auth ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        val integrity = DeviceSecurityHelper.verifyAppIntegrity(context)
        if (!integrity.isSafe) {
            return Result.failure(IllegalStateException(integrity.reason ?: "Unsupported cloned environment."))
        }

        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.length < 6) {
            return Result.failure(IllegalArgumentException("Enter a valid email and password (min 6 chars)."))
        }

        authFlowActive.set(true)
        return try {
            val result = firebaseAuth.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: error("Authentication failed: user missing.")
            val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
            verifyAndBindDevice(user, hardwareId, isFreshLogin = true)
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            authFlowActive.set(false)
        }
    }

    suspend fun signUp(
        name: String,
        email: String,
        password: String,
        confirmPassword: String,
        referralCodeInput: String = ""
    ): Result<FirebaseUser> {
        val firebaseAuth = auth ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        val integrity = DeviceSecurityHelper.verifyAppIntegrity(context)
        if (!integrity.isSafe) {
            return Result.failure(IllegalStateException(integrity.reason ?: "Unsupported cloned environment."))
        }

        val cleanName = name.trim()
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Enter your full name (min 2 chars)."))
        }

        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.length < 6) {
            return Result.failure(IllegalArgumentException("Enter a valid email and password (min 6 chars)."))
        }

        if (password != confirmPassword) {
            return Result.failure(IllegalArgumentException("Password and Confirm Password do not match."))
        }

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
                // Non-fatal if profile update fails; Firestore still stores displayName
            }
            val referrerUid = resolveReferrerUid(normalizedReferral, user.uid)
            val linkedCode = if (referrerUid != null) normalizedReferral else null
            val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
            createUserDocument(user, hardwareId, cleanName, referrerUid, linkedCode, freshSessionToken)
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

    suspend fun fetchRemoteAuthMode(): AuthMode {
        val firestore = db ?: return AppConfig.DEFAULT_AUTH_MODE
        return try {
            val snap = firestore.collection("app_config").document("auth_settings").get().await()
            val raw = snap.getString("authMode")?.trim()?.uppercase().orEmpty()
            when (raw) {
                "GOOGLE_ONLY" -> AuthMode.GOOGLE_ONLY
                "EMAIL_ONLY" -> AuthMode.EMAIL_ONLY
                "BOTH" -> AuthMode.BOTH
                else -> AppConfig.DEFAULT_AUTH_MODE
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AppConfig.DEFAULT_AUTH_MODE
        }
    }

    suspend fun signInWithGoogleIdToken(
        idToken: String,
        referralCodeInput: String = ""
    ): Result<FirebaseUser> {
        val firebaseAuth = auth ?: return Result.failure(IllegalStateException(missingFirebaseMessage))
        val integrity = DeviceSecurityHelper.verifyAppIntegrity(context)
        if (!integrity.isSafe) {
            signOutGoogleClient()
            return Result.failure(IllegalStateException(integrity.reason ?: "Unsupported cloned environment."))
        }

        val cleanToken = idToken.trim()
        if (cleanToken.isBlank()) {
            return Result.failure(IllegalArgumentException("Missing Google ID token. Please try again."))
        }

        val normalizedReferral = referralCodeInput.trim().uppercase()
            .replace(Regex("[^A-Z0-9_-]"), "")

        authFlowActive.set(true)
        return try {
            val credential = GoogleAuthProvider.getCredential(cleanToken, null)
            val result = firebaseAuth.signInWithCredential(credential).await()
            val user = result.user ?: error("Google authentication failed: user missing.")
            val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)

            val firestore = db ?: throw IllegalStateException(missingFirebaseMessage)
            val docRef = firestore.collection("users").document(user.uid)
            val snap = try {
                docRef.get(Source.SERVER).await()
            } catch (_: Exception) {
                docRef.get().await()
            }

            if (!snap.exists()) {
                val freshSessionToken = UUID.randomUUID().toString()
                saveLocalSessionToken(user.uid, freshSessionToken)
                val referrerUid = resolveReferrerUid(normalizedReferral, user.uid)
                val linkedCode = if (referrerUid != null) normalizedReferral else null
                createUserDocument(
                    user = user,
                    hardwareId = hardwareId,
                    displayName = user.displayName,
                    referredBy = referrerUid,
                    referredByCode = linkedCode,
                    sessionTokenOverride = freshSessionToken
                )
                if (referrerUid != null) {
                    recordReferralSignup(
                        referrerUid = referrerUid,
                        newUid = user.uid,
                        newEmail = user.email.orEmpty(),
                        referredByCode = normalizedReferral
                    )
                }
            } else {
                verifyAndBindDevice(user, hardwareId, isFreshLogin = true)
            }
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AccountBlockedException) {
            signOutGoogleClient()
            Result.failure(e)
        } catch (e: DeviceMismatchException) {
            signOutGoogleClient()
            Result.failure(e)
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
        // 1) Fast, privacy-preserving lookup via dedicated referral_codes/{code} index
        try {
            val snap = firestore.collection("referral_codes").document(cleanCode).get().await()
            val ownerUid = snap.getString("uid")?.trim().orEmpty()
            if (snap.exists() && ownerUid.isNotEmpty() && ownerUid != selfUid) return ownerUid
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall through to users query fallback
        }
        // 2) Fallback query on users collection where referralCode matches
        return try {
            val querySnap = firestore.collection("users")
                .whereEqualTo("referralCode", cleanCode)
                .limit(1)
                .get()
                .await()
            val doc = querySnap.documents.firstOrNull()
            val ownerUid = doc?.getString("uid")?.trim().orEmpty().ifBlank { doc?.id.orEmpty() }
            if (ownerUid.isNotEmpty() && ownerUid != selfUid) ownerUid else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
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
            verifyAndBindDevice(user, hardwareId, isFreshLogin = false)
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
        isFreshLogin: Boolean = true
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
        val hasHeartbeatField = snap.contains("lastSessionHeartbeat")
        val heartbeatTs = snap.getTimestamp("lastSessionHeartbeat")
        val isWithinActiveWindow = if (hasHeartbeatField) {
            val heartbeatMs = heartbeatTs?.toDate()?.time ?: 0L
            heartbeatMs > 0L && (System.currentTimeMillis() - heartbeatMs) <= ACTIVE_SESSION_TIMEOUT_MS
        } else {
            val updatedAtMs = snap.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
            updatedAtMs > 0L && (System.currentTimeMillis() - updatedAtMs) <= ACTIVE_SESSION_TIMEOUT_MS
        }

        if (isFromServer && remoteToken.isNotBlank() && remoteToken != localToken && isWithinActiveWindow) {
            clearLocalSessionToken(user.uid)
            auth?.signOut()
            throw DeviceMismatchException(SESSION_CONFLICT_MESSAGE)
        }

        if (!isFreshLogin && localToken.isNotBlank() && remoteToken == localToken) {
            try {
                docRef.update("lastSessionHeartbeat", FieldValue.serverTimestamp()).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            }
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
        referredBy: String? = null,
        referredByCode: String? = null,
        sessionTokenOverride: String? = null
    ) {
        val firestore = db ?: throw IllegalStateException(missingFirebaseMessage)
        val docRef = firestore.collection("users").document(user.uid)
        val token = sessionTokenOverride?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        saveLocalSessionToken(user.uid, token)
        val resolvedName = (displayName ?: user.displayName)?.trim()?.takeIf { it.isNotEmpty() }
        val generatedCode = com.example.wallet.WalletRepository.generateReferralCode(user.uid)
        val payload = buildMap<String, Any> {
            put("uid", user.uid)
            if (resolvedName != null) {
                put("displayName", resolvedName)
            }
            put("email", user.email ?: "")
            put("boundDeviceId", hardwareId)
            put("activeSessionToken", token)
            put("hasUsedTrial", false)
            put("planStatus", "free")
            put("referralCode", generatedCode)
            if (!referredBy.isNullOrBlank()) {
                put("referredBy", referredBy)
                if (!referredByCode.isNullOrBlank()) {
                    put("referredByCode", referredByCode.trim().uppercase())
                }
            }
            put("walletBalanceBdt", 0.0)
            put("totalReferralEarningsBdt", 0.0)
            put("referralEarningsBdt", 0.0)
            put("totalReferrals", 0)
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }
        try {
            docRef.set(payload).await()
            try {
                firestore.collection("referral_codes").document(generatedCode).set(
                    mapOf(
                        "code" to generatedCode,
                        "uid" to user.uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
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
        signOutGoogleClient()
    }

    private fun signOutGoogleClient() {
        try {
            val webClientId = resolveDefaultWebClientId(context)
            val gsoBuilder = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail()
            if (webClientId.isNotBlank()) {
                gsoBuilder.requestIdToken(webClientId)
            }
            GoogleSignIn.getClient(context, gsoBuilder.build()).signOut()
        } catch (_: Exception) {}
    }
}
