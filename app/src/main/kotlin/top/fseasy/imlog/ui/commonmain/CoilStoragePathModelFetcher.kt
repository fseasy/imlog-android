package top.fseasy.imlog.ui.commonmain

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.request.Options
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.media.MediaUriResolver
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId

class CoilMediaOnPathFetcher(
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
    ): Fetcher = CoilMediaOnPathFetcher(data, options, imageLoader, resolver)
  }
}

/**
 * 1. it needs MessageId to locate the db row
 * 2. it needs the signInUserId, topicId to generate the path, while topicId can be queried from db
 *    row.
 */
data class CoilMediaIdModel(
    val messageId: MessageId,
    val signInUserId: UserId,
)

class CoilMediaOnIdFetcher(
    private val data: CoilMediaIdModel,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val resolver: MediaUriResolver,
    private val
) : Fetcher {

  /**
   * @throws kotlinx.coroutines.CancellationException
   * @throws PathResolveException
   */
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
  ) : Fetcher.Factory<CoilMediaIdModel> {
    override fun create(
        data: CoilMediaIdModel,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher = CoilMediaOnIdFetcher(data, options, imageLoader, resolver)
  }
}
