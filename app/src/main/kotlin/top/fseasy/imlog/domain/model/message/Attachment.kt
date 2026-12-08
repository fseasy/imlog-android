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

/**
 * 对外部选择的文件，需要先快速查一下本地 db 索引来获取基础信息。
 *
 * 做成 MessageType agnostic, 因为只查 db (Android SAF 走 context.contentResolver)
 */
data class FileIndexMetadata(
    val displayName: String,
    val fileSize: Long,
    val mimeType: String,
    val width: Int? = null,
    val height: Int? = null,
    val duration: Duration? = null,
)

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
