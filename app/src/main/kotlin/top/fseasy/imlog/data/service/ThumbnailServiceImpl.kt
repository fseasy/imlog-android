package top.fseasy.imlog.data.service

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.OptIn
import androidx.concurrent.futures.await
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.inspector.frame.FrameExtractor
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import top.fseasy.imlog.data.mapper.toBitmapCompressFormat
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest
import top.fseasy.imlog.domain.service.ThumbnailService

@Singleton
class ThumbnailServiceImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val globalImageLoader: ImageLoader,
) : ThumbnailService {

  // 限制视频硬解并发，防止批量生成时耗尽 MediaCodec 实例
  private val videoSemaphore = Semaphore(permits = MAX_VIDEO_CONCURRENCY)

  // 限制后台图片缩略图并发，避免占满 globalImageLoader 解码槽位影响 UI 刷图
  private val imageSemaphore = Semaphore(permits = MAX_IMAGE_CONCURRENCY)

  // FrameExtractor 要求在同一应用线程上创建、调用并关闭；
  // 懒加载带 Looper 的专用单线程 Dispatcher，避免在 IO 线程池跨线程操作或阻塞主线程
  private val videoExtractorDispatcher by lazy {
    val thread = HandlerThread("VideoThumbnailExtractor").apply { start() }
    Handler(thread.looper).asCoroutineDispatcher("VideoThumbnailExtractor")
  }

  /** TODO: this function can be put to commonMain part. */
  override suspend fun generateImageThumbnail(request: ThumbnailGenerateRequest): ByteArray =
      imageSemaphore.withPermit {
        withContext(Dispatchers.IO) {
          val (targetW, targetH) =
              request.scale.calculateScaledDimension(
                  request.inputWidth,
                  request.inputHeight,
              )
          val imageRequest =
              ImageRequest.Builder(context)
                  .data(request.input) // injected imageLoader can handle the path directly
                  .allowHardware(false) // 需要读取像素压缩为 ByteArray，不能使用硬件位图
                  .precision(Precision.EXACT)
                  .scale(Scale.FIT)
                  .size(targetW, targetH)
                  .memoryCachePolicy(CachePolicy.DISABLED) // 一次性中间产物，避免挤占 UI 内存缓存
                  .diskCachePolicy(CachePolicy.DISABLED)
                  .crossfade(false)
                  .build()

          when (val result = globalImageLoader.execute(imageRequest)) {
            is SuccessResult ->
                bitmapToImageBytes(
                    result.image.toBitmap(),
                    quality = request.quality,
                    format = request.format,
                )
            is ErrorResult ->
                throw RuntimeException(
                    "Coil failed to generate image thumbnail: $request",
                    result.throwable,
                )
          }
        }
      }

  @OptIn(UnstableApi::class)
  override suspend fun generateVideoThumbnail(request: ThumbnailGenerateRequest): ByteArray =
      withContext(Dispatchers.IO) {
        // 文件路径解析等潜在 IO 放在 IO 线程完成，不占用专用抽帧线程和信号量时间
        val mediaItem = MediaItem.fromUri(request.input.toFile(context).toUri())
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

        val extractedBitmap = videoSemaphore.withPermit {
          withTimeout(VIDEO_EXTRACT_TIMEOUT_MS.milliseconds) {
            withContext(videoExtractorDispatcher) {
              FrameExtractor.Builder(context, mediaItem)
                  //  I 帧定位, 加速关键帧定位
                  .setSeekParameters(SeekParameters.CLOSEST_SYNC)
                  .setEffects(listOf(presentation))
                  .build()
                  .use { extractor ->
                    extractor.thumbnail.await().bitmap
                  }
            }
          }
        }

        // 退出 .use 与 semaphore 后再做 CPU 压缩，既能立即释放硬解资源，又能及时回收像素内存
        try {
          bitmapToImageBytes(
              extractedBitmap,
              quality = request.quality,
              format = request.format,
          )
        } finally {
          extractedBitmap.recycle()
        }
      }

  /** @throws IOException */
  private suspend fun bitmapToImageBytes(
      bitmap: Bitmap,
      quality: Int,
      format: AppImageFormat,
  ): ByteArray =
      withContext(Dispatchers.Default) {
        ByteArrayOutputStream(COMPRESS_INITIAL_BUFFER_BYTES).use { outputStream ->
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

  private companion object {
    const val MAX_VIDEO_CONCURRENCY = 2
    const val MAX_IMAGE_CONCURRENCY = 2
    // 防止抽帧卡死
    const val VIDEO_EXTRACT_TIMEOUT_MS = 15_000L
    const val COMPRESS_INITIAL_BUFFER_BYTES = 16 * 1024
  }
}
