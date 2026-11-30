package top.fseasy.imlog.domain.model.message

import kotlin.time.Duration
import kotlin.time.Instant
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UserId

data class QuotedMessageSender(val id: UserId?, val name: String)

sealed interface QuotedMessageContent {
  data class Text(val text: String) : QuotedMessageContent

  // audio, voice all map to File
  data class File(val displayFilename: String, val mimeType: String) : QuotedMessageContent

  data class Voice(val duration: Duration) : QuotedMessageContent

  data class Image(val thumbnailPath: StoragePathModel?) : QuotedMessageContent

  data class Video(val thumbnailPath: StoragePathModel?) : QuotedMessageContent
}

sealed interface QuotedMessage {
  data object Deleted : QuotedMessage

  data class Matched(
      val id: MessageId,
      val sender: QuotedMessageSender,
      val createdAt: Instant,
      val content: QuotedMessageContent,
  ) : QuotedMessage
}
