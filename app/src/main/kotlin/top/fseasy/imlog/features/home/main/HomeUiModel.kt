package top.fseasy.imlog.features.home.main

import androidx.compose.runtime.Immutable
import kotlin.time.Instant
import top.fseasy.imlog.domain.model.HomeTopic
import top.fseasy.imlog.domain.model.MessageDraftPreview
import top.fseasy.imlog.domain.model.MessagePreview
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageType

@Immutable
data class HomeTopicListUiState(
    val loading: Boolean = true,
    val topics: List<HomeTopicUiModel> = emptyList(),
)

@Immutable
data class MoreOptionMenuAction(
    val onCreateTopic: () -> Unit,
    val onOpenAppSettings: () -> Unit,
)

@Immutable
sealed interface SnippetHeader {
  data object None : SnippetHeader

  data object Draft : SnippetHeader
}

@Immutable
sealed interface SnippetBody {
  data object Empty : SnippetBody

  data object VoiceDraft : SnippetBody

  data class PlainText(val text: String) : SnippetBody

  data class TypedMessage(
      val senderName: String?,
      val type: MessageType,
      val text: String?,
  ) : SnippetBody
}

@Immutable
data class HomeTopicSnippet(
    val header: SnippetHeader,
    val body: SnippetBody,
)

@Immutable
data class HomeTopicUiModel(
    val id: TopicId,
    val name: String,
    val avatarModel: TopicAvatarModel,
    val isPinned: Boolean,
    val hasUnread: Boolean,
    val messageUpdatedAt: Instant,
    val snippet: HomeTopicSnippet,
)

enum class HomeTopicActionError {
  TogglePinFailed,
  ToggleArchiveFailed,
  DeleteTopicFailed,
}

sealed interface HomeTopicUiEvent {
  data class ShowError(val error: HomeTopicActionError) : HomeTopicUiEvent
}

fun HomeTopic.toUiModel(currentUserId: UserId): HomeTopicUiModel =
    HomeTopicUiModel(
        id = id,
        name = name,
        avatarModel = avatarModel,
        isPinned = isPinned,
        hasUnread = hasUnread,
        messageUpdatedAt = messageUpdatedAt,
        snippet =
            buildHomeTopicSnippet(
                currentUserId = currentUserId,
                lastMessagePreview = lastMessagePreview,
                draft = draft,
                description = description,
            ),
    )

private fun buildHomeTopicSnippet(
    currentUserId: UserId,
    lastMessagePreview: MessagePreview?,
    draft: MessageDraftPreview?,
    description: String?,
): HomeTopicSnippet {
  draft?.toSnippet()?.let {
    return it
  }
  lastMessagePreview?.toSnippet(currentUserId)?.let {
    return it
  }
  description
      ?.trim()
      ?.takeIf { it.isNotEmpty() }
      ?.let {
        return HomeTopicSnippet(header = SnippetHeader.None, body = SnippetBody.PlainText(it))
      }
  return HomeTopicSnippet(header = SnippetHeader.None, body = SnippetBody.Empty)
}

private fun MessageDraftPreview.toSnippet(): HomeTopicSnippet? =
    when {
      hasVoice -> HomeTopicSnippet(header = SnippetHeader.Draft, body = SnippetBody.VoiceDraft)
      !text.isNullOrBlank() ->
          HomeTopicSnippet(header = SnippetHeader.Draft, body = SnippetBody.PlainText(text.trim()))
      quotedMessageId != null ->
          HomeTopicSnippet(header = SnippetHeader.Draft, body = SnippetBody.Empty)
      else -> null
    }

private fun MessagePreview.toSnippet(currentUserId: UserId): HomeTopicSnippet =
    HomeTopicSnippet(
        header = SnippetHeader.None,
        body =
            SnippetBody.TypedMessage(
                senderName = senderName?.takeIf { senderId != currentUserId },
                type = type,
                text = text?.trim()?.takeIf { it.isNotEmpty() },
            ),
    )
