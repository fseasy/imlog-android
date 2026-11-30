package top.fseasy.imlog.appentry

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import timber.log.Timber
import top.fseasy.imlog.domain.model.AppInitData
import top.fseasy.imlog.domain.model.AuthState
import top.fseasy.imlog.domain.repository.UserRepository

@HiltViewModel
class AppEntryViewModel
@Inject
constructor(
    private val userRepository: UserRepository,
) : ViewModel() {

  private val retryTrigger = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

  @OptIn(ExperimentalCoroutinesApi::class)
  val uiState: StateFlow<AppEntryUiState> =
      retryTrigger
          .onStart { emit(false) }
          .flatMapLatest { isRetry ->
            userRepository.authState
                .flatMapLatest { auth ->
                  when (auth) {
                    AuthState.Loading -> flowOf(AppEntryUiState.Loading)
                    AuthState.Unauthenticated -> flowOf(AppEntryUiState.Unauthenticated)
                    is AuthState.Authenticated ->
                        userRepository.observeUserAppInitDataOrNull(auth.userId).map { initData ->
                          determineEntryStateAfterAuthenticated(initData)
                        }
                  }
                }
                .onStart { if (isRetry) emit(AppEntryUiState.Loading) }
                .catch { e ->
                  Timber.e(e, "Failed to resolve app entry state")
                  emit(AppEntryUiState.Error(AppEntryError.LoadStateError))
                }
          }
          .distinctUntilChanged()
          .onEach { state -> Timber.i("entryState = %s", state) }
          .stateIn(
              scope = viewModelScope,
              started = SharingStarted.Eagerly,
              initialValue = AppEntryUiState.Loading,
          )

  fun retry() {
    retryTrigger.tryEmit(true)
  }

  private fun determineEntryStateAfterAuthenticated(initData: AppInitData?): AppEntryUiState =
      when {
        // 已经登录，此刻必然已经创建了用户 init 数据
        initData == null -> AppEntryUiState.Error(AppEntryError.UserNotFoundAfterAuth)
        !initData.storageUriSelected -> AppEntryUiState.SelectMediaStorage(initData.userId)
        !initData.welcomeShown ->
            AppEntryUiState.Welcome(
                userId = initData.userId,
                needCreateFirstTopic = !initData.firstTopicCreated,
            )
        else -> AppEntryUiState.Ready(initData.userId)
      }
}
