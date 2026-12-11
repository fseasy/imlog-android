package top.fseasy.imlog.domain.port.storage

import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.message.AttachmentFile
import top.fseasy.imlog.domain.model.message.MessageId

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
      path: AppManagedPathModel,
      metadata: Meta,
  ): AcquiredAttachmentMeta<Meta>?
}

/** Lease 返回的结果; acquired 后，它不会被删除；使用后，需要调用 release 标记是用完成 */
class AcquiredAttachmentMeta<out Meta>(
    val path: AppUniformPathModel,
    val metadata: Meta,
    val isPersisted: Boolean,
    private val onRelease: () -> Unit,
) {
  fun release() = onRelease()
}

/**
 * 获取 message attachment file(path + metadata) 的接口；内部要查数据库
 *
 * 因为是泛型，所以它并不会有一个单例的实现，而是在调用 [LeasedAttachmentFileResolver.acquireMessageAttachment]
 * 之前，用一个函数来实例化——通过捕获 [top.fseasy.imlog.domain.repository.MessageRepository] 来实现具体的需求。
 */
fun interface MessageAttachmentResolver<Meta> {
  /**
   * rule: main-thread safe
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun resolve(messageId: MessageId): AttachmentFile<Meta>?
}
