package top.fseasy.imlog.domain.media

import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId

/**
 * Background: app 里的文件资源，
 * 1. 可能存在非单一位置的中间态，如 attachment message, 要经历 source -> copy to cache -> copy to shared storage ->
 *    delete cache -> source invalid 的过程
 * 2. 或者本身就是一个临时文件，面临着被后台进程删除的可能；如临时录音文件
 *
 * 在 UI 侧，总是需要找到一个最可靠的文件位置，能够防止后台线程删掉它；如果不能，就启动 lease, 让它在 UI 是用过程中，不要被删除。
 *
 * 纯粹描述某一份附件在三个生命周期槽位上的路径（与它是图还是音视频无关）
 */
data class AttachmentPathSnapshot(
    val persistedPath: StoragePathModel?,
    val cachePath: StoragePathModel?,
    val fallbackSourcePath: StoragePathModel?,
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

/** 获取 message attachment file(path + metadata) 的接口；内部要查数据库 */
fun interface MessageAttachmentResolver<Meta> {
  /**
   * rule: main-thread safe
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun resolve(messageId: MessageId): AttachmentFile<Meta>?
}

/** Lease 返回的结果; acquired 后，它不会被删除；使用后，需要调用 release 标记是用完成 */
class AcquiredAttachmentMeta<out Meta>(
    val path: StoragePathModel,
    val metadata: Meta,
    val isPersisted: Boolean,
    private val onRelease: () -> Unit,
) {
  fun release() = onRelease()
}

/**
 * Leased Attachment File resolver. 不仅仅局限在 Message Attachment, 也支持 Local file.
 *
 * 在 file 之上，增加 Lease management.
 */
interface LeasedAttachmentFileResolver {
  /**
   * 对 Message 的 Attachment 获取 leased source
   *
   * NOTE: 之所以把 [fileResolver] 作为函数参数传入，而非作为构造函数参数，是为了让这个类实现可以本身成为单例。 同时，因为也不是所有方法都需要 dataSource,
   * 所以不作为实例的属性，也是可以理解的。代价就是，持有这个类的对象，自己得直接持有 [fileResolver]
   *
   * rule: main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun <Meta> acquireMessageAttachment(
      messageId: MessageId,
      fileResolver: MessageAttachmentResolver<Meta>,
  ): AcquiredAttachmentMeta<Meta>?

  /**
   * 仅给需要升级切换的业务调用（如播放器 Seek 时尝试切到持久化的 M4A）；图片直接不调即可
   *
   * rule: main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun <Meta> tryUpgradeMessageAttachmentToPersisted(
      messageId: MessageId,
      fileResolver: MessageAttachmentResolver<Meta>,
  ): AcquiredAttachmentMeta<Meta>?

  /**
   * 直接对已知的本地受控临时文件抢租约（如草稿录音/刚拍完还没入库的相机临时文件）
   *
   * rule: main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun <Meta> acquireLocalCache(
      path: StoragePathModel,
      metadata: Meta,
  ): AcquiredAttachmentMeta<Meta>?
}
