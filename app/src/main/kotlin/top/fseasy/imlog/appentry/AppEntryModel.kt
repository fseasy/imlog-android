package top.fseasy.imlog.appentry

import androidx.compose.runtime.Immutable
import top.fseasy.imlog.domain.model.UserId

@Immutable
sealed interface AppEntryUiState {
  data object Loading : AppEntryUiState

  data object Unauthenticated : AppEntryUiState

  data class SelectMediaStorage(val userId: UserId) : AppEntryUiState

  data class Welcome(
    val userId: UserId,
    val needCreateFirstTopic: Boolean,
  ) : AppEntryUiState

  data class Ready(val userId: UserId) : AppEntryUiState

  data class Error(val error: AppEntryError) : AppEntryUiState
}

enum class AppEntryError {
  UserNotFoundAfterAuth,
  LoadStateError
}