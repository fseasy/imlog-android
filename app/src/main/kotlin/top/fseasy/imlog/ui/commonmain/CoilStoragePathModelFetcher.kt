package top.fseasy.imlog.ui.commonmain

import coil3.ImageLoader
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.toUri as toCoil3Uri
import okio.ForwardingSource
import okio.buffer
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.media.AcquiredAttachmentMeta
import top.fseasy.imlog.domain.media.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.media.MediaUriResolver
import top.fseasy.imlog.domain.media.MessageAttachmentResolver
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.AttachmentMimeTypeMeta
import top.fseasy.imlog.domain.repository.MessageRepository

/** show image based on [StoragePathModel] */
class CoilImagePathSourceFetcher(
    private val data: StoragePathModel,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val resolver: MediaUriResolver,
) : Fetcher {

  override suspend fun fetch(): FetchResult? {
    val resolvedData =
        resolver.resolve(data)
            ?: throw PathResolveException("Cannot resolve StoragePathModel: $data")

    // 委托给 Coil 各平台已注册的内置管线
    val mappedData = imageLoader.components.map(resolvedData, options)
    val (fetcher, _) =
        imageLoader.components.newFetcher(mappedData, options, imageLoader) ?: return null
    return fetcher.fetch()
  }

  class Factory(
      private val resolver: MediaUriResolver,
  ) : Fetcher.Factory<StoragePathModel> {
    override fun create(
        data: StoragePathModel,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher = CoilImagePathSourceFetcher(data, options, imageLoader, resolver)
  }
}

/**
 * NOTE: it additionally requires the [signInUserId] and `topicId` to generate the path, while
 * `topicId` can be acquired from db row.
 */
data class CoilMessageIdModel(
    val messageId: MessageId,
    val signInUserId: UserId,
)

class CoilImageMessageIdSourceFetcher(
    private val data: CoilMessageIdModel,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val uriResolver: MediaUriResolver,
    private val leasedFileResolver: LeasedAttachmentFileResolver,
    private val messageRepository: MessageRepository,
) : Fetcher {

  /**
   * @throws kotlinx.coroutines.CancellationException
   * @throws PathResolveException
   */
  override suspend fun fetch(): FetchResult? {
    val fileResolver = MessageAttachmentResolver { messageId ->
      messageRepository.getAttachmentMimeTypeMetaSnapshot(
          messageId,
          signInUserId = data.signInUserId,
      )
    }

    val acquired =
        leasedFileResolver.acquireMessageAttachment(data.messageId, fileResolver)
            ?: throw PathResolveException(
                "Cannot acquire image file for message: ${data.messageId}",
            )

    try {
      val mediaUri =
          uriResolver.resolve(acquired.path)
              ?: throw PathResolveException("Cannot resolve StoragePathModel: ${acquired.path}")

      val coilUri = mediaUri.value.toCoil3Uri()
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
      private val uriResolver: MediaUriResolver,
      private val leasedFileResolver: LeasedAttachmentFileResolver,
      private val messageRepository: MessageRepository,
  ) : Fetcher.Factory<CoilMessageIdModel> {
    override fun create(
        data: CoilMessageIdModel,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher =
        CoilImageMessageIdSourceFetcher(
            data,
            options,
            imageLoader,
            uriResolver = uriResolver,
            leasedFileResolver = leasedFileResolver,
            messageRepository = messageRepository,
        )
  }
}
