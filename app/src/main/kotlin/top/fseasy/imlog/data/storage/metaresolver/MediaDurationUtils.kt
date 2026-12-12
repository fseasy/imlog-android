package top.fseasy.imlog.data.storage.metaresolver

import android.content.ContentResolver
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.io.InputStream
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.data.commonmain.media.audio.AdtsFrameParser

object MediaDurationUtils {

  private const val MAX_ADTS_SYNC_SCAN_BYTES = 4096

  // ==========================================
  // Public APIs
  // ==========================================

  /** Main-thread safe. */
  suspend fun getDuration(file: File): Duration = getDurationOrNull(file) ?: Duration.ZERO

  /** Main-thread safe. */
  suspend fun getDurationOrNull(file: File): Duration? =
      withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) return@withContext null

        syncProbeDuration(
            setRetriever = { it.setDataSource(file.absolutePath) },
            setExtractor = { it.setDataSource(file.absolutePath) },
            openStream = { file.inputStream() },
        )
      }

  /** Main-thread safe. */
  suspend fun getDurationOrNull(context: Context, uri: Uri): Duration? {
    if (uri.scheme == ContentResolver.SCHEME_FILE) {
      val file = uri.path?.let(::File) ?: return null
      return getDurationOrNull(file)
    }

    return withContext(Dispatchers.IO) {
      syncGetDurationFromContentResolver(context, uri)
    } ?: getDurationWithReadingFileOrNull(context, uri)
  }

  /** 直接读取文件内容探测时长（跳过 ContentResolver 索引查询）。Main-thread safe. */
  suspend fun getDurationWithReadingFileOrNull(context: Context, uri: Uri): Duration? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          return@withContext getDurationOrNull(file)
        }

        syncProbeDuration(
            setRetriever = { it.setDataSource(context, uri) },
            setExtractor = { it.setDataSource(context, uri, null) },
            openStream = { context.contentResolver.openInputStream(uri) },
        )
      }

  // ==========================================
  // Unified Probe Pipeline
  // ==========================================

  private inline fun syncProbeDuration(
      crossinline setRetriever: (MediaMetadataRetriever) -> Unit,
      crossinline setExtractor: (MediaExtractor) -> Unit,
      openStream: () -> InputStream?,
  ): Duration? {
    return syncGetDurationFromRetriever { setRetriever(it) }
        ?: syncGetDurationFromExtractor { setExtractor(it) }
        ?: openStream()?.use(::syncGetDurationFromAdtsStream)
  }

  private fun syncGetDurationFromContentResolver(context: Context, uri: Uri): Duration? {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
    val projection = arrayOf(MediaStore.MediaColumns.DURATION)
    return try {
      context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return null
        val index = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
        if (index == -1) return null
        cursor.getString(index)?.toLongOrNull()?.takeIf { it > 0L }?.milliseconds
      }
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      Timber.w(e, "Failed to query media duration from ContentResolver: $uri")
      null
    }
  }

  private fun syncGetDurationFromRetriever(
      setDataSource: (MediaMetadataRetriever) -> Unit,
  ): Duration? {
    val retriever = MediaMetadataRetriever()
    return try {
      setDataSource(retriever)
      retriever
          .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
          ?.toLongOrNull()
          ?.takeIf { it > 0L }
          ?.milliseconds
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      Timber.w(e, "Failed to get duration from MediaMetadataRetriever")
      null
    } finally {
      runCatching { retriever.release() }
    }
  }

  private fun syncGetDurationFromExtractor(setDataSource: (MediaExtractor) -> Unit): Duration? {
    val extractor = MediaExtractor()
    return try {
      setDataSource(extractor)
      for (i in 0 until extractor.trackCount) {
        val format = extractor.getTrackFormat(i)
        if (format.containsKey(MediaFormat.KEY_DURATION)) {
          val durationUs = format.getLong(MediaFormat.KEY_DURATION)
          if (durationUs > 0L) return durationUs.microseconds
        }
      }
      null
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      Timber.w(e, "Failed to get duration from MediaExtractor")
      null
    } finally {
      runCatching { extractor.release() }
    }
  }

  /** 兜底防线：针对裸 ADTS (AAC) 的纯字节跳帧扫描，只读帧头，不计入末尾残帧。 */
  private fun syncGetDurationFromAdtsStream(inputStream: InputStream): Duration? {
    return try {
      val bufferedStream = inputStream.buffered(8192)
      var totalFrames = 0L
      var totalSamples = 0L
      var baseSampleRate = 0
      var scannedBytesForSync = 0
      val headerBytes = ByteArray(AdtsFrameParser.MIN_HEADER_SIZE)

      while (true) {
        bufferedStream.mark(AdtsFrameParser.MIN_HEADER_SIZE)
        val read = readFully(bufferedStream, headerBytes, AdtsFrameParser.MIN_HEADER_SIZE)
        if (read < AdtsFrameParser.MIN_HEADER_SIZE) break

        val frame = AdtsFrameParser.parseHeader(headerBytes)
        if (frame == null) {
          if (totalFrames == 0L && scannedBytesForSync < MAX_ADTS_SYNC_SCAN_BYTES) {
            bufferedStream.reset()
            if (bufferedStream.read() == -1) break
            scannedBytesForSync++
            continue
          }
          break
        }

        val payloadToSkip = (frame.frameLength - AdtsFrameParser.MIN_HEADER_SIZE).toLong()
        if (!skipExact(bufferedStream, payloadToSkip)) break

        if (baseSampleRate == 0) baseSampleRate = frame.config.sampleRateHz
        totalFrames++
        totalSamples += frame.rawDataBlocks * 1024L
      }

      // 至少命中 2 帧，避免非 AAC 文件前 4KB 内偶然撞中单次 0xFFF 同步字导致误判
      if (totalFrames >= 2L && baseSampleRate > 0) {
        ((totalSamples * 1_000_000L) / baseSampleRate).microseconds
      } else {
        null
      }
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      Timber.w(e, "Failed to parse ADTS stream")
      null
    }
  }

  private fun readFully(stream: InputStream, buffer: ByteArray, length: Int): Int {
    var totalRead = 0
    while (totalRead < length) {
      val read = stream.read(buffer, totalRead, length - totalRead)
      if (read == -1) break
      totalRead += read
    }
    return totalRead
  }

  /** 通过读取最后 1 字节规避底层 lseek 越过 EOF 仍返回正数的问题 */
  private fun skipExact(stream: InputStream, bytesToSkip: Long): Boolean {
    if (bytesToSkip <= 0L) return true
    var remaining = bytesToSkip
    while (remaining > 1L) {
      val skipped = stream.skip(remaining - 1L)
      if (skipped > 0L) {
        remaining -= skipped
      } else {
        if (stream.read() == -1) return false
        remaining -= 1L
      }
    }
    return stream.read() != -1
  }
}
