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
    // 创建成功后保持锁定，直到导航离开，避免重复提交。
    get() = createTopicState is TaskExecuteState.Executing || createTopicState is TaskExecuteState.Success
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
