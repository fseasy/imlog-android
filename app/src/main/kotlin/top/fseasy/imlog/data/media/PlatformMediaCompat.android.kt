package top.fseasy.imlog.data.media

import coil3.Bitmap
import coil3.request.ImageRequest
import coil3.request.allowHardware
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.mapper.toBitmapCompressFormat
import top.fseasy.imlog.domain.model.AppImageFormat

private const val COMPRESS_INITIAL_BUFFER_BYTES = 16 * 1024

// TODO: add actual after KMP
fun ImageRequest.Builder.disableHardwareBitmap(): ImageRequest.Builder = allowHardware(false)

// TODO: add actual after KMP
suspend fun Bitmap.encodeToImageBytes(
    quality: Int,
    format: AppImageFormat,
): ByteArray =
    withContext(Dispatchers.Default) {
      ByteArrayOutputStream(COMPRESS_INITIAL_BUFFER_BYTES).use { outputStream ->
        val success = compress(format.toBitmapCompressFormat(), quality, outputStream)
        if (!success) {
          throw IOException("Bitmap compression failed")
        }
        outputStream.toByteArray()
      }
    }
