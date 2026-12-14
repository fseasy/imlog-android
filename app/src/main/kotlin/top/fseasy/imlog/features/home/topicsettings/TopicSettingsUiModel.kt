package top.fseasy.imlog.features.home.topicsettings

import top.fseasy.imlog.domain.model.Topic
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicPreference
import top.fseasy.imlog.domain.model.UserId

sealed interface TopicSettingsUiState {
  data object Loading : TopicSettingsUiState

  data class Error(val userFriendlyReason: String) : TopicSettingsUiState

  data class Success(
      val userId: UserId,
      val topic: SettingsTopicUiModel,
  ) : TopicSettingsUiState
}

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
