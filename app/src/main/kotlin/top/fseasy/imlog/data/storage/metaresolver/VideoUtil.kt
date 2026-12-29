package top.fseasy.imlog.data.storage.metaresolver

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.concurrent.futures.await
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.inspector.MetadataRetriever
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.message.VideoStreamInfo

object VideoUtil {

  /**
   * 使用 Media3 [MetadataRetriever] 读取本地视频文件宽高与时长（已根据 rotationDegrees 校正竖屏宽高）。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException
   */
  suspend fun readDimensionOrNull(context: Context, file: File): VideoStreamInfo? {
    if (!file.exists()) return null
    return readDimensionOrNull(context, Uri.fromFile(file))
  }

  /**
   * 使用 Media3 [MetadataRetriever] 读取视频宽高与时长（已根据 rotationDegrees 校正竖屏宽高）。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException
   */
  @OptIn(UnstableApi::class)
  suspend fun readDimensionOrNull(context: Context, uri: Uri): VideoStreamInfo? =
      withContext(Dispatchers.IO) {
        try {
          val mediaItem = MediaItem.fromUri(uri)
          MetadataRetriever.Builder(context, mediaItem).build().use { retriever ->
            val durationUs = retriever.retrieveDurationUs().await()
            val trackGroups = retriever.retrieveTrackGroups().await()

            var width = 0
            var height = 0
            loop@ for (i in 0 until trackGroups.length) {
              val trackGroup = trackGroups.get(i)
              for (j in 0 until trackGroup.length) {
                val format = trackGroup.getFormat(j)
                if (format.height > 0 && format.width > 0) {
                  val rotated = format.rotationDegrees == 90 || format.rotationDegrees == 270
                  width = if (rotated) format.height else format.width
                  height = if (rotated) format.width else format.height
                  break@loop
                }
              }
            }

            // 防止 durationUs 为 C.TIME_UNSET（负数）导致写出负时长
            val duration = if (durationUs > 0L) durationUs.microseconds else Duration.ZERO
            VideoStreamInfo(duration = duration, width = width, height = height)
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          KermitLoggers.storage.e(e) {
            "Failed to extract video metadata with Media3 MetadataRetriever: $uri"
          }
          null
        }
      }
}
