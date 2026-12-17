package top.fseasy.imlog.features.appinit.welcome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.usecase.appinit.CreateFirstTopicResult
import top.fseasy.imlog.domain.usecase.appinit.WelcomeUseCase

@HiltViewModel(assistedFactory = WelcomeViewModel.Factory::class)
class WelcomeViewModel
@AssistedInject
constructor(
    @Assisted userIdRaw: String,
    private val welcomeUseCase: WelcomeUseCase,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(@Assisted userIdRaw: String): WelcomeViewModel
  }

  private val _uiState = MutableStateFlow(WelcomeUiState())
  val uiState = _uiState.asStateFlow()

  private val userId = UserId(userIdRaw)

  init {
    initializeWelcome()
  }

  private fun initializeWelcome() {
    viewModelScope.launch {
      createFirstTopic()
    }
  }

  fun retryTopicInit() {
    viewModelScope.launch { createFirstTopic() }
  }

  private suspend fun createFirstTopic() {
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
