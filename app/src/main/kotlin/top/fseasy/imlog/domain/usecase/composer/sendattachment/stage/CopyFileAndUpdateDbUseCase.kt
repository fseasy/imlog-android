package top.fseasy.imlog.domain.usecase.composer.sendattachment.stage

import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import top.fseasy.imlog.domain.model.FileCopyResult
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.usecase.pathpolicy.StoragePathPolicy

class CopyFileAndUpdateDbUseCase(
  private val storagePathPolicy: StoragePathPolicy,
  private val attachmentPathPolicy: AttachmentPathPolicy,
  private val storageRepository: StorageRepository,
  private val messageRepository: MessageRepository,
) {

  /** 阶段 A（仅 Picked 外部文件调用）：把 srcPath 拷贝进 internal cache 并落库 */
  suspend fun copySrcToInternalCache(
      messageId: MessageId,
      userId: UserId,
      srcPath: StoragePathModel.Shared,
      messageTimestamp: Instant,
      originalDisplayName: String,
      srcMimeType: String?,
  ): StageResult {
    val cacheFilename =
        attachmentPathPolicy.generateInternalFilename(messageTimestamp, originalDisplayName)
    val cachePath = attachmentPathPolicy.generateInternalCachePath(userId, cacheFilename)

    val copyResult =
        storageRepository.copyFile(
            srcPath = srcPath,
            targetPath = cachePath,
            srcMimeType = srcMimeType,
        )
    if (copyResult is FileCopyResult.Error) {
      return StageResult.Failure(
          stage = AttachmentProcessingStage.CopySrcToCache,
          retryable = isSrcToInternalCopyErrorRetriable(copyResult),
      )
    }
    when (copyResult) {
      is FileCopyResult.Success -> TODO()
    }

    val isSetSuccess =
        try {
          messageRepository.setAttachmentProcessingInternalCachePath(
              messageId = messageId,
              cachePath = cachePath,
          )
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.w(e, "Save internal cache path failed for $messageId")
          return StageResult.Failure(
              stage = AttachmentProcessingStage.PersistState,
              retryable = true,
              cause = e,
          )
        }

    return if (isSetSuccess) {
      StageResult.Success
    } else {
      StageResult.Failure(
          stage = AttachmentProcessingStage.PersistState,
          retryable = false,
      )
    }
  }

  /** 阶段 B（后台 Worker 调用）：把 internal cache 拷贝进共享存储，回读真实文件名并落库 */
  suspend fun copyInternalToSharedStorage(
      messageId: MessageId,
      userId: UserId,
      topicId: TopicId,
      messageTimestamp: Instant,
      originalDisplayName: String,
      internalCachePath: StoragePathModel.Internal,
      mimeType: String,
  ): StageResult {
    val requestedFilename =
        storagePathPolicy.buildUserFriendlyTimestampedFilename(
            messageTimestamp,
            originalFilename = originalDisplayName,
        )
    val targetStoragePath =
        storagePathPolicy.buildMessageRawFileStoragePath(
            userId = userId,
            topicId = topicId,
            timestamp = messageTimestamp,
            filename = requestedFilename,
        )

    val result =
        storageRepository.copyFile(
            srcPath = internalCachePath,
            targetPath = targetStoragePath,
            srcMimeType = mimeType,
        )
    if (result is FileCopyResult.Error) {
      return StageResult.Failure(
          stage = AttachmentProcessingStage.CopyToSharedStorage,
          retryable = isInternalToSharedStorageCopyErrorRetriable(result),
      )
    }

    // 关键：优先以 StorageRepository 回读到的真实文件名落库，防止 SAF 改名导致重启后找不到
    val actualFilename = (result as? FileCopyResult.Success)?.actualFilename ?: requestedFilename

    val isSetSuccess =
        try {
          messageRepository.setAttachmentMessageRawFilename(
              filename = actualFilename,
              messageId = messageId,
          )
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.w(e, "Save raw filename failed for $messageId")
          return StageResult.Failure(
              stage = AttachmentProcessingStage.PersistState,
              retryable = true,
              cause = e,
          )
        }

    return if (isSetSuccess) {
      StageResult.Success
    } else {
      StageResult.Failure(
          stage = AttachmentProcessingStage.PersistState,
          retryable = false,
      )
    }
  }
}

fun isSrcToInternalCopyErrorRetriable(error: FileCopyResult.Error): Boolean =
    when (error) {
      is FileCopyResult.Error.CopyIOError,
      is FileCopyResult.Error.CopyUnexpected,
      is FileCopyResult.Error.TgtNotFound,
      is FileCopyResult.Error.TgtOpenUnexpected,
      is FileCopyResult.Error.TgtPermissionDenied,
      -> true
      is FileCopyResult.Error.SrcNotFound,
      is FileCopyResult.Error.SrcOpenUnexpected,
      is FileCopyResult.Error.SrcPermissionDenied,
      -> false
    }

fun isInternalToSharedStorageCopyErrorRetriable(error: FileCopyResult.Error): Boolean =
    when (error) {
      is FileCopyResult.Error.CopyIOError,
      is FileCopyResult.Error.CopyUnexpected,
      -> true
      is FileCopyResult.Error.TgtOpenUnexpected,
      is FileCopyResult.Error.TgtNotFound,
      is FileCopyResult.Error.TgtPermissionDenied,
      is FileCopyResult.Error.SrcNotFound,
      is FileCopyResult.Error.SrcOpenUnexpected,
      is FileCopyResult.Error.SrcPermissionDenied,
      -> false
    }
