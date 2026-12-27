package com.khangthuy.application.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.khangthuy.application.data.repository.AuthRepository
import com.khangthuy.application.data.repository.AuthResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val isAuthenticated: Boolean = false
)

class AuthViewModel(private val authRepository: AuthRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState

    fun login(email: String, password: String) {
        if (email.isBlank() || !email.contains("@")) {
            _uiState.value = AuthUiState(errorMessage = "Vui lòng nhập email hợp lệ.")
            return
        }
        if (password.length < 6) {
            _uiState.value = AuthUiState(errorMessage = "Mật khẩu cần ít nhất 6 ký tự.")
            return
        }
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)
            when (val res = authRepository.login(email, password)) {
                is AuthResult.Success -> _uiState.value = AuthUiState(isAuthenticated = true)
                is AuthResult.Error -> _uiState.value = AuthUiState(errorMessage = res.message)
            }
        }
    }

    fun register(
        farmName: String,
        ownerName: String,
        email: String,
        password: String,
        confirmPassword: String
    ) {
        if (farmName.isBlank()) {
            _uiState.value = AuthUiState(errorMessage = "Vui lòng nhập tên trang trại / hộ chăn nuôi.")
            return
        }
        if (email.isBlank() || !email.contains("@")) {
            _uiState.value = AuthUiState(errorMessage = "Vui lòng nhập email hợp lệ.")
            return
        }
        if (password.length < 6) {
            _uiState.value = AuthUiState(errorMessage = "Mật khẩu cần ít nhất 6 ký tự.")
            return
        }
        if (password != confirmPassword) {
            _uiState.value = AuthUiState(errorMessage = "Mật khẩu nhập lại không khớp.")
            return
        }
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)
            when (val res = authRepository.register(farmName, ownerName, email, password)) {
                is AuthResult.Success -> _uiState.value = AuthUiState(isAuthenticated = true)
                is AuthResult.Error -> _uiState.value = AuthUiState(errorMessage = res.message)
            }
        }
    }

    fun sendPasswordReset(email: String) {
        if (email.isBlank() || !email.contains("@")) {
            _uiState.value = AuthUiState(errorMessage = "Vui lòng nhập email hợp lệ để đặt lại mật khẩu.")
            return
        }
        viewModelScope.launch {
            _uiState.value = AuthUiState(isLoading = true)
            when (val res = authRepository.sendPasswordReset(email)) {
                is AuthResult.Success -> _uiState.value = AuthUiState(
                    infoMessage = "Đã gửi liên kết đặt lại mật khẩu tới $email. Hãy kiểm tra hộp thư."
                )
                is AuthResult.Error -> _uiState.value = AuthUiState(errorMessage = res.message)
            }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(errorMessage = null, infoMessage = null)
    }

    class Factory(private val authRepository: AuthRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AuthViewModel(authRepository) as T
        }
    }
}
