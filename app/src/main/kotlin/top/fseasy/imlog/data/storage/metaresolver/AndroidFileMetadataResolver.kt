package top.fseasy.imlog.data.storage.metaresolver

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MediaDimension
import top.fseasy.imlog.domain.model.message.VideoStreamInfo

/**
 * Android 层的 FileMetadata resolver 实现。主要面向 [top.fseasy.imlog.domain.port.storage.FileMetadataInspector]
 * 封装各具体的 Utils.
 *
 * 如果 data 层需要更细致的调用，可以直接用具体的 Utils.
 */
@Singleton
class AndroidFileMetadataResolver
@Inject
constructor(
    @ApplicationContext private val context: Context,
) {

  /**
   * 仅从本地索引查询轻量属性（严格不开流，不触发云端下载）。
   *
   * 对 `file://` 本地文件，可能会读取文件头获取 MIME Type。但不会去读取 dimension/duration 等字段，因为这里不知道其文件的具体类型
   */
  suspend fun queryIndexOnly(uri: Uri): AttachmentMetadataSnapshot? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          if (!file.exists()) return@withContext null
          return@withContext AttachmentMetadataSnapshot(
              displayName = file.name,
              fileSize = file.length(),
              mimeType = MimeTypeUtils.readMimeTypeOrNull(file),
          )
        }

        val resolverQueried = ContentResolverMetadataQuerier.queryIndex(context, uri)
        // contentResolver 里面用 query 查 mimetype 可能不准或者查不到，还可以通过 .getType 或者名字后缀映射来获取。
        val finalMimeType =
            MimeTypeUtils.queryMimeTypeIndexOnlyOrNull(
                context = context,
                uri = uri,
                queriedMimeType = resolverQueried.mimeType,
                displayName = resolverQueried.displayName,
            )

        resolverQueried.copy(mimeType = finalMimeType)
      }

  suspend fun queryDisplayNameOrNull(uri: Uri): String? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          return@withContext uri.path?.let { File(it).name.takeIf(String::isNotEmpty) }
        }
        ContentResolverMetadataQuerier.queryDisplayNameOrNull(context, uri)
      }

  /**
   * 获取文件 MIME 类型；文件不存在或无法识别时返回 `null`。Uri 已含 file scheme.
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun readMimeTypeOrNull(
      uri: Uri,
      knownDisplayName: String? = null,
  ): String? = MimeTypeUtils.readMimeTypeOrNull(context, uri, knownDisplayName = knownDisplayName)

  /**
   * 获取音视频时长；文件不存在或解析失败时返回 `null`。 Uri 已含 file scheme.
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun probeMediaDurationOrNull(uri: Uri): Duration? =
      MediaDurationUtils.probeDurationOrNull(context, uri = uri)

  /**
   * NOTE: will open file to read header
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun readImageDimensionOrNull(uri: Uri): MediaDimension? =
      ImageUtil.readDimensionOrNull(context, uri = uri)

  /**
   * NOTE: will open file to read header
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun readVideoStreamInfoOrNull(uri: Uri): VideoStreamInfo? =
      VideoUtil.readDimensionOrNull(context, uri = uri)
}
