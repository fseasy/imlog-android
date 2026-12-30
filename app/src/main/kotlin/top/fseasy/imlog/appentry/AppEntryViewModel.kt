package top.fseasy.imlog.appentry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.ObserveResult
import top.fseasy.imlog.domain.model.AuthState
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.UserInitData
import top.fseasy.imlog.domain.repository.AppStateRepository
import top.fseasy.imlog.domain.repository.UserRepository
import javax.inject.Inject

@HiltViewModel
class AppEntryViewModel
@Inject
constructor(
    private val appStateRepository: AppStateRepository,
    private val userRepository: UserRepository,
) : ViewModel() {

  private val retryTrigger = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

  @OptIn(ExperimentalCoroutinesApi::class)
  val uiState: StateFlow<AppEntryUiState> =
      retryTrigger
          .onStart { emit(false) }
          .flatMapLatest { isRetry ->
            appStateRepository
                .observeHasSetSharedStorageRoot()
                .distinctUntilChanged()
                .flatMapLatest { hasSetStorageRootResult ->
                  when (hasSetStorageRootResult) {
                    is ObserveResult.Error ->
                        flowOf(
                            AppEntryUiState.Error(
                                AppEntryError.LoadStateError(
                                    hasSetStorageRootResult.cause.stackTraceToString(),
                                ),
                            ),
                        )
                    is ObserveResult.Success -> {
                      val hasSet = hasSetStorageRootResult.data
                      if (hasSet) {
                        observeAuthEntryState()
                      } else flowOf(AppEntryUiState.SelectMediaStorage)
                    }
                  }
                }
                .onStart { if (isRetry) emit(AppEntryUiState.Loading) }
                .catch { e ->
                  KermitLoggers.viewModel.e(e) { "Failed to resolve app entry state" }
                  emit(
                      AppEntryUiState.Error(
                          AppEntryError.LoadStateError(e.stackTraceToString()),
                      ),
                  )
                }
          }
          .distinctUntilChanged()
          .onEach { state -> KermitLoggers.viewModel.i { "entryState = $state" } }
          .stateIn(
              scope = viewModelScope,
              started = SharingStarted.Eagerly,
              initialValue = AppEntryUiState.Loading,
          )

  fun retry() {
    retryTrigger.tryEmit(true)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun observeAuthEntryState(): Flow<AppEntryUiState> =
      userRepository.authState.flatMapLatest { auth ->
        when (auth) {
          AuthState.Loading -> flowOf(AppEntryUiState.Loading)
          AuthState.Unauthenticated -> flowOf(AppEntryUiState.Unauthenticated)
          is AuthState.Authenticated ->
              userRepository.observeUserInitData(auth.userId).map { initDataResult ->
                when (initDataResult) {
                  is ObserveResult.Error ->
                      AppEntryUiState.Error(
                          AppEntryError.LoadStateError(initDataResult.cause.stackTraceToString()),
                      )
                  is ObserveResult.Success ->
                      determineEntryStateAfterAuthenticated(auth.userId, initDataResult.data)
                }
              }
        }
      }

  private fun determineEntryStateAfterAuthenticated(
      userId: UserId,
      initData: UserInitData?,
  ): AppEntryUiState =
      when {
        initData == null -> AppEntryUiState.Error(AppEntryError.UserNotFoundAfterAuth)
        initData.needsDataMigration -> AppEntryUiState.Migrating(userId = userId)
        !initData.welcomeShown -> AppEntryUiState.Welcome(userId = userId)
        else -> AppEntryUiState.Ready(userId)
      }
}
