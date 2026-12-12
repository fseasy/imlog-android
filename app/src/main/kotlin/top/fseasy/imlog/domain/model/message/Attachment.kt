package top.fseasy.imlog.domain.model.message

import kotlin.time.Duration
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr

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

/**
 * Background: app 里的文件资源，
 * 1. 可能存在非单一位置的中间态，如 attachment message, 要经历 source -> copy to cache -> copy to shared storage ->
 *    delete cache -> source invalid 的过程
 * 2. 或者本身就是一个临时文件，面临着被 后台进程 删除的可能；如临时录音文件
 *
 * 在 UI 侧，总是需要找到一个最可靠的文件位置，能够防止后台线程删掉它；如果不能，就启动 lease, 让它在 UI 是用过程中，不要被删除。
 *
 * 纯粹描述某一份附件在三个生命周期槽位上的路径（与它是图还是音视频无关）
 */
data class AttachmentPathSnapshot(
    val persistedPath: AppManagedPathModel?,
    val cachePath: AppManagedPathModel.Internal?,
    val fallbackSourceUriStr: UriStr?,
)

/**
 * File = Path + meta 的含义。比 PathWithMeta 更漂亮。
 *
 * 抽象出泛型 Meta，从而让获取不同文件 meta 信息时，整个 data source 的逻辑复用
 */
data class AttachmentFile<out Meta>(
    val paths: AttachmentPathSnapshot,
    val metadata: Meta,
)
