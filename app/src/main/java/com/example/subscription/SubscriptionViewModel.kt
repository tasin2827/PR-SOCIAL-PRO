package com.example.subscription

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.config.AppConfig
import com.example.config.FirebaseBootstrap
import com.google.firebase.firestore.DocumentSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class SubscriptionViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: SubscriptionRepository = SubscriptionRepository(application.applicationContext)
) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(SubscriptionState())
    val state: StateFlow<SubscriptionState> = _state.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    companion object {
        private const val TRIAL_PREFS_NAME = "pr_social_trial_prefs"
        private const val KEY_AWAITING_TELEGRAM_TRIAL = "awaiting_telegram_trial"
        private const val KEY_LEFT_APP_ELAPSED_MS = "left_app_elapsed_ms"
        private const val KEY_PENDING_TRIAL_MODULE = "pending_trial_module"
    }

    private var pendingTrialOpenedAtMs: Long = 0L
    private var pendingTrialModule: String = SubscriptionPackage.MODULE_PR_SOCIAL
    private var lastPlanSnap: AuthoritativePlanSnapshot? = null
    private var lastPayments: List<PaymentRequestRecord> = emptyList()
    private var currentUid: String? = null

    init {
        startTicker()
    }

    fun selectPackageModule(module: String) {
        val norm = if (module == SubscriptionPackage.MODULE_FAMSUP) {
            SubscriptionPackage.MODULE_FAMSUP
        } else {
            SubscriptionPackage.MODULE_PR_SOCIAL
        }
        if (_state.value.selectedPackageModule != norm) {
            _state.value = _state.value.copy(selectedPackageModule = norm)
        }
    }

    fun bindUser(uid: String) {
        if (currentUid == uid) return
        currentUid = uid
        SubscriptionRepository.startSharedUserListener(getApplication(), uid)

        viewModelScope.launch {
            val deviceId = repository.hardwareDeviceId()
            val deviceClaimed = repository.checkDeviceTrialClaimed(deviceId)
            val deviceFamsUpClaimed = repository.checkFamsUpDeviceTrialClaimed(deviceId)
            val offset = repository.measureServerTimeOffsetMs(uid)
            _state.value = _state.value.copy(
                deviceTrialClaimed = deviceClaimed,
                deviceFamsUpTrialClaimed = deviceFamsUpClaimed,
                serverTimeOffsetMs = offset
            )
            recomputePlanState()
        }

        viewModelScope.launch {
            SubscriptionRepository.sharedServerTimeOffsetMs.collectLatest { offset ->
                if (_state.value.serverTimeOffsetMs != offset) {
                    _state.value = _state.value.copy(serverTimeOffsetMs = offset)
                    recomputePlanState()
                }
            }
        }

        viewModelScope.launch {
            SubscriptionRepository.sharedPlanState.collectLatest { snap ->
                if (snap != null && snap.uid == uid) {
                    lastPlanSnap = snap
                    recomputePlanState()
                }
            }
        }

        viewModelScope.launch {
            SubscriptionRepository.sharedLastSyncError.collectLatest {
                recomputePlanState()
            }
        }

        viewModelScope.launch {
            repository.observePackages().collectLatest { (pkgs, _) ->
                if (pkgs.isNotEmpty() && pkgs !== SubscriptionPackage.FALLBACK_PACKAGES) {
                    _state.value = _state.value.copy(
                        packages = pkgs,
                        isLoadingPackages = false
                    )
                } else {
                    val (fallbackPkgs, _) = repository.fetchPackagesFromServerWithFallbacks()
                    val resolved = fallbackPkgs.ifEmpty { SubscriptionPackage.FALLBACK_PACKAGES }
                    _state.value = _state.value.copy(
                        packages = resolved,
                        isLoadingPackages = false
                    )
                }
            }
        }

        viewModelScope.launch {
            repository.observePaymentSettings().collectLatest { paymentCfg ->
                _state.value = _state.value.copy(paymentSettings = paymentCfg)
            }
        }

        viewModelScope.launch {
            repository.observePaymentRequests(uid).collectLatest { list ->
                lastPayments = if (list.isNotEmpty()) list else {
                    repository.fetchFallbackPaymentRequests(
                        uid,
                        safeCurrentUserEmail()
                    )
                }
                recomputePlanState()
            }
        }
    }

    private fun safeCurrentUserEmail(): String? =
        FirebaseBootstrap.auth(getApplication())?.currentUser?.email

    fun refreshNow() {
        val uid = currentUid ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                // 1. Read authoritative users/{uid} from SERVER first so Approve/Extend/Revoke applies immediately
                val serverUserSnap = try {
                    repository.fetchUserDocumentFromServer(uid)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (serverUserSnap != null) {
                    lastPlanSnap = SubscriptionRepository.parseAuthoritativePlan(uid, serverUserSnap)
                    recomputePlanState()
                }

                // 2. Isolate serverPing so PERMISSION_DENIED never blocks unlocking
                val offset = try {
                    repository.measureServerTimeOffsetMs(uid)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _state.value.serverTimeOffsetMs
                }

                // 3. Isolate secondary reads so failures never abort users/{uid} sync
                val pkgs = try {
                    repository.fetchPackagesFromServerWithFallbacks().first
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _state.value.packages
                }
                val paymentCfg = try {
                    repository.fetchPaymentSettingsFromServer()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _state.value.paymentSettings
                }
                val payments = try {
                    repository.fetchFallbackPaymentRequests(uid, safeCurrentUserEmail())
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    lastPayments
                }
                lastPayments = payments
                _state.value = _state.value.copy(
                    serverTimeOffsetMs = offset,
                    packages = pkgs.ifEmpty { SubscriptionPackage.FALLBACK_PACKAGES },
                    paymentSettings = paymentCfg
                )
                recomputePlanState()
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun refreshPackagesOnResume() {
        val uid = currentUid ?: return
        viewModelScope.launch {
            val serverUserSnap = try {
                repository.fetchUserDocumentFromServer(uid)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (serverUserSnap != null) {
                lastPlanSnap = SubscriptionRepository.parseAuthoritativePlan(uid, serverUserSnap)
                recomputePlanState()
            }
            val pkgs = try {
                repository.fetchPackagesFromServerWithFallbacks().first
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value.packages
            }
            val paymentCfg = try {
                repository.fetchPaymentSettingsFromServer()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value.paymentSettings
            }
            val payments = try {
                repository.fetchFallbackPaymentRequests(uid, safeCurrentUserEmail())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (payments.isNotEmpty()) {
                lastPayments = payments
            }
            _state.value = _state.value.copy(
                packages = pkgs.ifEmpty { SubscriptionPackage.FALLBACK_PACKAGES },
                paymentSettings = paymentCfg,
                isLoadingPackages = false
            )
            recomputePlanState()
        }
    }

    fun markTelegramTrialOpened(module: String = _state.value.selectedPackageModule) {
        val normModule = if (module == SubscriptionPackage.MODULE_FAMSUP) {
            SubscriptionPackage.MODULE_FAMSUP
        } else {
            SubscriptionPackage.MODULE_PR_SOCIAL
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        pendingTrialOpenedAtMs = nowElapsed
        pendingTrialModule = normModule
        getApplication<Application>()
            .getSharedPreferences(TRIAL_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AWAITING_TELEGRAM_TRIAL, true)
            .putLong(KEY_LEFT_APP_ELAPSED_MS, nowElapsed)
            .putString(KEY_PENDING_TRIAL_MODULE, normModule)
            .commit()
    }

    fun onAppResumedCheckTrial() {
        val prefs = getApplication<Application>()
            .getSharedPreferences(TRIAL_PREFS_NAME, Context.MODE_PRIVATE)
        val awaiting = prefs.getBoolean(KEY_AWAITING_TELEGRAM_TRIAL, false)
        val savedLeftAt = prefs.getLong(KEY_LEFT_APP_ELAPSED_MS, 0L)
        val savedModule = prefs.getString(KEY_PENDING_TRIAL_MODULE, pendingTrialModule)
            ?: SubscriptionPackage.MODULE_PR_SOCIAL
        val openedAt = if (awaiting && savedLeftAt > 0L) savedLeftAt else pendingTrialOpenedAtMs
        if (openedAt <= 0L) return

        val elapsed = SystemClock.elapsedRealtime() - openedAt
        pendingTrialOpenedAtMs = 0L
        prefs.edit()
            .putBoolean(KEY_AWAITING_TELEGRAM_TRIAL, false)
            .remove(KEY_LEFT_APP_ELAPSED_MS)
            .remove(KEY_PENDING_TRIAL_MODULE)
            .commit()

        if (elapsed < AppConfig.TRIAL_MIN_RETURN_MS) {
            _actionMessage.value = "Please join our Telegram channel (@autoearn25) and stay at least 1 second to verify your 4-Hour Free Trial."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val offset = _state.value.serverTimeOffsetMs
            if (savedModule == SubscriptionPackage.MODULE_FAMSUP) {
                val result = repository.activateFamsUpFourHourTrial(offset)
                _isBusy.value = false
                result.onSuccess { expiresAtMs ->
                    val uid = currentUid
                    if (!uid.isNullOrBlank()) {
                        SubscriptionRepository.refreshSharedUserFromServer(getApplication(), uid)
                    }
                    val remaining = (expiresAtMs - (System.currentTimeMillis() + offset)).coerceAtLeast(0L)
                    _state.value = _state.value.copy(
                        deviceFamsUpTrialClaimed = true,
                        hasUsedTrialFamsUp = true,
                        isFamsUpPlanActive = remaining > 0L,
                        famsUpPlanStatus = "trial",
                        activeFamsUpPackageName = "FamsUp 4-Hour Free Trial",
                        famsUpExpiresAtMs = expiresAtMs,
                        famsUpRemainingTimeMs = remaining
                    )
                    _actionMessage.value = "FamsUpTasks 4-Hour Free Trial activated!"
                }.onFailure { err ->
                    _actionMessage.value = err.localizedMessage ?: "Unable to activate FamsUpTasks trial."
                }
            } else {
                val result = repository.activateFourHourTrial(offset)
                _isBusy.value = false
                result.onSuccess { expiresAtMs ->
                    val uid = currentUid
                    if (!uid.isNullOrBlank()) {
                        SubscriptionRepository.refreshSharedUserFromServer(getApplication(), uid)
                    }
                    val remaining = (expiresAtMs - (System.currentTimeMillis() + offset)).coerceAtLeast(0L)
                    _state.value = _state.value.copy(
                        deviceTrialClaimed = true,
                        hasUsedTrial = true,
                        isPlanActive = remaining > 0L,
                        planStatus = "trial",
                        activePackageName = "4-Hour Free Trial",
                        expiresAtMs = expiresAtMs,
                        remainingTimeMs = remaining
                    )
                    _actionMessage.value = "PR Social 4-Hour Free Trial activated!"
                }.onFailure { err ->
                    _actionMessage.value = err.localizedMessage ?: "Unable to activate trial."
                }
            }
        }
    }

    fun submitPayment(
        pkg: SubscriptionPackage,
        method: PaymentMethod,
        senderInput: String,
        trxIdInput: String,
        screenshotUri: Uri?,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.submitPaymentRequest(pkg, method, senderInput, trxIdInput, screenshotUri)
            _isBusy.value = false
            result.onSuccess {
                _actionMessage.value = "Payment submitted! Waiting for admin approval (syncs automatically)."
                onSuccess()
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Payment submission failed."
            }
        }
    }

    fun redeemCode(code: String, pkg: SubscriptionPackage) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.redeemActivationCode(code, pkg, _state.value.serverTimeOffsetMs)
            _isBusy.value = false
            result.onSuccess { msg ->
                val uid = currentUid
                if (!uid.isNullOrBlank()) {
                    SubscriptionRepository.refreshSharedUserFromServer(getApplication(), uid)
                }
                _actionMessage.value = msg
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Activation code invalid."
            }
        }
    }

    fun clearMessage() {
        _actionMessage.value = null
    }

    private fun startTicker() {
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                recomputePlanState()
            }
        }
    }

    private fun recomputePlanState() {
        val snap = lastPlanSnap ?: SubscriptionRepository.sharedPlanState.value
        val hasServerTime = SubscriptionRepository.sharedHasVerifiedServerTime.value
        val trueServerNowMs = if (hasServerTime) {
            System.currentTimeMillis() + _state.value.serverTimeOffsetMs
        } else {
            System.currentTimeMillis()
        }
        val errStr = SubscriptionRepository.sharedLastSyncError.value ?: "OK"

        if (snap == null) {
            _state.value = _state.value.copy(
                paymentRequests = lastPayments,
                syncDiagnostic = "pr=none | fams=none | now=$trueServerNowMs | err=$errStr"
            )
            return
        }

        val prTypeStr = snap.planType.ifBlank { "none" }
        val famsTypeStr = snap.planTypeFamsUp.ifBlank { "none" }
        val effectivePrExpiryMs = if (snap.isBlocked || snap.isRevoked || snap.planType == "none") 0L else snap.expiresAtMs
        val effectiveFamsExpiryMs = if (snap.isBlocked || snap.isFamsUpRevoked || snap.planTypeFamsUp == "none") 0L else snap.expiresAtFamsUpMs
        val diagLine = "pr=$prTypeStr(${effectivePrExpiryMs}) | fams=$famsTypeStr(${effectiveFamsExpiryMs}) | err=$errStr"

        val hasUsedTrialPr = snap.hasUsedTrial || _state.value.deviceTrialClaimed
        val hasUsedTrialFams = snap.hasUsedTrialFamsUp || _state.value.deviceFamsUpTrialClaimed

        val prActive = snap.isPrSocialActive(trueServerNowMs)
        val prRemaining = if (effectivePrExpiryMs > 0L) (effectivePrExpiryMs - trueServerNowMs).coerceAtLeast(0L) else 0L
        val prStatus = when {
            snap.isBlocked -> "blocked"
            snap.isRevoked -> "revoked"
            prActive -> snap.planStatus
            effectivePrExpiryMs > 0L -> "expired"
            else -> "free"
        }

        val famsActive = snap.isFamsUpActive(trueServerNowMs)
        val famsRemaining = if (effectiveFamsExpiryMs > 0L) (effectiveFamsExpiryMs - trueServerNowMs).coerceAtLeast(0L) else 0L
        val famsStatus = when {
            snap.isBlocked -> "blocked"
            snap.isFamsUpRevoked && !famsActive -> "revoked"
            famsActive -> snap.planStatusFamsUp
            effectiveFamsExpiryMs > 0L -> "expired"
            else -> "free"
        }

        _state.value = _state.value.copy(
            isPlanActive = prActive,
            planStatus = prStatus,
            activePackageName = if (prActive) snap.activePackageName else "Free Tier",
            expiresAtMs = effectivePrExpiryMs,
            remainingTimeMs = prRemaining,
            isFamsUpPlanActive = famsActive,
            famsUpPlanStatus = famsStatus,
            activeFamsUpPackageName = if (famsActive) snap.activePackageNameFamsUp else "Free Tier",
            famsUpExpiresAtMs = effectiveFamsExpiryMs,
            famsUpRemainingTimeMs = famsRemaining,
            hasUsedTrial = hasUsedTrialPr,
            hasUsedTrialFamsUp = hasUsedTrialFams,
            paymentRequests = lastPayments,
            syncDiagnostic = diagLine
        )
    }
}
