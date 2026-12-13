package top.fseasy.imlog.domain.model

import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType

@JvmInline
@Serializable
value class TopicId(val value: String) {
  init {
    require(value.startsWith(PREFIX)) { "Invalid TopicId prefix" }
  }

  companion object {
    private const val PREFIX = "top_"

    @OptIn(ExperimentalUuidApi::class)
    fun random(): TopicId {
      val uuid = Uuid.generateV7().toHexString()
      return TopicId("${PREFIX}${uuid}")
    }
  }
}

data class Topic(
    val id: TopicId,
    val name: String,
    val avatarModel: TopicAvatarModel,
    val description: String?,
    val creatorId: UserId?, // Can be null if creator is deleted
    val createdAt: Instant,
    val archived: Boolean,
)

/** For topic message snippet */
data class MessagePreview(
    val type: MessageType,
    val text: String?,
    val senderId: UserId,
    val senderName: String?,
)

/** For topic message snippet */
data class MessageDraftPreview(
    val quotedMessageId: MessageId? = null,
    val text: String? = null,
    val hasVoice: Boolean = false,
)

/** Element to show in Home screen topic lists. */
data class HomeTopic(
    val id: TopicId,
    val name: String,
    val avatarModel: TopicAvatarModel,
    val isPinned: Boolean,
    val hasUnread: Boolean,
    val messageUpdatedAt: Instant,
    val lastMessagePreview: MessagePreview?,
    val draft: MessageDraftPreview?,
    val description: String?,
)

enum class TopicMemberRole(val value: String) {
  Admin("admin"),
  Logger("logger"),
  Watcher("watcher");

  companion object {
    private val valueMap = entries.associateBy { it.value }

    fun fromValue(value: String): TopicMemberRole? = valueMap[value]

    /** Default is local logging => admin */
    val default: TopicMemberRole
      get() = TopicMemberRole.Admin
  }
}

data class TopicMember(
    val topicId: TopicId,
    val userId: UserId,
    val userNickname: String?,
    val role: String,
    val joinedAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean,
)

data class TopicPreference(
    val topicId: TopicId,
    val userId: UserId,
    val isArchived: Boolean = false,
    val isPinned: Boolean = false,
    val background: String? = null,
)

@Serializable
enum class MessageInputMode(val value: String) {
  Text("text"),
  @OptIn(ExperimentalSerializationApi::class) @JsonNames("Voice") HoldToRecord("hold-to-record"),
  VoiceNote("voice-note"),
  Attachment("attachment"),
  Camera("camera"),
}

/**
 * For composer draft
 *
 * only contains basic parts: for voice draft, we extract it to an independent part.
 */
@Serializable
data class MessageBasicDraft(
    val inputMode: MessageInputMode? = null,
    val quotedMessageId: MessageId? = null,
    val text: String? = null,
)
