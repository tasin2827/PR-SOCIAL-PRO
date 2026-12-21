package com.example.wallet

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.subscription.PaymentMethod
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WalletViewModel @JvmOverloads constructor(
    application: Application,
    private val uid: String = "",
    private val userEmail: String = "",
    private val repository: WalletRepository = WalletRepository(application.applicationContext)
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(WalletUiState(isLoadingShop = true))
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    init {
        if (uid.isNotBlank()) {
            viewModelScope.launch { repository.ensureReferralCodePersisted(uid) }
            viewModelScope.launch {
                repository.observeWalletProfile(uid).collect { profile ->
                    _uiState.update { it.copy(profile = profile) }
                }
            }
            viewModelScope.launch {
                repository.observeReferrals(uid).collect { list ->
                    _uiState.update { it.copy(referrals = list) }
                }
            }
            viewModelScope.launch {
                repository.observeDeposits(uid).collect { list ->
                    _uiState.update { it.copy(deposits = list) }
                }
            }
            viewModelScope.launch {
                repository.observeWithdrawals(uid).collect { list ->
                    _uiState.update { it.copy(withdrawals = list) }
                }
            }
            viewModelScope.launch {
                repository.observePurchasedAccounts(uid).collect { list ->
                    _uiState.update { it.copy(purchasedAccounts = list) }
                }
            }
        }
        viewModelScope.launch {
            repository.observeReferralSettings().collect { cfg ->
                _uiState.update { it.copy(referralSettings = cfg) }
            }
        }
        viewModelScope.launch {
            repository.observePaymentSettings().collect { cfg ->
                _uiState.update { it.copy(paymentSettings = cfg) }
            }
        }
        viewModelScope.launch {
            repository.observeIgShopCategories().collect { cats ->
                _uiState.update { it.copy(shopCategories = cats, isLoadingShop = false) }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun dismissPurchasedDialog() {
        _uiState.update { it.copy(lastPurchasedAccount = null) }
    }

    fun submitDeposit(
        method: PaymentMethod,
        amountText: String,
        senderInput: String,
        trxIdInput: String,
        screenshotUri: Uri?,
        onSuccess: () -> Unit
    ) {
        if (_uiState.value.isBusy) return
        val amount = amountText.trim().toDoubleOrNull() ?: 0.0
        _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
        viewModelScope.launch {
            val res = repository.submitWalletDeposit(
                uid = uid,
                userEmail = userEmail,
                method = method,
                amountBdt = amount,
                minDepositBdt = _uiState.value.referralSettings.minDepositBdt,
                senderInput = senderInput,
                trxIdInput = trxIdInput,
                screenshotUri = screenshotUri
            )
            if (res.isSuccess) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        infoMessage = "Deposit request submitted! Balance updates after admin approval."
                    )
                }
                onSuccess()
            } else {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Deposit failed."
                    )
                }
            }
        }
    }

    fun submitWithdrawal(
        method: PaymentMethod,
        receiverAccount: String,
        amountText: String,
        onSuccess: () -> Unit
    ) {
        if (_uiState.value.isBusy) return
        val amount = amountText.trim().toDoubleOrNull() ?: 0.0
        _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
        viewModelScope.launch {
            val res = repository.submitWithdrawal(
                uid = uid,
                userEmail = userEmail,
                method = method,
                receiverAccount = receiverAccount,
                amountBdt = amount,
                minWithdrawBdt = _uiState.value.referralSettings.minWithdrawBdt
            )
            if (res.isSuccess) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        infoMessage = "Withdrawal request submitted! Amount reserved from wallet."
                    )
                }
                onSuccess()
            } else {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Withdrawal failed."
                    )
                }
            }
        }
    }

    fun purchaseAccount(category: IgShopCategory) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true, errorMessage = null, infoMessage = null) }
        viewModelScope.launch {
            val res = repository.purchaseInstagramAccount(uid, category)
            val purchased = res.getOrNull()
            if (purchased != null) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        lastPurchasedAccount = purchased,
                        infoMessage = "Account Purchased! Saved in My Purchased IG IDs."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Purchase failed."
                    )
                }
            }
        }
    }
}
