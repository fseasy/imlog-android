package top.fseasy.imlog.ui.commonmain

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.key.Keyer
import coil3.request.Options
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.port.storage.AppUniformPathUriResolver

/**
 * show image based on [AppUniformPathModel]. Can be Thumbnail condition, or any other condition
 * that holds the image file (like avatar image).
 *
 * 注意：对 Thumbnail, 为何这里不使用 LeasedManager:
 * - 正常流里：
 *         - db -> externalUriStr for raw file
 *         - db -> internal cache path for raw file [到这里很快，可能取消上一步的渲染]
 *         - db -> persisted thumbnail path
 *           [到这里时，经过了 thumbnail extract 的过程，coil 基本 100% 已经加载好了 -> 已释放了文件 这时 thumbnail 好了，先写 db，推流过去，coil 重新读 和 后台删 cache path 可能是同步的， 但其实已经不是竞态了——因为 cache path 已经被读完加载过了]
 * - 极端情况：thumbnail persisted path 推过来过程中，coil 已经在读 cache 且还没读完，cache 已经被删，
 *     - 此时 UI 侧还没收到新 path 的推送，coil 读取就会失败。
 *     - 但是，之后 UI 就会接到新的 path，coil 会再次读新的path
 *     - 代价就是：中间可能有 error 的闪烁？
 *     - 这个出现的概率实在可以忽略不计，切结果不是不可恢复的，所以问题不算大——没必要为此引入 LeasedManager, 那将把流极大地复杂化，不值得
 *
 * also recorded in [ARD/NO.03](/design/ADR/NO.03-message-attachment-cache-file-lease.md)
 */
class CoilFetcherOnUniformPath(
    private val data: AppUniformPathModel,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val pathUriResolver: AppUniformPathUriResolver,
) : Fetcher {

  override suspend fun fetch(): FetchResult? {
    val resolvedUriStr =
        pathUriResolver.resolveExistingOrNull(data)
            ?: throw PathResolveException("Cannot resolve StoragePathModel: $data")
    // 委托给 Coil 各平台已注册的内置管线 (传入 uri string)
    val mappedData = imageLoader.components.map(resolvedUriStr.value, options)
    val (fetcher, _) =
        imageLoader.components.newFetcher(mappedData, options, imageLoader) ?: return null
    return fetcher.fetch()
  }

  class Factory(
      private val pathUriResolver: AppUniformPathUriResolver,
  ) : Fetcher.Factory<AppUniformPathModel> {
    override fun create(
        data: AppUniformPathModel,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher = CoilFetcherOnUniformPath(data, options, imageLoader, pathUriResolver)
  }
}

/**
 * Here we define a default keyer on AppUniformPathModel, it can be override on UI side with
 * explicitly cacheKey setting
 */
class CoilKeyerOnUniformPath : Keyer<AppUniformPathModel> {
  override fun key(data: AppUniformPathModel, options: Options): String {
    return when (data) {
      // use `/` is safe as our path is sanitized.
      is AppManagedPathModel.Shared -> "shared:${data.fullRelativePath.joinToString("/")}"
      is AppManagedPathModel.Internal ->
          "internal:${data.root.name}:${data.fullRelativePath.joinToString("/")}"
      is UriStr -> data.value
    }
  }
}
