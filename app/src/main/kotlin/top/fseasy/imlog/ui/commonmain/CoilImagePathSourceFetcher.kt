package top.fseasy.imlog.ui.commonmain

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.request.Options
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.media.MediaUriResolver
import top.fseasy.imlog.domain.model.AppManagedPathModel

/** show image based on [top.fseasy.imlog.domain.model.AppManagedPathModel] */
class CoilImagePathSourceFetcher(
  private val data: AppManagedPathModel,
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
  ) : Fetcher.Factory<AppManagedPathModel> {
    override fun create(
      data: AppManagedPathModel,
      options: Options,
      imageLoader: ImageLoader,
    ): Fetcher = CoilImagePathSourceFetcher(data, options, imageLoader, resolver)
  }
}