package com.example.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.config.AppConfig
import com.example.config.AuthMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val isSignUpMode: Boolean = false,
    val authMode: AuthMode = AppConfig.DEFAULT_AUTH_MODE,
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

class AuthViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AuthRepository = AuthRepository(application.applicationContext)
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val remoteMode = repository.fetchRemoteAuthMode()
            if (remoteMode != _uiState.value.authMode) {
                _uiState.value = _uiState.value.copy(authMode = remoteMode)
            }
        }
    }

    fun setSignUpMode(signUp: Boolean) {
        _uiState.value = _uiState.value.copy(
            isSignUpMode = signUp,
            errorMessage = null,
            infoMessage = null
        )
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(errorMessage = null, infoMessage = null)
    }

    fun setAuthLoading(loading: Boolean) {
        _uiState.value = _uiState.value.copy(isLoading = loading)
    }

    fun setAuthError(message: String?) {
        _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = message)
    }

    fun signInWithGoogleIdToken(idToken: String, referralCode: String = "") {
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
        viewModelScope.launch {
            val result = repository.signInWithGoogleIdToken(idToken, referralCode)
            _uiState.value = if (result.isSuccess) {
                _uiState.value.copy(isLoading = false, errorMessage = null)
            } else {
                _uiState.value.copy(
                    isLoading = false,
                    errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Google Sign-In failed."
                )
            }
        }
    }

    fun login(email: String, password: String) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
        viewModelScope.launch {
            val result = repository.login(email, password)
            _uiState.value = if (result.isSuccess) {
                _uiState.value.copy(isLoading = false, errorMessage = null)
            } else {
                _uiState.value.copy(
                    isLoading = false,
                    errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Login failed."
                )
            }
        }
    }

    fun signUp(
        name: String,
        email: String,
        password: String,
        confirmPassword: String,
        referralCode: String = ""
    ) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
        viewModelScope.launch {
            val result = repository.signUp(name, email, password, confirmPassword, referralCode)
            _uiState.value = if (result.isSuccess) {
                _uiState.value.copy(isLoading = false, errorMessage = null)
            } else {
                val rawErr = result.exceptionOrNull()?.localizedMessage ?: "Sign up failed."
                val safeErr = if (rawErr == AuthRepository.SESSION_CONFLICT_MESSAGE) {
                    AuthRepository.EMAIL_ALREADY_REGISTERED_MESSAGE
                } else {
                    rawErr
                }
                _uiState.value.copy(
                    isLoading = false,
                    errorMessage = safeErr
                )
            }
        }
    }

    fun sendPasswordReset(email: String) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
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
