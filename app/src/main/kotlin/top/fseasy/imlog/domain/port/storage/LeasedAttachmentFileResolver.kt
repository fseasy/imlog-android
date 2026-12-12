package top.fseasy.imlog.domain.port.storage

import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.message.AttachmentFile
import top.fseasy.imlog.domain.model.message.MessageId

/**
 * Leased AttachmentFile resolver. 支持 Message Attachment, 也支持 Local file.
 *
 * 在 file 之上，增加 Lease management.
 *
 * Background：UI 前端渲染读取的文件（如视频、音频、图片）背后可能只是一个临时文件
 *
 * （典型例子就是 message timeline 里随后台任务而不断变化的文件地址，也就是 [AttachmentFile] 解决的问题），
 *
 * 为了防止播放途中文件被删掉，需要一个 lease 逻辑——返回临时文件时需要 acquire, 后台任务删除时，不能直接删，而是要用同一个 lease manager
 * 做标记删除。这样前台释放后，被标记的文件会被删除。
 *
 * 不做这套逻辑的话，cache 文件就只能等后台轮询等方式删掉； 这套逻辑提升了文件释放的效率。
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
      fileResolver: MessageAttachmentFileResolver<Meta>,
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
      fileResolver: MessageAttachmentFileResolver<Meta>,
  ): AcquiredAttachmentMeta<Meta>?

  /**
   * 直接对已知的本地受控临时文件抢租约（如草稿录音/刚拍完还没入库的相机临时文件）
   *
   * rule: main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun <Meta> acquireLocalCache(
      path: AppManagedPathModel.Internal,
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
 * 因为 metadata 要求不同，所以这里做了泛型。
 *
 * 实现时，Android 侧是 di 注入。
 */
fun interface MessageAttachmentFileResolver<Meta> {
  /**
   * rule: main-thread safe
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun resolve(messageId: MessageId): AttachmentFile<Meta>?
}
