package top.fseasy.imlog.ui.mapper

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import top.fseasy.imlog.data.media.encodeToImageBytes
import top.fseasy.imlog.domain.model.AppImageFormat

// ImageBitmapEncoder.android.kt
suspend fun ImageBitmap.encodeToByteArray(
  format: AppImageFormat,
  quality: Int,
): ByteArray = asAndroidBitmap().encodeToImageBytes(quality = quality, format = format)
