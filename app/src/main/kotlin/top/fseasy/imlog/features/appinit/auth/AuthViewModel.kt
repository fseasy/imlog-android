package top.fseasy.imlog.features.appinit.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.usecase.appinit.SignInUpUseCase
import javax.inject.Inject

@HiltViewModel
class AuthViewModel
@Inject
constructor(
    private val signInUpUseCase: SignInUpUseCase,
) : ViewModel() {

  private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.SilentPreparing)
  val uiState = _uiState.asStateFlow()

  init {
    bootstrap()
  }

  fun retryPrepare() {
    _uiState.value = AuthUiState.SilentPreparing
    bootstrap()
  }

  private fun bootstrap() {
    viewModelScope.launch {
      runCatching { signInUpUseCase.getLatestInitializedUser() }
          .onSuccess { existingUser ->
            if (existingUser == null) {
              createUserSilently()
            } else {
              _uiState.value =
                  AuthUiState.ReturningUser(
                      user = existingUser,
                  )
            }
          }
          .onFailure { e ->
            KermitLoggers.viewModel.e(e) { "Failed to inspect local user" }
            _uiState.value = AuthUiState.PrepareFailed(AuthError.LoadUserFailed)
          }
    }
  }

  private suspend fun createUserSilently() {
    runCatching { signInUpUseCase.createNewUserBySamplingProfile() }
        .onFailure { e ->
          KermitLoggers.viewModel.e(e) { "Silent user creation failed" }
          _uiState.value = AuthUiState.PrepareFailed(AuthError.CreateUserFailed)
        }
  }

  fun enterAsReturningUser() {
    val current = _uiState.value as? AuthUiState.ReturningUser ?: return
    if (current.isEntering) return

    viewModelScope.launch {
      _uiState.value = current.copy(isEntering = true, error = null)
      runCatching { signInUpUseCase.setCurrentUser(current.user.id) }
          .onFailure { e ->
            KermitLoggers.viewModel.e(e) { "Enter returning user failed" }
            _uiState.update { state ->
              (state as? AuthUiState.ReturningUser)?.copy(
                  isEntering = false,
                  error = AuthError.SignInFailed,
              ) ?: state
            }
          }
    }
  }

  fun dismissReturningError() {
    _uiState.update { state ->
      (state as? AuthUiState.ReturningUser)?.copy(error = null) ?: state
    }
  }
}
