package top.fseasy.imlog.data.service

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.OptIn
import androidx.concurrent.futures.await
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.inspector.frame.FrameExtractor
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.mapper.pathmodel.toUriOrThrow
import top.fseasy.imlog.data.mapper.toActualFileOrUri
import top.fseasy.imlog.data.mapper.toBitmapCompressFormat
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest
import top.fseasy.imlog.domain.service.ThumbnailService

@Singleton
class ThumbnailServiceImpl
@Inject
constructor(
    @param:ApplicationContext val context: Context,
) : ThumbnailService {
  override suspend fun generateImageThumbnail(request: ThumbnailGenerateRequest): ByteArray =
      withContext(Dispatchers.IO) {
        val sourceFile = request.input.toActualFileOrUri()
        val (targetW, targetH) =
            request.scale.calculateScaledDimension(
                request.inputWidth,
                request.inputHeight,
            )
        val imageRequest =
            ImageRequest.Builder(context)
                .data(sourceFile)
                .allowHardware(false) // 需要读取像素压缩为 ByteArray，不能使用硬件位图
                .precision(Precision.EXACT)
                .scale(Scale.FIT)
                .size(targetW, targetH)
                .memoryCachePolicy(CachePolicy.DISABLED) // 一次性中间产物，避免挤占 UI 内存缓存
                .diskCachePolicy(CachePolicy.DISABLED)
                .build()

        when (val result = context.imageLoader.execute(imageRequest)) {
          is SuccessResult ->
              bitmapToImageBytes(
                  result.image.toBitmap(),
                  quality = request.quality,
                  format = request.format,
              )
          is ErrorResult ->
              throw IOException("Coil failed to decode image: $sourceFile", result.throwable)
        }
      }

  @OptIn(UnstableApi::class)
  override suspend fun generateVideoThumbnail(request: ThumbnailGenerateRequest): ByteArray =
      withContext(Dispatchers.IO) {
        val mediaItem = MediaItem.fromUri(request.input.toUriOrThrow(context))
        val (targetW, targetH) =
            request.scale.calculateScaledDimension(
                request.inputWidth,
                request.inputHeight,
            )
        // CROP suits for both 2 scale condition under our calculated size
        val presentation =
            Presentation.createForWidthAndHeight(
                targetW,
                targetH,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
            )

        FrameExtractor.Builder(context, mediaItem).setEffects(listOf(presentation)).build().use {
            extractor ->
          val thumbnail = extractor.thumbnail.await()
          bitmapToImageBytes(
              thumbnail.bitmap,
              quality = request.quality,
              format = request.format,
          )
        }
      }

  /** @throws IOException */
  private suspend fun bitmapToImageBytes(
      bitmap: Bitmap,
      quality: Int,
      format: AppImageFormat,
  ): ByteArray =
      withContext(Dispatchers.Default) {
        ByteArrayOutputStream().use { outputStream ->
          val success =
              bitmap.compress(
                  format.toBitmapCompressFormat(),
                  quality,
                  outputStream,
              )
          if (!success) {
            throw IOException("Bitmap compression failed")
          }
          outputStream.toByteArray()
        }
      }
}
