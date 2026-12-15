package top.fseasy.imlog.features.appinit.welcome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.AuthState
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.domain.usecase.CreateFirstTopicResult
import top.fseasy.imlog.domain.usecase.WelcomeUseCase

@HiltViewModel
class WelcomeViewModel
@Inject
constructor(
    // TODO: use factory to receive a UserId
    private val userRepository: UserRepository,
    private val welcomeUseCase: WelcomeUseCase,
) : ViewModel() {

  private val _uiState = MutableStateFlow(WelcomeUiState())
  val uiState = _uiState.asStateFlow()

  private var activeUserId: UserId? = null

  init {
    initializeWelcome()
  }

  private fun initializeWelcome() {
    viewModelScope.launch {
      val auth = userRepository.authState.filterIsInstance<AuthState.Authenticated>().first()
      activeUserId = auth.userId
      createFirstTopic(auth.userId)
    }
  }

  fun retryTopicInit() {
    val userId = activeUserId ?: return
    viewModelScope.launch { createFirstTopic(userId) }
  }

  private suspend fun createFirstTopic(userId: UserId) {
    _uiState.update { it.copy(topicInitState = TopicInitState.Preparing) }
    when (val r = welcomeUseCase.autoCreateFirstTopicAndMark(userId)) {
      is CreateFirstTopicResult.SkipCreate,
      is CreateFirstTopicResult.Success,
      -> _uiState.update { it.copy(topicInitState = TopicInitState.Ready) }

      is CreateFirstTopicResult.Failure -> {
        KermitLoggers.viewModel.e(r.cause) { "Create first topic failed" }
        _uiState.update {
          it.copy(topicInitState = TopicInitState.Failed(WelcomeError.CreateFirstTopicFailed))
        }
      }
    }
  }

  fun startApp() {
    val userId = activeUserId ?: return
    val current = _uiState.value
    if (current.isFinishing || current.topicInitState !is TopicInitState.Ready) return

    viewModelScope.launch {
      _uiState.update { it.copy(isFinishing = true, finishError = null) }
      welcomeUseCase.markWelcomeShown(userId).onFailure { e ->
        KermitLoggers.viewModel.e(e) { "Mark welcome shown failed" }
        _uiState.update {
          it.copy(isFinishing = false, finishError = WelcomeError.MarkWelcomeShownFailed)
        }
      }
    }
  }
}
