package top.fseasy.imlog.domain.model.message

import kotlin.time.Duration
import top.fseasy.imlog.domain.media.audio.Waveform

/** Used for DTO -> Domain */
enum class MessageAttachmentType {
  Image,
  Video,
  Audio,
  GenericFile,
}

fun MessageType.toMessageAttachmentType() =
    when (this) {
      MessageType.Text -> null
      MessageType.Image -> MessageAttachmentType.Image
      MessageType.Video -> MessageAttachmentType.Video
      // Voice/Audio share the same AttachmentType.
      MessageType.Voice,
      MessageType.Audio -> MessageAttachmentType.Audio
      MessageType.GenericFile -> MessageAttachmentType.GenericFile
    }

sealed interface AttachmentMetadata {
  val displayName: String
  val fileSize: Long
  val mimeType: String

  sealed interface WithThumbnail : AttachmentMetadata {
    val width: Int
    val height: Int
  }
}

data class AudioMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
    val duration: Duration,
    val waveform: Waveform,
) : AttachmentMetadata

data class VideoMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
    val duration: Duration,
    override val width: Int,
    override val height: Int,
    val waveform: Waveform,
) : AttachmentMetadata.WithThumbnail

data class ImageMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
    override val width: Int,
    override val height: Int,
) : AttachmentMetadata.WithThumbnail

data class GenericFileMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
) : AttachmentMetadata
