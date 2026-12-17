package top.fseasy.imlog.data.storage

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.mapper.toSupportedUriOrNull
import top.fseasy.imlog.data.storage.metaresolver.AndroidFileMetadataResolver
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MediaDimension
import top.fseasy.imlog.domain.model.message.VideoStreamInfo
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector

/**
 * 面向 Domain 层的实现；内部就是 uriResolver + metadataResolver 的浅封装.
 *
 * Android only 的调用，可以直接用底层的函数。
 */
@Singleton
class AndroidFileMetadataInspector
@Inject
internal constructor(
    private val metadataResolver: AndroidFileMetadataResolver,
    private val uriResolver: AndroidManagedPathUriResolver,
) : FileMetadataInspector {

  /**
   * 仅查询文件索引/轻量属性（严格不打开文件内容流，不会触发云端文件下载）。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @return Uri 无效则返回 null, 否则返回 [AttachmentMetadataSnapshot]
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun queryIndexMetadataOrNull(uriStr: UriStr): AttachmentMetadataSnapshot? {
    val uri = uriStr.toSupportedUriOrNull() ?: return null
    return metadataResolver.queryIndexOnly(uri)
  }

  /**
   * 解析 URI 的显示名称，解析失败或 URI 无效时返回 null。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun queryDisplayName(uriStr: UriStr): String? =
      withContext(Dispatchers.IO) {
        uriStr.toSupportedUriOrNull()?.let {
          metadataResolver.queryDisplayNameOrNull(it)
        }
      }

  /**
   * 获取文件 MIME 类型；文件不存在或无法识别时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun readMimetypeOrNull(path: AppManagedPathModel): String? =
      withContext(Dispatchers.IO) {
        uriResolver.resolveExistingOrNull(path)?.let {
          metadataResolver.readMimeTypeOrNull(it)
        }
      }

  /**
   * 获取音视频时长(可能打开文件头）；文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun probeMediaDurationOrNull(path: AppManagedPathModel): Duration? =
      withContext(Dispatchers.IO) {
        uriResolver.resolveExistingOrNull(path)?.let {
          metadataResolver.probeMediaDurationOrNull(it)
        }
      }

  /**
   * NOTE: will open file to read header
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun readImageDimensionOrNull(path: AppManagedPathModel): MediaDimension? =
      withContext(Dispatchers.IO) {
        uriResolver.resolveExistingOrNull(path)?.let {
          metadataResolver.readImageDimensionOrNull(it)
        }
      }

  /**
   * NOTE: will open file to read header
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun readVideoStreamInfoOrNull(path: AppManagedPathModel): VideoStreamInfo? =
      withContext(Dispatchers.IO) {
        uriResolver.resolveExistingOrNull(path)?.let {
          metadataResolver.readVideoStreamInfoOrNull(it)
        }
      }
}
