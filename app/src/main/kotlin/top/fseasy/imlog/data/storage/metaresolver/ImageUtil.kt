package top.fseasy.imlog.data.storage.metaresolver

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.message.MediaDimension

object ImageUtil {

  /**
   * 仅解码图片边界并结合 EXIF 方向校正宽高（返回实际展示宽高）。 不会将整张图片解码进内存；读取失败或图片损坏时返回 `null`。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException
   */
  suspend fun readDimensionOrNull(context: Context, uri: Uri): MediaDimension? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          return@withContext readDimensionOrNull(file)
        }

        try {
          val rawDimension =
              context.contentResolver.openInputStream(uri)?.use { stream ->
                syncReadRawDimensionFromStream(stream)
              } ?: return@withContext null

          val shouldSwap =
              try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                  shouldSwapByExif(ExifInterface(stream))
                } ?: false
              } catch (e: CancellationException) {
                throw e
              } catch (e: Exception) {
                // EXIF 读取失败（如无 EXIF 的格式）不应丢弃已解码出的有效尺寸
                KermitLoggers.storage.d(e) { "Failed to read EXIF orientation from uri: $uri" }
                false
              }

          rawDimension.applySwapIfNeeded(shouldSwap)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          KermitLoggers.storage.i(e) { "Failed to read image dimension from uri: $uri" }
          null
        }
      }

  /**
   * 仅解码本地 [file] 图片边界并结合 EXIF 方向校正宽高。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException
   *
   */
  suspend fun readDimensionOrNull(file: File): MediaDimension? =
      withContext(Dispatchers.IO) {
        try {
          if (!file.exists()) return@withContext null

          val rawDimension =
              file.inputStream().use { stream ->
                syncReadRawDimensionFromStream(stream)
              } ?: return@withContext null

          val shouldSwap =
              try {
                shouldSwapByExif(ExifInterface(file))
              } catch (e: Exception) {
                KermitLoggers.storage.d(e) { "Failed to read EXIF orientation from file: $file" }
                false
              }

          rawDimension.applySwapIfNeeded(shouldSwap)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          KermitLoggers.storage.i(e) { "Failed to read image dimension from file: $file" }
          null
        }
      }

  private fun syncReadRawDimensionFromStream(stream: InputStream): MediaDimension? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeStream(stream, null, options)
    // 解码失败时 outWidth/outHeight 为 -1，统一转为 null
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    return MediaDimension(options.outWidth, height = options.outHeight)
  }

  private fun shouldSwapByExif(exif: ExifInterface): Boolean {
    val orientation =
        exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    return when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90,
      ExifInterface.ORIENTATION_ROTATE_270,
      ExifInterface.ORIENTATION_TRANSPOSE,
      ExifInterface.ORIENTATION_TRANSVERSE -> true
      else -> false
    }
  }

  private fun MediaDimension.applySwapIfNeeded(swap: Boolean): MediaDimension =
      if (swap) MediaDimension(width = height, height = width) else this
}
