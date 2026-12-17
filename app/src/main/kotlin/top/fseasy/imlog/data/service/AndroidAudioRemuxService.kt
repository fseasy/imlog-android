package top.fseasy.imlog.data.service

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.service.AudioRemuxService
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.microseconds

/** 全局共用，内部加并发限制 */
@Singleton
class AndroidAudioRemuxService
@Inject
internal constructor(
    @ApplicationContext private val context: Context,
) : AudioRemuxService {

  private val remuxSemaphore = Semaphore(permits = 3)

  override suspend fun remuxAdtsToM4a(
      srcPath: AppManagedPathModel.Internal,
      targetPath: AppManagedPathModel.Internal,
  ): kotlin.time.Duration = remuxSemaphore.withPermit {
    withContext(Dispatchers.IO) {
      val srcFile = srcPath.toFile(context)
      val targetFile = targetPath.toFile(context)
      require(srcFile.canonicalPath != targetFile.canonicalPath) {
        "Source and target files must be different: $srcFile"
      }

      val parentDir =
          requireNotNull(targetFile.parentFile) {
            "Target file must have a parent directory: $targetFile"
          }
      if (!parentDir.exists() && !parentDir.mkdirs() && !parentDir.exists()) {
        throw IOException("Failed to create parent directory: $parentDir")
      }

      val tempFile = File(parentDir, "${targetFile.name}.${System.nanoTime()}.tmp")
      val extractor = MediaExtractor()
      var muxer: MediaMuxer? = null
      var muxerStarted = false
      var succeeded = false

      try {
        extractor.setDataSource(srcFile.absolutePath)
        val audioTrackIndex = findFirstAacTrackIndex(extractor)
        require(audioTrackIndex >= 0) { "No AAC audio track found in $srcFile" }

        extractor.selectTrack(audioTrackIndex)
        val format = extractor.getTrackFormat(audioTrackIndex)

        val isAdts =
            if (format.containsKey(MediaFormat.KEY_IS_ADTS)) {
              format.getInteger(MediaFormat.KEY_IS_ADTS) != 0
            } else {
              false
            }
        require(!isAdts && format.containsKey("csd-0")) {
          "Track format is not raw AAC with csd-0: $format"
        }

        muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val muxerTrackIndex = muxer.addTrack(format)
        muxer.start()
        muxerStarted = true

        val initialCapacity =
            if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
              format
                  .getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
                  .coerceIn(MIN_BUFFER_SIZE, MAX_SAMPLE_BUFFER_SIZE)
            } else {
              DEFAULT_BUFFER_SIZE
            }
        var buffer = ByteBuffer.allocateDirect(initialCapacity)
        val bufferInfo = MediaCodec.BufferInfo()
        var lastPresentationTimeUs = -1L
        var sampleCount = 0

        while (true) {
          coroutineContext.ensureActive()

          val neededSize = extractor.sampleSize
          if (neededSize > buffer.capacity()) {
            check(neededSize <= MAX_SAMPLE_BUFFER_SIZE) {
              "AAC sample size too large: $neededSize bytes"
            }
            buffer = ByteBuffer.allocateDirect(neededSize.toInt())
          }

          buffer.clear()
          val sampleSize = extractor.readSampleData(buffer, 0)
          if (sampleSize < 0) break
          if (sampleSize == 0) {
            extractor.advance()
            continue
          }

          val sampleTimeUs = extractor.sampleTime
          if (sampleTimeUs < 0) {
            extractor.advance()
            continue
          }

          val safePtsUs =
              if (sampleTimeUs <= lastPresentationTimeUs) {
                lastPresentationTimeUs + 1L
              } else {
                sampleTimeUs
              }
          lastPresentationTimeUs = safePtsUs

          bufferInfo.set(
              0,
              sampleSize,
              safePtsUs,
              if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                MediaCodec.BUFFER_FLAG_KEY_FRAME
              } else {
                0
              },
          )

          muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
          sampleCount++
          extractor.advance()
        }

        check(sampleCount > 0) { "No valid AAC samples found in $srcFile" }

        // 先置 false，防止 stop() 抛异常后在 finally 中重复调用 stop()
        muxerStarted = false
        muxer.stop()

        // 释放 muxer 文件句柄后再进行重命名落位
        muxer.release()
        muxer = null

        coroutineContext.ensureActive()
        replaceTargetFile(tempFile, targetFile)
        succeeded = true
        return@withContext lastPresentationTimeUs.microseconds
      } finally {
        if (muxerStarted) {
          runCatching { muxer?.stop() }
        }
        runCatching { muxer?.release() }
        runCatching { extractor.release() }
        if (!succeeded) {
          tempFile.delete()
        }
      }
    }
  }

  private fun replaceTargetFile(tempFile: File, targetFile: File) {
    Files.move(
        tempFile.toPath(),
        targetFile.toPath(),
        StandardCopyOption.REPLACE_EXISTING,
    )
  }

  private fun findFirstAacTrackIndex(extractor: MediaExtractor): Int {
    for (i in 0 until extractor.trackCount) {
      val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
      if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) return i
    }
    return -1
  }

  private companion object {
    const val MIN_BUFFER_SIZE = 64 * 1024
    const val DEFAULT_BUFFER_SIZE = 256 * 1024
    const val MAX_SAMPLE_BUFFER_SIZE = 1024 * 1024
  }
}
