package top.fseasy.imlog.ui.commonmain

import coil3.ImageLoader
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.toUri as toCoil3Uri
import okio.ForwardingSource
import okio.buffer
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.port.storage.AcquiredAttachmentMeta
import top.fseasy.imlog.domain.port.storage.AppUniformPathUriResolver
import top.fseasy.imlog.domain.port.storage.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.port.storage.MessageAttachmentFileResolver
import top.fseasy.imlog.domain.repository.AttachmentMimeTypeMeta

/** 之前还有别的字段，现在只剩 MessageId 了，先留着吧，万一后面还要改呢 */
data class CoilMessageIdModel(
    val messageId: MessageId,
)

/**
 * 注意，这个会读取 message id 此刻的 file location path, 即
 * [top.fseasy.imlog.domain.model.message.AttachmentFile].
 *
 * 只适合用在 show full screen image 的场景，因为没法动态动态刷新获得新的 location snapshot, 同时要引入 LeasedManager 来防止 文件失效。
 */
class CoilFetcherOnMessageIdModel(
    private val data: CoilMessageIdModel,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val pathUriResolver: AppUniformPathUriResolver,
    private val leasedFileResolver: LeasedAttachmentFileResolver,
    private val messageAttachmentFileWithMimeResolver:
        MessageAttachmentFileResolver<AttachmentMimeTypeMeta>,
) : Fetcher {

  /**
   * @throws kotlinx.coroutines.CancellationException
   * @throws PathResolveException
   */
  override suspend fun fetch(): FetchResult? {

    val acquired =
        leasedFileResolver.acquireMessageAttachment(
            data.messageId,
            messageAttachmentFileWithMimeResolver,
        )
            ?: throw PathResolveException(
                "Cannot acquire image file for message: ${data.messageId}",
            )

    try {
      val fileUriStr =
          pathUriResolver.resolveExistingOrNull(acquired.path)
              ?: throw PathResolveException("Cannot resolve StoragePathModel: ${acquired.path}")

      val coilUri = fileUriStr.value.toCoil3Uri()
      val mappedData = imageLoader.components.map(coilUri, options)
      val (fetcher, _) =
          imageLoader.components.newFetcher(mappedData, options, imageLoader)
              ?: throw PathResolveException("No fetcher found for uri: $coilUri")

      return when (val result = fetcher.fetch()) {
        is SourceFetchResult -> attachLeaseRelease(result, acquired)
        is ImageFetchResult -> {
          acquired.release()
          result
        }
        null -> {
          acquired.release()
          null
        }
      }
    } catch (t: Throwable) {
      acquired.release()
      throw t
    }
  }

  private fun attachLeaseRelease(
      result: SourceFetchResult,
      acquired: AcquiredAttachmentMeta<AttachmentMimeTypeMeta>,
  ): SourceFetchResult {
    val mimeType = result.mimeType ?: acquired.metadata.mimeType
    val localFile = result.source.fileOrNull()

    if (localFile != null) {
      // 文件型 ImageSource（如 FileUriFetcher）：用原生 closeable 挂载释放，保持懒打开与零拷贝
      return SourceFetchResult(
          source =
              ImageSource(
                  file = localFile,
                  fileSystem = result.source.fileSystem,
                  closeable =
                      AutoCloseable {
                        try {
                          // 把原 source 也关闭
                          result.source.close()
                        } finally {
                          acquired.release()
                        }
                      },
                  metadata = result.source.metadata,
              ),
          mimeType = mimeType,
          dataSource = result.dataSource,
      )
    }

    // 非文件型 ImageSource（如 ContentUriFetcher）：包一层 ForwardingSource，关流时释放租约
    val rawBufferedSource =
        try {
          result.source.source()
        } catch (t: Throwable) {
          try {
            result.source.close()
          } finally {
            acquired.release()
          }
          throw t
        }

    val wrappedSource =
        object : ForwardingSource(rawBufferedSource) {
              override fun close() {
                try {
                  result.source.close()
                } finally {
                  acquired.release()
                }
              }
            }
            .buffer()

    return SourceFetchResult(
        source =
            ImageSource(
                source = wrappedSource,
                fileSystem = result.source.fileSystem,
                metadata = result.source.metadata,
            ),
        mimeType = mimeType,
        dataSource = result.dataSource,
    )
  }

  class Factory(
      private val pathUriResolver: AppUniformPathUriResolver,
      private val leasedFileResolver: LeasedAttachmentFileResolver,
      private val messageAttachmentFileWithMimeResolver:
          MessageAttachmentFileResolver<AttachmentMimeTypeMeta>,
  ) : Fetcher.Factory<CoilMessageIdModel> {
    override fun create(
        data: CoilMessageIdModel,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher =
        CoilFetcherOnMessageIdModel(
            data,
            options,
            imageLoader,
            pathUriResolver = pathUriResolver,
            leasedFileResolver = leasedFileResolver,
            messageAttachmentFileWithMimeResolver = messageAttachmentFileWithMimeResolver,
        )
  }
}


class CoilKeyerOnMessageIdModel : Keyer<CoilMessageIdModel> {
  override fun key(data: CoilMessageIdModel, options: Options): String {
    return data.messageId.value
  }
}
