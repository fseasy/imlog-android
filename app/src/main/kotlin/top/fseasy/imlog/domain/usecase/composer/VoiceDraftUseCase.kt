package top.fseasy.imlog.domain.usecase.composer

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.LoadedVoiceDraft
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.model.VoiceDraftDetail
import top.fseasy.imlog.domain.policy.pathpolicy.VoiceDraftPathPolicy
import top.fseasy.imlog.domain.port.audio.AppendMergeResult
import top.fseasy.imlog.domain.port.audio.AudioRecordResult
import top.fseasy.imlog.domain.port.audio.CommittedAudioCheckResult
import top.fseasy.imlog.domain.port.audio.MergeAudioRecordingResult
import top.fseasy.imlog.domain.port.audio.MergeFailureReason
import top.fseasy.imlog.domain.port.audio.PendingAudioRecoveryResult
import top.fseasy.imlog.domain.port.audio.VoiceDraftAudioProcessor
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.composer.CommitOnRecordingSuccessResult.Success

data class PreparedVoiceDraft(
    val draft: VoiceDraft.Committed?, // 绝对干净：voice 要么 null，要么 Committed
    val recoveryNotice: DraftRecoveryNotice? = null,
    val persistedDraft: VoiceDraft? = draft,
)

sealed interface DraftRecoveryNotice {
  /** 仅表示已成功保留到共享存储的副本。 */
  val quarantinedFilePath: AppManagedPathModel.Shared?
    get() = null

  data class SaveFailedWithBackup(
      override val quarantinedFilePath: AppManagedPathModel.Shared,
  ) : DraftRecoveryNotice

  /** 未生成备份，仅可尝试临时打开内部原件。 */
  data class BackupFailed(
      val originalFilePath: AppManagedPathModel.Internal,
  ) : DraftRecoveryNotice

  data object RestoreFailed : DraftRecoveryNotice

  data object UpdateFailed : DraftRecoveryNotice

  /** 追加片段损坏或不兼容，已保留之前的 base */
  data class AppendingSegmentDiscarded(
      override val quarantinedFilePath: AppManagedPathModel.Shared?,
  ) : DraftRecoveryNotice

  /** base 损坏或丢失，但保留了新录制的追加片段 */
  data class BaseSegmentLostKeptPending(
      override val quarantinedFilePath: AppManagedPathModel.Shared?,
  ) : DraftRecoveryNotice

  /** 整个语音草稿无法恢复（均已损坏/丢失，或 JSON 损坏） */
  data class VoiceDraftCorrupted(
      override val quarantinedFilePath: AppManagedPathModel.Shared?,
  ) : DraftRecoveryNotice
}

data class CommitDraftOnRecordingFailureResult(
    val draft: VoiceDraft.Committed?,
    val filesToDelete: List<AppManagedPathModel.Internal>,
)

sealed interface CommitOnRecordingSuccessResult {
  data class Success(
      val draft: VoiceDraft.Committed,
      val filesToDelete: List<AppManagedPathModel.Internal>,
  ) : CommitOnRecordingSuccessResult

  data class Failure(
      val reason: MergeFailureReason,
  ) : CommitOnRecordingSuccessResult
}

