package top.fseasy.imlog.data.service

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.commonmain.model.AbsolutePathModel
import top.fseasy.imlog.domain.service.AudioRemuxService

class AndroidAudioRemuxService @Inject constructor() : AudioRemuxService {

  override suspend fun remuxAdtsToM4a(
      srcPath: AbsolutePathModel,
      targetPath: AbsolutePathModel,
  ) =
      withContext(Dispatchers.IO) {
        val srcFilePath = srcPath.requireLocalFilePath()
        val tgtFilePath = targetPath.requireLocalFilePath()
        val targetFile = File(tgtFilePath)
        targetFile.parentFile?.mkdirs()

        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
          extractor.setDataSource(srcFilePath)
          val audioTrackIndex = findFirstAudioTrackIndex(extractor)
          require(audioTrackIndex >= 0) { "No audio track found in $srcFilePath" }

          extractor.selectTrack(audioTrackIndex)
          val format = extractor.getTrackFormat(audioTrackIndex)

          muxer = MediaMuxer(tgtFilePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
          val muxerTrackIndex = muxer.addTrack(format)
          muxer.start()
          muxerStarted = true

          val maxInputSize =
              if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024)
              } else {
                256 * 1024
              }
          val buffer = ByteBuffer.allocate(maxInputSize)
          val bufferInfo = MediaCodec.BufferInfo()
          var lastPresentationTimeUs = -1L

          while (true) {
            coroutineContext.ensureActive()
            buffer.clear()
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break

            val sampleTimeUs = extractor.sampleTime
            if (sampleTimeUs < 0) {
              extractor.advance()
              continue
            }
            // 保证时间戳严格单调非递减，避免个别异常帧导致 MediaMuxer 抛 IllegalArgumentException
            val safePtsUs =
                if (sampleTimeUs <= lastPresentationTimeUs) {
                  lastPresentationTimeUs + 1L
                } else {
                  sampleTimeUs
                }
            lastPresentationTimeUs = safePtsUs

            bufferInfo.offset = 0
            bufferInfo.size = sampleSize
            bufferInfo.presentationTimeUs = safePtsUs
            bufferInfo.flags =
                if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                  MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                  0
                }

            muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
            extractor.advance()
          }
        } catch (t: Throwable) {
          // 出现异常或协程取消时删除不完整的输出文件
          targetFile.delete()
          throw t
        } finally {
          if (muxerStarted) {
            runCatching { muxer?.stop() }
          }
          runCatching { muxer?.release() }
          runCatching { extractor.release() }
        }
      }

  private fun findFirstAudioTrackIndex(extractor: MediaExtractor): Int {
    for (i in 0 until extractor.trackCount) {
      val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
      if (mime.startsWith("audio/")) return i
    }
    return -1
  }

  private fun AbsolutePathModel.requireLocalFilePath(): String =
      when (this) {
        is AbsolutePathModel.FilePathModel -> path // 请对齐你 AbsolutePathModel 的具体子类名
        else -> error("AudioRemuxService expects local file path, got $this")
      }
}
