package top.fseasy.imlog.data.media

import android.content.Context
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
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import top.fseasy.imlog.data.commonmain.media.VideoThumbnailExtractor
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest

@Singleton
class AndroidVideoThumbnailExtractor
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : VideoThumbnailExtractor {

  private val videoSemaphore = Semaphore(permits = MAX_VIDEO_CONCURRENCY)

  private val videoExtractorDispatcher by lazy {
    val thread = HandlerThread("VideoThumbnailExtractor").apply { start() }
    Handler(thread.looper).asCoroutineDispatcher("VideoThumbnailExtractor")
  }

  @OptIn(UnstableApi::class)
  override suspend fun extractThumbnail(request: ThumbnailGenerateRequest): ByteArray =
      withContext(Dispatchers.IO) {
        val mediaItem = MediaItem.fromUri(request.input.toFile(context).toUri())
        val (targetW, targetH) =
            request.scale.calculateScaledDimension(
                request.inputWidth,
                request.inputHeight,
            )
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
                  .setSeekParameters(SeekParameters.CLOSEST_SYNC)
                  .setEffects(listOf(presentation))
                  .build()
                  .use { extractor -> extractor.thumbnail.await().bitmap }
            }
          }
        }

        try {
          extractedBitmap.encodeToImageBytes(
              quality = request.quality,
              format = request.format,
          )
        } finally {
          extractedBitmap.recycle()
        }
      }

  private companion object {
    const val MAX_VIDEO_CONCURRENCY = 2
    const val VIDEO_EXTRACT_TIMEOUT_MS = 15_000L
  }
}
