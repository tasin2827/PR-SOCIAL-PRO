package com.example.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val isSignUpMode: Boolean = true,
    val showForceLoginOption: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

class AuthViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AuthRepository = AuthRepository(application.applicationContext)
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun setSignUpMode(signUp: Boolean) {
        _uiState.value = _uiState.value.copy(
            isSignUpMode = signUp,
            showForceLoginOption = false,
            errorMessage = null,
            infoMessage = null
        )
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(
            errorMessage = null,
            infoMessage = null
        )
    }

    fun loginWithEmail(
        email: String,
        password: String,
        forceLogin: Boolean = false
    ) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(
            isLoading = true,
            showForceLoginOption = false,
            errorMessage = null,
            infoMessage = null
        )
        viewModelScope.launch {
            val result = repository.loginWithEmail(email, password, forceLogin)
            _uiState.value = if (result.isSuccess) {
                _uiState.value.copy(
                    isLoading = false,
                    showForceLoginOption = false,
                    errorMessage = null
                )
            } else {
                val err = result.exceptionOrNull()
                val msg = err?.localizedMessage ?: "Login failed."
                val isConflict = err is DeviceMismatchException ||
                    msg == AuthRepository.SESSION_CONFLICT_MESSAGE
                _uiState.value.copy(
                    isLoading = false,
                    showForceLoginOption = isConflict,
                    errorMessage = msg
                )
            }
        }
    }

    fun signUpWithEmail(
        name: String,
        email: String,
        password: String,
        telegramUsername: String = "",
        referralCode: String = ""
    ) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(
            isLoading = true,
            showForceLoginOption = false,
            errorMessage = null,
            infoMessage = null
        )
        viewModelScope.launch {
            val result = repository.signUpWithEmail(
                name = name,
                email = email,
                password = password,
                telegramUsername = telegramUsername,
                referralCodeInput = referralCode
            )
            _uiState.value = if (result.isSuccess) {
                _uiState.value.copy(
                    isLoading = false,
                    showForceLoginOption = false,
                    errorMessage = null
                )
            } else {
                val rawErr = result.exceptionOrNull()?.localizedMessage ?: "Sign up failed."
                val safeErr = if (rawErr == AuthRepository.SESSION_CONFLICT_MESSAGE) {
                    AuthRepository.EMAIL_ALREADY_REGISTERED_MESSAGE
                } else {
                    rawErr
                }
                _uiState.value.copy(
                    isLoading = false,
                    showForceLoginOption = false,
                    errorMessage = safeErr
                )
            }
        }
    }

    fun sendPasswordReset(email: String) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(
            isLoading = true,
            errorMessage = null,
            infoMessage = null
        )
        viewModelScope.launch {
            val result = repository.sendPasswordReset(email)
            _uiState.value = if (result.isSuccess) {
                _uiState.value.copy(
                    isLoading = false,
                    infoMessage = "Password reset link sent to ${email.trim()}."
                )
            } else {
                _uiState.value.copy(
                    isLoading = false,
                    errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Reset request failed."
                )
            }
        }
    }
}
