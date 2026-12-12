package top.fseasy.imlog.data.media.audio

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.commonmain.media.audio.AdtsDraftScanner
import top.fseasy.imlog.data.commonmain.media.audio.AdtsPendingScanResult
import top.fseasy.imlog.data.commonmain.media.audio.AdtsQuickCheckResult
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.di.GeneralIoDispatcher
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.VoiceDraftDetail
import top.fseasy.imlog.domain.port.audio.AppendMergeResult
import top.fseasy.imlog.domain.port.audio.AudioRecordResult
import top.fseasy.imlog.domain.port.audio.AudioWaveformExtractor
import top.fseasy.imlog.domain.port.audio.CommittedAudioCheckResult
import top.fseasy.imlog.domain.port.audio.MergeAudioRecordingResult
import top.fseasy.imlog.domain.port.audio.MergeFailureReason
import top.fseasy.imlog.domain.port.audio.PendingAudioRecoveryResult
import top.fseasy.imlog.domain.port.audio.VoiceDraftAudioProcessor
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.repository.StorageRepository

class AdtsVoiceDraftAudioProcessor
@Inject
constructor(
    private val storageRepository: StorageRepository,
    private val waveformExtractor: AudioWaveformExtractor,
    private val adtsDraftScanner: AdtsDraftScanner,
    @GeneralIoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationContext private val context: Context,
) : VoiceDraftAudioProcessor {

  private val logger = KermitLoggers.media

  /**
   * Main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  override suspend fun validateCommitted(
      path: AppManagedPathModel.Internal,
  ): CommittedAudioCheckResult {
    val file = path.toFile(context)
    return when (val result = adtsDraftScanner.quickValidate(file.toOkioPath())) {
      is AdtsQuickCheckResult.Valid -> CommittedAudioCheckResult.Valid
      AdtsQuickCheckResult.Missing -> CommittedAudioCheckResult.Missing
      is AdtsQuickCheckResult.Invalid -> CommittedAudioCheckResult.Corrupted(result.reason)
    }
  }

  /**
   * Main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  override suspend fun recoverPending(
      path: AppManagedPathModel.Internal,
  ): PendingAudioRecoveryResult {
    val file = path.toFile(context)
    return when (
        val scan =
            adtsDraftScanner.scanAndRepairPending(file.toOkioPath(), trimCorruptedTail = true)
    ) {
      is AdtsPendingScanResult.Valid -> {
        val waveform = extractWaveform(path, scan.duration)
        PendingAudioRecoveryResult.Ready(duration = scan.duration, waveform = waveform)
      }
      AdtsPendingScanResult.Missing -> PendingAudioRecoveryResult.Missing
      is AdtsPendingScanResult.Corrupted -> PendingAudioRecoveryResult.Corrupted(scan.reason)
    }
  }

  /**
   * Main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  override suspend fun mergeWithRecovery(
      basePath: AppManagedPathModel.Internal,
      baseWaveform: Waveform?,
      baseDuration: Duration,
      pendingPath: AppManagedPathModel.Internal,
      destPath: AppManagedPathModel.Internal,
  ): AppendMergeResult {
    val baseFile = basePath.toFile(context)
    val baseCheck = adtsDraftScanner.quickValidate(baseFile.toOkioPath())
    if (baseCheck !is AdtsQuickCheckResult.Valid) {
      val reason = (baseCheck as? AdtsQuickCheckResult.Invalid)?.reason ?: "Base missing"
      return AppendMergeResult.BaseCorrupted(reason)
    }

    val pendingFile = pendingPath.toFile(context)
    val pendingScan =
        adtsDraftScanner.scanAndRepairPending(pendingFile.toOkioPath(), trimCorruptedTail = true)
    if (pendingScan !is AdtsPendingScanResult.Valid) {
      val reason = (pendingScan as? AdtsPendingScanResult.Corrupted)?.reason ?: "Pending missing"
      return AppendMergeResult.PendingUnrecoverableKeepBase(reason)
    }

    if (baseCheck.config != pendingScan.config) {
      return AppendMergeResult.IncompatibleFormat
    }

    val destFile = destPath.toFile(context)
    val committed =
        mergeAndCommit(
            baseFile = baseFile,
            pendingFile = pendingFile,
            pendingValidByteLength = pendingScan.validByteLength,
            destFile = destFile,
        )
    if (!committed) {
      return AppendMergeResult.PendingUnrecoverableKeepBase("Merge or commit failed")
    }

    val newDuration = baseDuration + pendingScan.duration
    val newWaveform =
        if (baseWaveform != null && !baseWaveform.isEmpty && baseDuration > Duration.ZERO) {
          // 到这里时，base audio 肯定是非空的，所以这里也同步对 baseWaveform 做内容非空的判定
          // 只对已修复的短 pending 段抽取波形，再纯内存拼接
          val pendingWaveform = extractWaveform(pendingPath, pendingScan.duration)
          baseWaveform.appendWaveform(
              oldDuration = baseDuration,
              other = pendingWaveform,
              otherDuration = pendingScan.duration,
          )
        } else {
          extractWaveform(destPath, newDuration)
        }

    return AppendMergeResult.Merged(
        duration = newDuration,
        waveform = newWaveform,
    )
  }

  /**
   * Main-thread safe.
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  override suspend fun mergeAudioRecording(
      base: VoiceDraftDetail,
      recordingResult: AudioRecordResult.Success,
      destPath: AppManagedPathModel.Internal,
  ): MergeAudioRecordingResult {
    val baseFile = base.filePath.toFile(context)
    val pendingFile = recordingResult.filePath.toFile(context)
    val destFile = destPath.toFile(context)

    return withContext(ioDispatcher + NonCancellable) {
      // 1) 快速处理空 appending（正常流程中短按秒停、未写盘或 0 字节的常见情况）
      if (!pendingFile.exists() || pendingFile.length() == 0L) {
        return@withContext handleEmptyAppending(
            base = base,
            baseFile = baseFile,
            destFile = destFile,
        )
      }

      // 2) O(1) 轻量检查（共读 ~28 bytes）：确保文件合法且采样率/声道一致
      val baseCheck = adtsDraftScanner.quickValidate(baseFile.toOkioPath())
      if (baseCheck !is AdtsQuickCheckResult.Valid) {
        val reason =
            when (baseCheck) {
              is AdtsQuickCheckResult.Invalid -> {
                logger.w { "ADTS check base found invalid: ${baseCheck.reason}" }
                MergeFailureReason.BaseAudioContentCorrupted
              }
              AdtsQuickCheckResult.Missing -> MergeFailureReason.BaseFileMissingOrEmpty
              is AdtsQuickCheckResult.Valid -> error("Unreachable")
            }
        return@withContext MergeAudioRecordingResult.Failure(reason)
      }

      val pendingCheck = adtsDraftScanner.quickValidate(pendingFile.toOkioPath())
      if (pendingCheck !is AdtsQuickCheckResult.Valid) {
        val reason =
            when (pendingCheck) {
              is AdtsQuickCheckResult.Invalid -> {
                logger.w { "ADTS check pending found invalid: ${pendingCheck.reason}" }
                MergeFailureReason.PendingAudioContentCorrupted
              }
              AdtsQuickCheckResult.Missing -> {
                // 前一步已检查过 exists()，此处仅作并发删文件兜底
                return@withContext handleEmptyAppending(
                    base = base,
                    baseFile = baseFile,
                    destFile = destFile,
                )
              }
              is AdtsQuickCheckResult.Valid -> error("Unreachable")
            }
        return@withContext MergeAudioRecordingResult.Failure(reason)
      }

      if (baseCheck.config != pendingCheck.config) {
        return@withContext MergeAudioRecordingResult.Failure(
            MergeFailureReason.IncompatibleFormat,
        )
      }

      // 3) 跳过全文件扫描与波形提取，直接合并并原子替换
      val committed =
          mergeAndCommit(
              baseFile = baseFile,
              pendingFile = pendingFile,
              pendingValidByteLength = pendingFile.length(),
              destFile = destFile,
          )
      if (committed) {
        val mergedDuration = base.duration + recordingResult.duration
        val mergedWaveform =
            base.waveform.appendSegment(
                base.duration,
                newRawAmplitudes = recordingResult.amplitudes,
                newDuration = recordingResult.duration,
            )
        MergeAudioRecordingResult.Success(duration = mergedDuration, waveform = mergedWaveform)
      } else {
        MergeAudioRecordingResult.Failure(MergeFailureReason.FileIo)
      }
    }
  }

  /**
   * Main-thread safe. No exception.
   *
   * @return if file has been quarantined. If false, it can be:
   *     1. deleted due to too short
   *     2. file is invalid or missing
   */
  override suspend fun quarantineOrDelete(
      path: AppManagedPathModel.Internal,
      quarantinePath: AppManagedPathModel.Shared,
  ): Boolean =
      withContext(ioDispatcher + NonCancellable) {
        runSuspendCatching {
          val file = path.toFile(context)
          if (!file.isFile) return@withContext false
          if (file.length() < MIN_QUARANTINE_BYTES) {
            file.delete()
            return@withContext false
          }
          storageRepository.copyFile(path, quarantinePath)
          runSuspendCatching { file.delete() }
          true // 只要 copyFile 成功即认为已完成隔离，忽略原文件删除失败
        }
            .getOrElse { e ->
              logger.w(e) { "quarantineOrDelete failed for $path" }
              false
            }
      }

  /**
   * 当 pending 文件不存在或为空：将 base 音频复制到 dest, 复用 base 的 duration + waveform。
   *
   * Must be called in IO context. No exception.
   */
  private fun handleEmptyAppending(
      base: VoiceDraftDetail,
      baseFile: File,
      destFile: File,
  ): MergeAudioRecordingResult {
    if (!baseFile.exists() || baseFile.length() == 0L) {
      return MergeAudioRecordingResult.Failure(MergeFailureReason.BothFileMissingOrEmpty)
    }

    return try {
      if (baseFile.canonicalFile != destFile.canonicalFile) {
        // copy base -> tmp (with fsync), atomic move tmp -> dest,
        // 避免直接覆盖 dest 时复制到一半发生强杀导致原音频损坏
        val tempFile = createMergingTempFile(destFile)
        try {
          copyFileWithSync(src = baseFile, dst = tempFile)
          if (!commitTempFile(tempFile, destFile)) {
            return MergeAudioRecordingResult.Failure(MergeFailureReason.FileIo)
          }
        } finally {
          runCatching { Files.deleteIfExists(tempFile.toPath()) }
        }
      }
      MergeAudioRecordingResult.Success(duration = base.duration, waveform = base.waveform)
    } catch (e: Exception) {
      logger.w(e) { "Copy base to ${destFile.name} failed" }
      MergeAudioRecordingResult.Failure(MergeFailureReason.FileIo)
    }
  }

  /** Main-thread safe. No exception. */
  private suspend fun mergeAndCommit(
      baseFile: File,
      pendingFile: File,
      pendingValidByteLength: Long,
      destFile: File,
  ): Boolean =
      withContext(ioDispatcher + NonCancellable) {
        val tempFile = createMergingTempFile(destFile)
        val mergeResult =
            adtsDraftScanner.mergeAdtsFiles(
                basePath = baseFile.toOkioPath(),
                pendingPath = pendingFile.toOkioPath(),
                pendingValidByteLength = pendingValidByteLength,
                destTempPath = tempFile.toOkioPath(),
            )

        if (mergeResult.isFailure) {
          logger.w(mergeResult.exceptionOrNull()) {
            "mergeAdtsFiles failed for ${destFile.name}"
          }
          runCatching { Files.deleteIfExists(tempFile.toPath()) }
          return@withContext false
        }

        commitTempFile(tempFile, destFile)
      }

  private fun copyFileWithSync(src: File, dst: File) {
    dst.parentFile?.mkdirs()
    FileInputStream(src).use { input ->
      FileOutputStream(dst).use { output ->
        input.copyTo(output)
        output.fd.sync()
      }
    }
  }

  /** NOT Main-thread safe, must be called in IO context. No exception. */
  private fun commitTempFile(tempFile: File, destFile: File): Boolean {
    return try {
      destFile.parentFile?.mkdirs()
      try {
        Files.move(
            tempFile.toPath(),
            destFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
      } catch (_: AtomicMoveNotSupportedException) {
        Files.move(
            tempFile.toPath(),
            destFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
        )
      }
      true
    } catch (e: Exception) {
      logger.w(e) { "Move merged file ${tempFile.name} -> ${destFile.name} failed" }
      false
    } finally {
      runCatching { Files.deleteIfExists(tempFile.toPath()) }
    }
  }

  private fun createMergingTempFile(destFile: File): File {
    val parent = destFile.parentFile ?: destFile.absoluteFile.parentFile
    return File(parent, "${destFile.name}.${Uuid.random()}.merging.tmp")
  }

  /** Main-thread safe. */
  private suspend fun extractWaveform(path: AppManagedPathModel.Internal, duration: Duration) =
      waveformExtractor.extractOrNull(path, duration)?.waveform
          ?: Waveform.getSilencePlaceholder(duration)

  private companion object {
    // 低于此大小的损坏文件连 1~2 帧音频都凑不齐，直接清理，不污染用户 Shared 目录
    const val MIN_QUARANTINE_BYTES = 256L
  }
}
