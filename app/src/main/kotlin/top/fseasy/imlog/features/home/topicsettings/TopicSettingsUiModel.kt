package top.fseasy.imlog.features.home.topicsettings

import androidx.compose.runtime.Immutable
import com.attafitamim.krop.core.crop.CropError
import top.fseasy.imlog.domain.model.Topic
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicPreference

sealed interface TopicSettingsUiState {
  data object Loading : TopicSettingsUiState

  data class Error(val error: TopicSettingsLoadError) : TopicSettingsUiState

  @Immutable
  data class Success(
      val topic: SettingsTopicUiModel,
      val isUpdatingAvatar: Boolean = false,
      val isDeleting: Boolean = false,
  ) : TopicSettingsUiState
}

enum class TopicSettingsLoadError {
  TopicNotFound,
}

sealed interface TopicSettingsActionError {
  data object UpdateNameFailed : TopicSettingsActionError

  data object UpdateDescriptionFailed : TopicSettingsActionError

  data object UpdatePreferenceFailed : TopicSettingsActionError

  data object SaveAvatarFileFailed : TopicSettingsActionError

  data object UpdateAvatarDbFailed : TopicSettingsActionError

  data object EncodeAvatarFailed : TopicSettingsActionError

  data class CropAvatarFailed(val error: CropError) : TopicSettingsActionError

  data object DeleteTopicFailed : TopicSettingsActionError
}

sealed interface TopicSettingsUiEvent {
  data object NavigateAfterDelete : TopicSettingsUiEvent

  data class ShowError(val error: TopicSettingsActionError) : TopicSettingsUiEvent
}

@Immutable
data class SettingsTopicUiModel(
    val id: TopicId,
    val name: String,
    val description: String?,
    val avatarModel: TopicAvatarModel,
    val isPinned: Boolean,
    val isArchived: Boolean,
)

internal fun buildSettingsTopicUiModel(
    topic: Topic,
    preference: TopicPreference,
) =
    SettingsTopicUiModel(
        id = topic.id,
        name = topic.name,
        description = topic.description,
        avatarModel = topic.avatarModel,
        isArchived = preference.isArchived,
        isPinned = preference.isPinned,
    )
