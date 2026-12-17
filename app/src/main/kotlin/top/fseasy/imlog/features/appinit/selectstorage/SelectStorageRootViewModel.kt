package top.fseasy.imlog.features.appinit.selectstorage

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.usecase.appinit.InitializeSharedStorageRootUseCase

@Immutable
sealed interface UriSelectState {
  data object Idle : UriSelectState

  data object Processing : UriSelectState

  data class Success(val rootDirName: String) : UriSelectState

  data class Failure(val error: SelectStorageError) : UriSelectState
}

@Immutable
data class SelectSharedStorageUiState(
    val selectState: UriSelectState = UriSelectState.Idle,
)

@HiltViewModel
class SelectSharedStorageViewModel
@Inject
constructor(
    private val initializeSharedStorageRootUseCase: InitializeSharedStorageRootUseCase,
) : ViewModel() {

  private val _uiState = MutableStateFlow(SelectSharedStorageUiState())
  val uiState = _uiState.asStateFlow()

  fun onSelectUriPermissionGrantSuccess(pickedUriStr: UriStr) {
    val current = _uiState.value.selectState
    if (current is UriSelectState.Processing || current is UriSelectState.Success) return

    viewModelScope.launch {
      _uiState.update { it.copy(selectState = UriSelectState.Processing) }
      runSuspendCatching { initializeSharedStorageRootUseCase(selectedUriStr = pickedUriStr) }
          .onFailure { e ->
            KermitLoggers.viewModel.e(e) { "Initialize shared storage root failed" }
            _uiState.update {
              it.copy(selectState = UriSelectState.Failure(SelectStorageError.InitializeFailed))
            }
          }
          .onSuccess { result ->
            _uiState.update {
              it.copy(
                  selectState =
                      UriSelectState.Success(result.rootSetupResult.pickedDirDisplayName ?: ""),
              )
            }
          }
    }
  }

  fun onSelectUriPermissionDenied(cause: Throwable) {
    KermitLoggers.viewModel.e(cause) { "Select and take persistable uri permission failed" }
    _uiState.update {
      it.copy(selectState = UriSelectState.Failure(SelectStorageError.PermissionDenied))
    }
  }
}
