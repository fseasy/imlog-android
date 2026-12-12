package top.fseasy.imlog.data.commonmain.media.audio

import co.touchlab.kermit.Logger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.EOFException
import okio.FileHandle
import okio.FileNotFoundException
import okio.FileSystem
import okio.Path
import okio.buffer
import top.fseasy.imlog.common.KermitLoggers

sealed interface AdtsQuickCheckResult {
  data class Valid(val config: AdtsAudioConfig) : AdtsQuickCheckResult

  data object Missing : AdtsQuickCheckResult

  data class Invalid(val reason: String) : AdtsQuickCheckResult
}

sealed interface AdtsPendingScanResult {
  data class Valid(
      val config: AdtsAudioConfig,
      val frameCount: Long,
      val duration: Duration,
      val validByteLength: Long,
      val trimmedTrailingBytes: Long,
  ) : AdtsPendingScanResult

  data object Missing : AdtsPendingScanResult

  data class Corrupted(
      val reason: String,
      val fileSize: Long,
  ) : AdtsPendingScanResult
}

/**
 * bind by DI, no need to be singleton
 */
class AdtsDraftScanner(
  private val fileSystem: FileSystem,
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val logger: Logger = KermitLoggers.media,
) {

  /**
   * Main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   *
   * O(1) 快速校验（用于已定稿的 base 或 Committed 草稿）： 只检查文件存在性及前 1~2 帧头合法性，避免进聊天页时全文件扫描或触发 Retriever IPC。
   */
  suspend fun quickValidate(path: Path): AdtsQuickCheckResult =
      withContext(ioDispatcher) {
        val metadata = fileSystem.metadataOrNull(path)
        if (metadata == null || !metadata.isRegularFile) {
          return@withContext AdtsQuickCheckResult.Missing
        }

        try {
          fileSystem.openReadOnly(path).use { handle ->
            val fileLength = handle.size()
            if (fileLength < AdtsFrameParser.MIN_HEADER_SIZE) {
              return@withContext AdtsQuickCheckResult.Invalid(
                  "File too small: $fileLength bytes",
              )
            }

            val header = ByteArray(AdtsFrameParser.MIN_HEADER_SIZE)
            handle.readFully(fileOffset = 0L, dst = header)

            val firstFrame =
                AdtsFrameParser.parseHeader(header)
                    ?: return@withContext AdtsQuickCheckResult.Invalid(
                        "Invalid ADTS header at offset 0",
                    )

            val firstFrameLen = firstFrame.frameLength.toLong()
            if (firstFrameLen < AdtsFrameParser.MIN_HEADER_SIZE) {
              return@withContext AdtsQuickCheckResult.Invalid(
                  "Invalid first frame length: $firstFrameLen",
              )
            }
            if (firstFrameLen > fileLength) {
              return@withContext AdtsQuickCheckResult.Invalid(
                  "First frame truncated: expected $firstFrameLen, actual $fileLength",
              )
            }

            // 如果文件足够长，顺便做第 2 帧双帧对齐校验，几乎彻底杜绝随机字节误判
            if (firstFrameLen + AdtsFrameParser.MIN_HEADER_SIZE <= fileLength) {
              handle.readFully(fileOffset = firstFrameLen, dst = header)
              val secondFrame = AdtsFrameParser.parseHeader(header)
              if (secondFrame == null || secondFrame.config != firstFrame.config) {
                return@withContext AdtsQuickCheckResult.Invalid(
                    "Second ADTS frame misaligned or config mismatch at offset $firstFrameLen",
                )
              }
            }

            AdtsQuickCheckResult.Valid(config = firstFrame.config)
          }
        } catch (_: FileNotFoundException) {
          AdtsQuickCheckResult.Missing
        } catch (e: Exception) {
          if (e is CancellationException) throw e
          logger.w(e) { "quickValidate failed for ${path.name}" }
          AdtsQuickCheckResult.Invalid(e.message ?: "Read failed")
        }
      }

  /**
   * Main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   *
   * 针对录音中断遗留的 pendingSegment：
   * 1. 全帧边界扫描，精确统计有效帧数与时长；
   * 2. 遇到末尾截断残帧时，若前面存在有效帧且 [trimCorruptedTail] 为 true，直接截断保留完整帧；
   * 3. 要求整个文件音频参数 (profile/sampleRate/channel) 一致，防止局部乱码污染。
   */
  suspend fun scanAndRepairPending(
      path: Path,
      trimCorruptedTail: Boolean = true,
  ): AdtsPendingScanResult =
      withContext(ioDispatcher) {
        val metadata = fileSystem.metadataOrNull(path)
        if (metadata == null || !metadata.isRegularFile) {
          return@withContext AdtsPendingScanResult.Missing
        }

        var fileLength = metadata.size ?: 0L
        try {
          var firstConfig: AdtsAudioConfig? = null
          var frameCount = 0L
          var totalSamples = 0L
          var offset = 0L

          fileSystem.openReadOnly(path).use { handle ->
            fileLength = handle.size()
            if (fileLength < AdtsFrameParser.MIN_HEADER_SIZE) {
              return@withContext AdtsPendingScanResult.Corrupted(
                  reason = "File too small ($fileLength bytes)",
                  fileSize = fileLength,
              )
            }

            val header = ByteArray(AdtsFrameParser.MIN_HEADER_SIZE)
            while (offset + AdtsFrameParser.MIN_HEADER_SIZE <= fileLength) {
              handle.readFully(fileOffset = offset, dst = header)

              val frame = AdtsFrameParser.parseHeader(header) ?: break
              val frameLen = frame.frameLength.toLong()

              // 防止异常帧长导致死循环或半帧越界
              if (frameLen < AdtsFrameParser.MIN_HEADER_SIZE) break
              if (offset + frameLen > fileLength) break

              val baseConfig = firstConfig
              if (baseConfig == null) {
                firstConfig = frame.config
              } else if (frame.config != baseConfig) {
                break
              }

              frameCount++
              totalSamples += frame.rawDataBlocks * 1024L
              offset += frameLen
            }
          }

          val resolvedConfig = firstConfig
          if (frameCount == 0L || resolvedConfig == null) {
            return@withContext AdtsPendingScanResult.Corrupted(
                reason = "No valid ADTS frames found",
                fileSize = fileLength,
            )
          }

          val validByteLength = offset
          val trimmedTrailingBytes = fileLength - validByteLength

          if (trimmedTrailingBytes > 0L && trimCorruptedTail) {
            fileSystem.openReadWrite(path, mustExist = true).use { rwHandle ->
              rwHandle.resize(validByteLength)
              rwHandle.flush()
            }
            logger.i {
              "Trimmed $trimmedTrailingBytes trailing bytes from ADTS draft ${path.name}, kept $frameCount frames"
            }
          }

          val durationUs = (totalSamples * 1_000_000L) / resolvedConfig.sampleRateHz
          AdtsPendingScanResult.Valid(
              config = resolvedConfig,
              frameCount = frameCount,
              duration = durationUs.microseconds,
              validByteLength = validByteLength,
              trimmedTrailingBytes = trimmedTrailingBytes,
          )
        } catch (_: FileNotFoundException) {
          AdtsPendingScanResult.Missing
        } catch (e: Exception) {
          if (e is CancellationException) throw e
          logger.w(e) { "scanAndRepairPending failed for ${path.name}" }
          AdtsPendingScanResult.Corrupted(
              reason = e.message ?: "Scan failed",
              fileSize = fileLength,
          )
        }
      }

  /**
   * Main-thread safe.
   *
   * 将 [basePath] 与 [pendingPath] 的有效部分按顺序合并写入 [destTempPath]。 调用前应确保两者通过了校验且 AdtsAudioConfig 一致。
   *
   * @throws kotlinx.coroutines.CancellationException
   * @throws IllegalArgumentException if [pendingValidByteLength] <= zero
   */
  suspend fun mergeAdtsFiles(
      basePath: Path,
      pendingPath: Path,
      pendingValidByteLength: Long,
      destTempPath: Path,
  ): Result<Unit> {
    require(pendingValidByteLength > 0L) { "pendingValidByteLength must be > 0" }

    return withContext(ioDispatcher) {
      try {
        destTempPath.parent?.let { fileSystem.createDirectories(it) }

        fileSystem.openReadWrite(destTempPath).use { outHandle ->
          outHandle.resize(0L)
          outHandle.sink().buffer().use { outSink ->
            fileSystem.source(basePath).use { baseSource ->
              outSink.writeAll(baseSource)
            }
            fileSystem.source(pendingPath).use { pendingSource ->
              outSink.write(pendingSource, pendingValidByteLength)
            }
          }
          // outSink 关闭后用户态缓冲已写入 FileHandle，再执行落盘 sync
          outHandle.flush()
        }
        Result.success(Unit)
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        logger.w(e) { "mergeAdtsFiles failed: dest=${destTempPath.name}" }
        Result.failure(e)
      }
    }
  }

  private fun FileHandle.readFully(
      fileOffset: Long,
      dst: ByteArray,
      byteCount: Int = dst.size,
  ) {
    var totalRead = 0
    while (totalRead < byteCount) {
      val read =
          read(
              fileOffset = fileOffset + totalRead,
              array = dst,
              arrayOffset = totalRead,
              byteCount = byteCount - totalRead,
          )
      if (read == -1) {
        throw EOFException("Unexpected EOF at offset=${fileOffset + totalRead}")
      }
      totalRead += read
    }
  }
}
