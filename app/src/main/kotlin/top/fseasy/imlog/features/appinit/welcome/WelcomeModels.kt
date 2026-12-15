package top.fseasy.imlog.features.appinit.welcome

import androidx.compose.runtime.Immutable

sealed interface TopicInitState {
  data object Preparing : TopicInitState

  data object Ready : TopicInitState

  data class Failed(val error: WelcomeError) : TopicInitState
}

@Immutable
data class WelcomeUiState(
    val topicInitState: TopicInitState = TopicInitState.Preparing,
    val isFinishing: Boolean = false,
    val finishError: WelcomeError? = null,
)

enum class WelcomeError {
  CreateFirstTopicFailed,
  MarkWelcomeShownFailed,
}
