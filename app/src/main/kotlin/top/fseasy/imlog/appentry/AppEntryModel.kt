package top.fseasy.imlog.appentry

import androidx.compose.runtime.Immutable
import top.fseasy.imlog.domain.model.UserId

@Immutable
sealed interface AppEntryUiState {
  data object Loading : AppEntryUiState

  data object Unauthenticated : AppEntryUiState

  data object SelectMediaStorage : AppEntryUiState

  data class Migrating(val userId: UserId) : AppEntryUiState

  data class Welcome(val userId: UserId) : AppEntryUiState

  data class Ready(val userId: UserId) : AppEntryUiState

  data class Error(val error: AppEntryError) : AppEntryUiState
}

@Immutable
sealed interface AppEntryError {
  data object UserNotFoundAfterAuth : AppEntryError

  data class LoadStateError(
      val stackTrace: String? = null,
  ) : AppEntryError
}
