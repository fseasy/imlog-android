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
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.usecase.InitializeSharedStorageRootUseCase

sealed interface UriSelectState {
  data object IDLE : UriSelectState

  data object PROCESSING : UriSelectState

  data class Success(val rootDirName: String) : UriSelectState

  data class Failure(val cause: Throwable) : UriSelectState
}

@Immutable
data class SelectSharedStorageUiState(
    val selectState: UriSelectState = UriSelectState.IDLE,
)

@HiltViewModel
class SelectSharedStorageViewModel
@Inject
constructor(
    private val initializeSharedStorageRootUseCase: InitializeSharedStorageRootUseCase,
) : ViewModel() {

  private val _uiState = MutableStateFlow<SelectSharedStorageUiState>(SelectSharedStorageUiState())
  val uiState = _uiState.asStateFlow()

  fun onSelectUriPermissionGrantSuccess(pickedUriStr: UriStr) {
    viewModelScope.launch {
      _uiState.update { it.copy(selectState = UriSelectState.PROCESSING) }
      runSuspendCatching {
        initializeSharedStorageRootUseCase(
            selectedUriStr = pickedUriStr,
        )
      }
      // TODO: update this result processing: Error show notice, Succes show full result.
      .onFailure { e ->
            _uiState.update { it.copy(selectState = UriSelectState.Failure(e)) }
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

  fun onSelectUriFailure(cause: Throwable) {
    _uiState.update {
      it.copy(selectState = UriSelectState.Failure(cause))
    }
  }
}