/** NOT auto-inject yet. we can uniform it under KMP */
class VoiceDraftUseCase(
    private val storageRepository: StorageRepository,
    private val topicRepository: TopicRepository,
    private val draftPathUseCase: VoiceDraftPathPolicy,
    private val outputAudioFileExtension: String,
    private val audioProcessor: VoiceDraftAudioProcessor,
) {

  fun newVoiceDraftPath(now: Instant = Clock.System.now()) =
      draftPathUseCase.newVoiceDraftPath(
          messageTimestamp = now,
          audioFileExtension = outputAudioFileExtension,
      )

  /**
   * following Write Ahead Log rule: just recording the path to the draft.
   *
   * No IO operations. No Exception will be thrown.
   */
  fun createBaseVoiceDraft(
      now: Instant = Clock.System.now(),
  ): VoiceDraft.ActiveRecording.Base {
    val path = newVoiceDraftPath(now)
    return VoiceDraft.ActiveRecording.Base(path)
  }

  fun createAppendingVoiceDraft(
      baseDraft: VoiceDraft.Committed,
      now: Instant = Clock.System.now(),
  ): VoiceDraft.ActiveRecording.Appending {
    val path = newVoiceDraftPath(now)
    return VoiceDraft.ActiveRecording.Appending(base = baseDraft.detail, recordingFilePath = path)
  }

  /**
   * safe for main-thread.
   *
   * No exception.
   */
  suspend fun commitOnRecordingSuccess(
      draft: VoiceDraft.ActiveRecording,
      audioRecordResult: AudioRecordResult.Success,
  ): CommitOnRecordingSuccessResult =
      withContext(Dispatchers.IO + NonCancellable) {
        when (draft) {
          is VoiceDraft.ActiveRecording.Appending -> {
            val destPath = newVoiceDraftPath()
            val result =
                audioProcessor.mergeAudioRecording(
                    base = draft.base,
                    recordingResult = audioRecordResult,
                    destPath = destPath,
                )
            when (result) {
              is MergeAudioRecordingResult.Success ->
                  Success(
                      draft =
                          VoiceDraft.Committed(
                              VoiceDraftDetail(
                                  filePath = destPath,
                                  duration = result.duration,
                                  waveform = result.waveform,
                              ),
                          ),
                      filesToDelete = listOf(draft.base.filePath, audioRecordResult.filePath),
                  )
              is MergeAudioRecordingResult.Failure ->
                  CommitOnRecordingSuccessResult.Failure(result.reason)
            }
          }
          is VoiceDraft.ActiveRecording.Base ->
              Success(
                  draft =
                      VoiceDraft.Committed(
                          VoiceDraftDetail(
                              audioRecordResult.filePath,
                              duration = audioRecordResult.duration,
                              waveform =
                                  Waveform.fromRawAmplitudes(
                                      audioRecordResult.amplitudes,
                                      audioRecordResult.duration,
                                  ),
                          ),
                      ),
                  filesToDelete = emptyList(),
              )
        }
      }

  suspend fun saveDraftToDbOrThrow(userId: UserId, topicId: TopicId, draft: VoiceDraft?) {
    check(topicRepository.setMessageDraftVoiceContent(userId, topicId, draft)) {
      "Voice draft update affected no rows"
    }
  }

  /** 有效录音可能仍被数据库引用，不能走损坏文件的 quarantineOrDelete。 */
  suspend fun backupUnsavedRecording(
      path: AppManagedPathModel.Internal,
  ): DraftRecoveryNotice {
    val backup = runSuspendCatching {
      val target = draftPathUseCase.newQuarantinePath(path.fullRelativePath.last())
      val size = storageRepository.fileSizeOrNull(path)
      val copy = storageRepository.copyFile(path, target, srcMimeType = "audio/aac")
      check(copy.bytesCopied > 0L && (size == null || copy.bytesCopied == size)) {
        "Incomplete voice backup"
      }
      copy.actualPath
    }.onFailure { KermitLoggers.usecase.e(it) { "Voice backup failed" } }.getOrNull()
    return if (backup != null) DraftRecoveryNotice.SaveFailedWithBackup(backup)
    else DraftRecoveryNotice.BackupFailed(path)
  }

  suspend fun cleanupAfterCommit(paths: List<AppManagedPathModel.Internal>) {
    if (paths.isEmpty()) return
    runSuspendCatching { storageRepository.deleteFiles(paths) }
        .onFailure { KermitLoggers.usecase.w(it) { "Failed to clean up old voice segments" } }
  }

  /**
   * 进入聊天页面时调用： 读取、校验并自愈语音草稿，确保输出的 draft 要么为 null，要么是可直接播放/发送的 Committed。
   *
   * Main-thread safe.
   */
  suspend fun prepareVoiceDraftOnEnter(
      userId: UserId,
      topicId: TopicId,
  ): PreparedVoiceDraft =
      withContext(Dispatchers.IO) {
        when (val loaded = topicRepository.getMessageVoiceDraft(userId, topicId)) {
          LoadedVoiceDraft.None -> PreparedVoiceDraft(draft = null)

          LoadedVoiceDraft.Corrupted.Json,
          LoadedVoiceDraft.Corrupted.DbPathValueInvalid -> {
            saveDraftToDbOrThrow(userId, topicId = topicId, draft = null)
            PreparedVoiceDraft(
                draft = null,
                recoveryNotice =
                    DraftRecoveryNotice.VoiceDraftCorrupted(quarantinedFilePath = null),
            )
          }

          is LoadedVoiceDraft.Corrupted.WaveformUnpack -> {
            recoverFromWaveformUnpackFailure(userId, topicId, loaded)
          }

          is LoadedVoiceDraft.Valid -> {
            reconcileValidVoiceDraft(userId, topicId, loaded.draft)
          }
        }
      }

  /**
   * 仅 DB 里的 waveform5BitBase64 损坏，但文件名还在： 利用 recoverPending 重新扫描 base 音频文件并重建 Waveform，尽量做到无感自愈。
   */
  private suspend fun recoverFromWaveformUnpackFailure(
      userId: UserId,
      topicId: TopicId,
      corrupted: LoadedVoiceDraft.Corrupted.WaveformUnpack,
  ): PreparedVoiceDraft {
    return when (val baseRecover = audioProcessor.recoverPending(corrupted.baseFilePath)) {
      is PendingAudioRecoveryResult.Ready -> {
        val recoveredBase =
            VoiceDraftDetail(
                filePath = corrupted.baseFilePath,
                duration = baseRecover.duration,
                waveform = baseRecover.waveform,
            )
        val pendingPath = corrupted.recordingFilePath
        if (pendingPath == null) {
          // 原来就是 Committed：写回修复后的波形即可，静默自愈
          val committed = VoiceDraft.Committed(recoveredBase)
          saveDraftToDbOrThrow(userId, topicId, committed)
          PreparedVoiceDraft(draft = committed)
        } else {
          // 原来正在 Appending：恢复出 base 后直接复用 Appending 合并流程
          reconcileAppending(
              userId = userId,
              topicId = topicId,
              appending =
                  VoiceDraft.ActiveRecording.Appending(
                      base = recoveredBase,
                      recordingFilePath = pendingPath,
                  ),
          )
        }
      }

      PendingAudioRecoveryResult.Missing,
      is PendingAudioRecoveryResult.Corrupted ->
          handleBaseLostOrCorrupted(
              userId = userId,
              topicId = topicId,
              baseFilePath = corrupted.baseFilePath,
              recordingFilePath = corrupted.recordingFilePath,
          )
    }
  }

  private suspend fun reconcileValidVoiceDraft(
      userId: UserId,
      topicId: TopicId,
      draft: VoiceDraft,
  ): PreparedVoiceDraft =
      when (draft) {
        is VoiceDraft.Committed -> reconcileCommitted(userId, topicId, draft)
        is VoiceDraft.ActiveRecording.Base -> reconcileActiveBase(userId, topicId, draft)
        is VoiceDraft.ActiveRecording.Appending -> reconcileAppending(userId, topicId, draft)
      }

  private suspend fun reconcileCommitted(
      userId: UserId,
      topicId: TopicId,
      committed: VoiceDraft.Committed,
  ): PreparedVoiceDraft {
    return when (audioProcessor.validateCommitted(committed.detail.filePath)) {
      CommittedAudioCheckResult.Valid -> PreparedVoiceDraft(draft = committed)

      CommittedAudioCheckResult.Missing,
      is CommittedAudioCheckResult.Corrupted -> {
        withContext(NonCancellable + Dispatchers.IO) {
          saveDraftToDbOrThrow(userId, topicId, null)
          val quarantined = quarantineBrokenFile(committed.detail.filePath, userId)
          PreparedVoiceDraft(
              draft = null,
              recoveryNotice =
                  DraftRecoveryNotice.VoiceDraftCorrupted(quarantinedFilePath = quarantined),
          )
        }
      }
    }
  }

  private suspend fun reconcileActiveBase(
      userId: UserId,
      topicId: TopicId,
      activeBase: VoiceDraft.ActiveRecording.Base,
  ): PreparedVoiceDraft {
    return when (val recovery = audioProcessor.recoverPending(activeBase.recordingFilePath)) {
      is PendingAudioRecoveryResult.Ready -> {
        val committed =
            VoiceDraft.Committed(
                VoiceDraftDetail(
                    filePath = activeBase.recordingFilePath,
                    duration = recovery.duration,
                    waveform = recovery.waveform,
                ),
            )
        saveDraftToDbOrThrow(userId, topicId, committed)
        PreparedVoiceDraft(draft = committed)
      }

      PendingAudioRecoveryResult.Missing,
      is PendingAudioRecoveryResult.Corrupted -> {
        withContext(NonCancellable + Dispatchers.IO) {
          saveDraftToDbOrThrow(userId, topicId, null)
          val quarantined = quarantineBrokenFile(activeBase.recordingFilePath, userId)
          PreparedVoiceDraft(
              draft = null,
              recoveryNotice =
                  DraftRecoveryNotice.VoiceDraftCorrupted(quarantinedFilePath = quarantined),
          )
        }
      }
    }
  }

  private suspend fun reconcileAppending(
      userId: UserId,
      topicId: TopicId,
      appending: VoiceDraft.ActiveRecording.Appending,
  ): PreparedVoiceDraft {
    val mergedPath =
        draftPathUseCase.newVoiceDraftPath(
            messageTimestamp = Clock.System.now(),
            audioFileExtension = outputAudioFileExtension,
        )

    return when (
        val mergeResult =
            audioProcessor.mergeWithRecovery(
                basePath = appending.base.filePath,
                baseDuration = appending.base.duration,
                baseWaveform = appending.base.waveform,
                pendingPath = appending.recordingFilePath,
                destPath = mergedPath,
            )
    ) {
      is AppendMergeResult.Merged -> {
        val committed =
            VoiceDraft.Committed(
                VoiceDraftDetail(
                    filePath = mergedPath,
                    duration = mergeResult.duration,
                    waveform = mergeResult.waveform,
                ),
            )
        // 先更新 DB 指向新合并的文件，再删除旧源片段，确保崩溃安全
        withContext(Dispatchers.IO + NonCancellable) {
          runSuspendCatching { saveDraftToDbOrThrow(userId, topicId, committed) }
              .onFailure {
                KermitLoggers.usecase.e(it) { "Failed to commit recovered recording" }
                return@withContext PreparedVoiceDraft(
                    draft = VoiceDraft.Committed(appending.base),
                    recoveryNotice = backupUnsavedRecording(mergedPath),
                    persistedDraft = appending,
                )
              }
          cleanupAfterCommit(getFilesToDeleteWhenDiscard(appending))
          PreparedVoiceDraft(draft = committed)
        }
      }

      is AppendMergeResult.PendingUnrecoverableKeepBase,
      AppendMergeResult.OutputPathInvalid,
      AppendMergeResult.IncompatibleFormat -> {
        // 保住原本健康的 base 并升格为 Committed
        val committed = VoiceDraft.Committed(appending.base)
        val quarantinedPending =
            withContext(NonCancellable + Dispatchers.IO) {
              saveDraftToDbOrThrow(userId, topicId, committed)
              quarantineBrokenFile(appending.recordingFilePath, userId)
            }
        PreparedVoiceDraft(
            draft = committed,
            recoveryNotice = DraftRecoveryNotice.AppendingSegmentDiscarded(quarantinedPending),
        )
      }

      is AppendMergeResult.BaseCorrupted ->
          handleBaseLostOrCorrupted(
              userId = userId,
              topicId = topicId,
              baseFilePath = appending.base.filePath,
              recordingFilePath = appending.recordingFilePath,
          )
    }
  }

  /** 当 base 确认丢失或损坏时调用： 若存在合法的 [recordingFilePath]，则将其升格为新的 Committed；否则彻底清理草稿。 */
  private suspend fun handleBaseLostOrCorrupted(
      userId: UserId,
      topicId: TopicId,
      baseFilePath: AppManagedPathModel.Internal,
      recordingFilePath: AppManagedPathModel.Internal?,
  ): PreparedVoiceDraft {
    val pendingRecovery = recordingFilePath?.let { audioProcessor.recoverPending(it) }

    return withContext(NonCancellable) {
      if (recordingFilePath != null && pendingRecovery is PendingAudioRecoveryResult.Ready) {
        val committed =
            VoiceDraft.Committed(
                VoiceDraftDetail(
                    filePath = recordingFilePath,
                    duration = pendingRecovery.duration,
                    waveform = pendingRecovery.waveform,
                ),
            )
        saveDraftToDbOrThrow(userId, topicId, committed)
        val quarantinedBase = quarantineBrokenFile(baseFilePath, userId)
        PreparedVoiceDraft(
            draft = committed,
            recoveryNotice = DraftRecoveryNotice.BaseSegmentLostKeptPending(quarantinedBase),
        )
      } else {
        saveDraftToDbOrThrow(userId, topicId, null)
        val quarantinedBase = quarantineBrokenFile(baseFilePath, userId)
        val quarantinedPending = recordingFilePath?.let { quarantineBrokenFile(it, userId) }
        PreparedVoiceDraft(
            draft = null,
            recoveryNotice =
                DraftRecoveryNotice.VoiceDraftCorrupted(
                    quarantinedFilePath = quarantinedBase ?: quarantinedPending,
                ),
        )
      }
    }
  }

  private suspend fun quarantineBrokenFile(
      brokenPath: AppManagedPathModel.Internal,
      userId: UserId,
  ): AppManagedPathModel.Shared? {
    // currently we keep the same name
    val filename = brokenPath.fullRelativePath.last()
    val quarantinePath = draftPathUseCase.newQuarantinePath(filename)
    val isQuarantined = audioProcessor.quarantineOrDelete(brokenPath, quarantinePath)
    return if (isQuarantined) quarantinePath else null
  }

  companion object {
    /**
     * 1. if it's Base => Null
     * 2. If it's appending, put the base back to committed.
     *
     * Won't delete files.
     *
     * No exception will be thrown.
     *
     * Safe for main-thread.
     */
    fun commitByRollbackOnRecordingFailure(
        draft: VoiceDraft.ActiveRecording,
    ): CommitDraftOnRecordingFailureResult {
      val rollbackDraft =
          when (draft) {
            is VoiceDraft.ActiveRecording.Appending -> VoiceDraft.Committed(draft.base)
            is VoiceDraft.ActiveRecording.Base -> null
          }
      return CommitDraftOnRecordingFailureResult(
          draft = rollbackDraft,
          filesToDelete = listOf(draft.recordingFilePath),
      )
    }

    /** Pure CPU. No Exception */
    fun getFilesToDeleteWhenDiscard(draft: VoiceDraft): List<AppManagedPathModel.Internal> =
        when (draft) {
          is VoiceDraft.ActiveRecording.Appending ->
              listOf(draft.base.filePath, draft.recordingFilePath)
          is VoiceDraft.ActiveRecording.Base -> listOf(draft.recordingFilePath)
          is VoiceDraft.Committed -> listOf(draft.detail.filePath)
        }
  }
}
