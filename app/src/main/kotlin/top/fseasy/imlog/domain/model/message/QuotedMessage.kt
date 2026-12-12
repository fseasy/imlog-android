package top.fseasy.imlog.domain.model.message

import kotlin.time.Duration
import kotlin.time.Instant
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.UserId

data class QuotedMessageSender(val id: UserId?, val name: LoadedUsername)

/**
 * we don't need some fields like waveform, so let's define a new content type for quoted message.
 */
sealed interface QuotedMessageContent {
  data class Text(val text: String) : QuotedMessageContent

  data class GenericFile(val displayFilename: LoadedDisplayName, val mimeType: String) :
      QuotedMessageContent

  data class Audio(val displayFilename: LoadedDisplayName, val duration: Duration) :
      QuotedMessageContent

  data class Voice(val duration: Duration) : QuotedMessageContent

  data class Image(val thumbnailPath: AppUniformPathModel?) : QuotedMessageContent

  data class Video(val thumbnailPath: AppUniformPathModel?) : QuotedMessageContent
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
