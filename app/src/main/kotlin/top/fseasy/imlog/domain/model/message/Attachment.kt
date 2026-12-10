package top.fseasy.imlog.domain.model.message

import kotlin.time.Duration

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
 * 在入库阶段和后台运行中，将所有公共的 metadata 字段汇聚到这里方便处理。直接映射 db 原始值。
 *
 * 用处：
 *
 * 1. 对外部选择的文件，需要先快速查一下本地 db 索引来获取基础信息，返回的就是这个 【第一次用】
 *
 *    这里保证一定给出 displayName! 因为只有这个阶段它才能拿到 displayName —— copy 到 internal 后就拿不到了； 而其他字段可以在 internal
 *    file 上再慢慢补全。
 * 2. 后台处理时，查 db 返回的 Task 信息中，使用这个
 */
data class AttachmentMetadataSnapshot(
    val displayName: String,
    val fileSize: Long? = null,
    val mimeType: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val duration: Duration? = null,
)

data class MediaDimension(
    val width: Int,
    val height: Int,
)

data class VideoStreamInfo(
    val width: Int,
    val height: Int,
    val duration: Duration,
)

sealed interface AttachmentMetadata {
  val displayName: String
  val fileSize: Long
  val mimeType: String

  sealed interface WithDimension : AttachmentMetadata {
    val width: Int
    val height: Int
  }
}

data class AudioMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
    val duration: Duration,
) : AttachmentMetadata

data class VideoMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
    val duration: Duration,
    override val width: Int,
    override val height: Int,
) : AttachmentMetadata.WithDimension

data class ImageMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
    override val width: Int,
    override val height: Int,
) : AttachmentMetadata.WithDimension

data class GenericFileMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
) : AttachmentMetadata
