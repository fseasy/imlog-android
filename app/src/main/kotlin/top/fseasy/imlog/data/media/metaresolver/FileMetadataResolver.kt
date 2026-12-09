package top.fseasy.imlog.data.media.metaresolver

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.R
import top.fseasy.imlog.data.media.audio.AndroidAudioWaveformExtractor
import top.fseasy.imlog.domain.model.message.AudioMetadata
import top.fseasy.imlog.domain.model.message.PartialAttachmentMetadata
import top.fseasy.imlog.domain.model.message.GenericFileMetadata
import top.fseasy.imlog.domain.model.message.ImageMetadata
import top.fseasy.imlog.domain.model.message.VideoMetadata

/**
 * Android 侧的文件元数据解析工具类。 支持 `content://`（SAF / MediaStore）与 `file://` URI 以及本地
 * [File]，解析失败时自动降级到文件内容读取。
 */
@Singleton
class FileMetadataResolver
@Inject
constructor(
    private val waveformExtractor: AndroidAudioWaveformExtractor,
    @ApplicationContext private val context: Context,
) {

  /**
   * 对 content Uri (可能是云端文件）, 仅从本地 db 种快速查询出 Metadata 字段，不会触发文件读取；
   *
   * 对本地 File，有可能会读取文件头部来获取 mimetype.
   */
  suspend fun queryIndexOnly(uri: Uri): PartialAttachmentMetadata? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          if (!file.exists()) return@withContext null
          return@withContext PartialAttachmentMetadata(
              displayName = file.name,
              fileSize = file.length(),
              mimeType = MimeTypeUtils.getMimeTypeOrNull(file),
          )
        }

        // `content://`
        val fields =
            setOf(
                MetaDataField.DISPLAY_NAME,
                MetaDataField.FILE_SIZE,
                MetaDataField.MIME_TYPE,
                MetaDataField.WIDTH,
                MetaDataField.HEIGHT,
                MetaDataField.DURATION,
            )

        val result =
            ContentResolverMetadataQuerier.syncQueryMultipleFieldsOrNull(context, uri, fields)
        val displayName =
            result.getDisplayNameOrExecuteFallback(uri) ?: defaultDisplayNameProvider()
        val mimeType =
            MimeTypeUtils.getMimeTypeIndexOnlyOrNull(
                context = context,
                uri = uri,
                queriedMimeType = result.mimeType,
                displayName = displayName,
            )

        PartialAttachmentMetadata(
            displayName = displayName,
            fileSize = result.fileSize,
            mimeType = mimeType,
            width = result.width,
            height = result.height,
            duration = result.duration,
        )
      }

  /**
   * 获取 [uri] 对应的展示文件名；若无法查询到或解析失败，则返回 null
   * - `file://`：直接提取本地文件名，不走 `ContentResolver`。
   * - `content://`：优先查询 `DISPLAY_NAME`，缺失时回退到 URI 末段名称。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun getDisplayNameOrNull(
      context: Context,
      uri: Uri,
  ): String? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          return@withContext uri.path?.let { File(it).name.takeIf(String::isNotEmpty) }
        }
        val fields = setOf(MetaDataField.DISPLAY_NAME)
        val result =
            ContentResolverMetadataQuerier.syncQueryMultipleFieldsOrNull(context, uri, fields)
        result.getDisplayNameOrExecuteFallback(uri)
      }

  /**
   * 解析音频元数据。
   * - `file://`：转交本地文件解析，若路径无效或文件不存在则返回 `null`。
   * - `content://`：优先通过 `ContentResolver` 查询，缺失字段（如时长）自动回退读取媒体文件； 不会提前校验 `content://`
   *   是否存在，缺失字段将使用默认值兜底。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveAudio(
      context: Context,
      uri: Uri,
  ): AudioMetadata? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          return@withContext resolveAudio(file)
        }

        val fields =
            setOf(
                MetaDataField.DISPLAY_NAME,
                MetaDataField.FILE_SIZE,
                MetaDataField.MIME_TYPE,
                MetaDataField.DURATION,
            )
        val result =
            ContentResolverMetadataQuerier.syncQueryMultipleFieldsOrNull(context, uri, fields)

        val displayName = result.getDisplayNameOrExecuteFallback(uri, ::defaultDisplayNameProvider)
        val fileSize = result.getFileSizeOrExecuteFallback(context, uri)
        val mimeType = result.getMimeTypeOrExecuteFallback(context, uri = uri, default = "audio/*")
        val duration =
            result.duration
                ?: MediaDurationUtils.getDurationWithReadingFileOrNull(context, uri)
                ?: Duration.ZERO

        AudioMetadata(
            displayName = displayName,
            fileSize = fileSize,
            mimeType = mimeType,
            duration = duration,
        )
      }

  /**
   * 解析本地音频 [file] 的元数据；若文件不存在或不可访问，返回 `null`。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveAudio(
      file: File,
  ): AudioMetadata? =
      withContext(Dispatchers.IO) {
        val genericFileMetadata =
            resolveGenericFile(file, defaultMimeTypeWhenError = "audio/*")
                ?: return@withContext null
        val duration = MediaDurationUtils.getDuration(file)

        AudioMetadata(
            displayName = genericFileMetadata.displayName,
            fileSize = genericFileMetadata.fileSize,
            mimeType = genericFileMetadata.mimeType,
            duration = duration,
        )
      }

  /**
   * 解析视频元数据（含宽高与时长）。
   * - `file://`：转交本地文件解析，若路径无效或文件不存在则返回 `null`。
   * - `content://`：优先查询 `ContentResolver`，任一尺寸或时长缺失时回退读取视频帧信息。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveVideo(
      context: Context,
      uri: Uri,
  ): VideoMetadata? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          return@withContext resolveVideo(context, file)
        }

        val fields =
            setOf(
                MetaDataField.DISPLAY_NAME,
                MetaDataField.FILE_SIZE,
                MetaDataField.MIME_TYPE,
                MetaDataField.DURATION,
                MetaDataField.WIDTH,
                MetaDataField.HEIGHT,
            )
        val result =
            ContentResolverMetadataQuerier.syncQueryMultipleFieldsOrNull(context, uri, fields)

        val displayName = result.getDisplayNameOrExecuteFallback(uri, "unknown_video.mp4")
        val fileSize = result.getFileSizeOrExecuteFallback(context, uri)
        val mimeType = result.getMimeTypeOrExecuteFallback(context, uri, default = "video/*")
        var duration = result.duration
        var width = result.width
        var height = result.height

        if (duration == null || width == null || height == null) {
          val fallback = VideoUtil.readDimensionOrNull(context, uri)
          duration = fallback?.duration ?: duration ?: 0.milliseconds
          width = fallback?.width ?: width ?: 0
          height = fallback?.height ?: height ?: 0
        }

        VideoMetadata(
            displayName = displayName,
            fileSize = fileSize,
            mimeType = mimeType,
            duration = duration,
            width = width,
            height = height,
        )
      }

  /**
   * 解析本地视频 [file] 的元数据；若文件不存在或不可访问，返回 `null`。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveVideo(
      context: Context,
      file: File,
  ): VideoMetadata? =
      withContext(Dispatchers.IO) {
        val genericFileMetadata =
            resolveGenericFile(file, defaultMimeTypeWhenError = "video/*")
                ?: return@withContext null
        val dimension =
            VideoUtil.readDimensionOrNull(context, file) ?: VideoDimension(0.milliseconds, 0, 0)

        VideoMetadata(
            displayName = genericFileMetadata.displayName,
            fileSize = genericFileMetadata.fileSize,
            mimeType = genericFileMetadata.mimeType,
            width = dimension.width,
            height = dimension.height,
            duration = dimension.duration,
        )
      }

  /**
   * 解析图片元数据（含宽高）。
   * - `file://`：转交本地文件解析，若路径无效或文件不存在则返回 `null`。
   * - `content://`：优先查询 `ContentResolver`，宽高缺失时回退解码图片边界尺寸。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveImage(
      context: Context,
      uri: Uri,
  ): ImageMetadata? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          return@withContext resolveImage(file)
        }

        val fields =
            setOf(
                MetaDataField.DISPLAY_NAME,
                MetaDataField.FILE_SIZE,
                MetaDataField.MIME_TYPE,
                MetaDataField.WIDTH,
                MetaDataField.HEIGHT,
            )
        val result =
            ContentResolverMetadataQuerier.syncQueryMultipleFieldsOrNull(context, uri, fields)

        val displayName = result.getDisplayNameOrExecuteFallback(uri, ::defaultDisplayNameProvider)
        val fileSize = result.getFileSizeOrExecuteFallback(context, uri)
        val mimeType = result.getMimeTypeOrExecuteFallback(context, uri, default = "image/*")
        val (qWidth, qHeight) = result.width to result.height
        val (width, height) =
            if (qWidth != null && qHeight != null) {
              qWidth to qHeight
            } else {
              val readingResult = ImageUtil.readDimensionOrNull(context, uri = uri)
              val w = readingResult?.width ?: qWidth ?: 0
              val h = readingResult?.height ?: qHeight ?: 0
              w to h
            }

        ImageMetadata(
            displayName = displayName,
            fileSize = fileSize,
            mimeType = mimeType,
            width = width,
            height = height,
        )
      }

  /**
   * 解析本地图片 [file] 的元数据；若文件不存在或不可访问，返回 `null`。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveImage(
      file: File,
  ): ImageMetadata? =
      withContext(Dispatchers.IO) {
        val genericFileMetadata =
            resolveGenericFile(file, defaultMimeTypeWhenError = "image/*")
                ?: return@withContext null
        val dimension = ImageUtil.readDimensionOrNull(file) ?: ImageDimension(0, 0)

        ImageMetadata(
            displayName = genericFileMetadata.displayName,
            fileSize = genericFileMetadata.fileSize,
            mimeType = genericFileMetadata.mimeType,
            width = dimension.width,
            height = dimension.height,
        )
      }

  /**
   * 解析通用文件元数据（文件名、大小、MIME）。
   * - `file://`：转交本地文件解析，若路径无效或文件不存在则返回 `null`。
   * - `content://`：通过 `ContentResolver` 查询并执行兜底解析。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveGenericFile(
      context: Context,
      uri: Uri,
  ): GenericFileMetadata? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          return@withContext resolveGenericFile(file)
        }

        val fields =
            setOf(
                MetaDataField.DISPLAY_NAME,
                MetaDataField.FILE_SIZE,
                MetaDataField.MIME_TYPE,
            )
        val result =
            ContentResolverMetadataQuerier.syncQueryMultipleFieldsOrNull(context, uri, fields)

        val displayName = result.getDisplayNameOrExecuteFallback(uri, ::defaultDisplayNameProvider)
        val fileSize = result.getFileSizeOrExecuteFallback(context, uri)
        val mimeType =
            result.getMimeTypeOrExecuteFallback(
                context,
                uri,
                default = MimeTypeUtils.getErrorDefaultMimeType(),
            )

        GenericFileMetadata(
            displayName = displayName,
            fileSize = fileSize,
            mimeType = mimeType,
        )
      }

  /**
   * 解析本地通用文件 [file] 的元数据；若文件不存在或无权限访问，返回 `null`。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveGenericFile(
      file: File,
      defaultMimeTypeWhenError: String = MimeTypeUtils.getErrorDefaultMimeType(),
  ): GenericFileMetadata? =
      withContext(Dispatchers.IO) {
        val exists =
            try {
              file.exists()
            } catch (e: SecurityException) {
              Timber.w(e, "Failed to access file: $file")
              false
            }
        if (!exists) {
          return@withContext null
        }

        val displayName = file.name
        val fileSize =
            try {
              file.length()
            } catch (e: SecurityException) {
              Timber.w(e, "Failed to get file size for file: $file")
              0L
            }

        val mimeType = MimeTypeUtils.getMimeTypeOrNull(file) ?: defaultMimeTypeWhenError

        GenericFileMetadata(
            displayName = displayName,
            fileSize = fileSize,
            mimeType = mimeType,
        )
      }

  private fun defaultDisplayNameProvider() = context.getString(R.string.term_unknown_filename)
}
