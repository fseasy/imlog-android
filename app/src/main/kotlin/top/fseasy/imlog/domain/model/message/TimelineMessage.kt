package top.fseasy.imlog.domain.model.message

import kotlin.time.Instant
import top.fseasy.imlog.domain.model.UserAvatarModel
import top.fseasy.imlog.domain.model.UserId

data class MessageSender(
    val id: UserId,
    val name: LoadedUsername,
    val avatarModel: UserAvatarModel,
)

/** For Timeline feature */
data class TimelineMessage(
    val id: MessageId,
    val sender: MessageSender,
    val quotedMessage: QuotedMessage?,
    val createdAt: Instant,
    val content: MessageContent,
    val persisted: Boolean = false,
)
