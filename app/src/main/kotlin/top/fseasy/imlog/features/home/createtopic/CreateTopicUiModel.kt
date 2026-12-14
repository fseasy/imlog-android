package top.fseasy.imlog.features.home.createtopic

import androidx.compose.runtime.Immutable
import com.attafitamim.krop.core.crop.CropError
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.ui.model.TaskExecuteState

@Immutable
data class CreateTopicUiState(
    val avatar: TopicAvatarModel,
    val avatarStageState: TaskExecuteState<Unit> = TaskExecuteState.Idle,
    val createTopicState: TaskExecuteState<TopicId> = TaskExecuteState.Idle,
) {
  val isStagingAvatar: Boolean
    get() = avatarStageState is TaskExecuteState.Executing

  val isCreatingTopic: Boolean
    get() = createTopicState is TaskExecuteState.Executing
}

sealed interface CreateTopicError {
  data object CopyAvatarFailed : CreateTopicError

  data object CreateTopicDbFailed : CreateTopicError

  data object StageAvatarFailed : CreateTopicError

  data object EncodeAvatarFailed : CreateTopicError

  data class CropAvatarFailed(val error: CropError) : CreateTopicError

  data object UnexpectedFailure : CreateTopicError
}

sealed interface CreateTopicUiEvent {
  data class NavigateToTopicUi(val topicId: TopicId) : CreateTopicUiEvent

  data class ShowError(val error: CreateTopicError) : CreateTopicUiEvent
}
