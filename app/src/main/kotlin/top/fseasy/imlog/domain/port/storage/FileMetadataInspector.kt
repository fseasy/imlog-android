package top.fseasy.imlog.domain.port.storage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MediaDimension
import top.fseasy.imlog.domain.model.message.VideoStreamInfo
import kotlin.time.Duration

interface FileMetadataInspector {
  /**
   * 仅查询文件索引/轻量属性（严格不打开文件内容流，不会触发云端文件下载）。
   *
   * 适用于系统选文件后快速入库；未在索引中提供的宽高或时长将返回 null，待后续本地解码补全。
   *
   * Main-thread safe.
   *
   * @return Uri 无效则返回 null, 否则返回 [AttachmentMetadataSnapshot]
   */
  suspend fun queryIndexMetadataOrNull(uriStr: UriStr): AttachmentMetadataSnapshot?

  /**
   * 解析 URI 的显示名称，解析失败或 URI 无效时返回 null。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun queryDisplayName(uriStr: UriStr): String?

  suspend fun readMimetypeOrNull(path: AppManagedPathModel): String?

  suspend fun probeMediaDurationOrNull(path: AppManagedPathModel): Duration?

  suspend fun readImageDimensionOrNull(path: AppManagedPathModel): MediaDimension?

  suspend fun readVideoStreamInfoOrNull(path: AppManagedPathModel): VideoStreamInfo?
}
