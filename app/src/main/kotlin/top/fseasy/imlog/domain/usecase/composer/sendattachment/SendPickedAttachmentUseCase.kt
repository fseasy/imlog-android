package top.fseasy.imlog.domain.usecase.composer.sendattachment

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import timber.log.Timber
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentMetadata
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.repository.BackgroundTaskRunner
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.AttachmentInitialSourcePath
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.CleanupUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.CopyFileAndUpdateDbUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.InitializedAttachmentRecord
import top.fseasy.imlog.domain.usecase.composer.sendattachment.stage.PendingAttachmentInitItem

private const val RESOLVE_METADATA_CONCURRENCY = 4
private const val COPY_TO_CACHE_CONCURRENCY = 2

data class PickedAttachmentInput(
    val path: StoragePathModel.Shared,
    /** 如果明确知道来自某种特定选择器（如仅图片）可传入；传 null 或 GenericFile 会自动嗅探实际类型 */
    val hintMessageType: MessageType.Attachment? = null,
)

data class SendPickedAttachmentsResult(
    val totalRequested: Int,
    val acceptedCount: Int,
)

class SendPickedAttachmentsUseCase(
    private val storageRepository: StorageRepository,
    private val initializeAttachmentMessagesUseCase: InitializeAttachmentMessagesUseCase,
    private val copyFileAndUpdateDbUseCase: CopyFileAndUpdateDbUseCase,
    private val cleanupUseCase: CleanupUseCase,
    private val backgroundTaskRunner: BackgroundTaskRunner,
    private val applicationScope: CoroutineScope,
) {

  /**
   * 挂起到 DB 事务入库完成为止（通常 < 50ms），随后立即返回，避免阻塞 UI； 耗时的 src -> internalCache 拷贝与 Worker 入队在
   * applicationScope 中流水线并发执行。
   */
  suspend operator fun invoke(
      inputs: List<PickedAttachmentInput>,
      userId: UserId,
      topicId: TopicId,
      baseTimestamp: Instant,
  ): SendPickedAttachmentsResult {
    if (inputs.isEmpty()) return SendPickedAttachmentsResult(0, 0)

    // 1. 有界并发解析 Metadata，保留原始下标确保顺序稳定
    val resolvedItems = coroutineScope {
      val semaphore = Semaphore(RESOLVE_METADATA_CONCURRENCY)
      inputs
          .mapIndexed { index, input ->
            async {
              semaphore.withPermit {
                resolveOne(
                    input = input,
                    messageTimestamp = baseTimestamp + (index * 10).milliseconds,
                )
              }
            }
          }
          .awaitAll()
    }
        .filterNotNull()

    if (resolvedItems.isEmpty()) {
      Timber.w("All ${inputs.size} picked attachments failed metadata resolution")
      return SendPickedAttachmentsResult(totalRequested = inputs.size, acceptedCount = 0)
    }

    // 2. 单事务批量入库（Message + TaskState + Topic.lastReadMessageId）
    val initializedRecords =
        try {
          initializeAttachmentMessagesUseCase.insertBatch(
              senderId = userId,
              topicId = topicId,
              items = resolvedItems,
          )
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.e(e, "Failed to batch initialize picked attachment messages")
          return SendPickedAttachmentsResult(totalRequested = inputs.size, acceptedCount = 0)
        }

    // 3. 在 applicationScope 中有界并发拷贝到 internal cache，每成功一个立即入队 Worker
    applicationScope.launch {
      val semaphore = Semaphore(COPY_TO_CACHE_CONCURRENCY)
      coroutineScope {
        initializedRecords
            .map { record ->
              async {
                semaphore.withPermit {
                  copyToCacheAndSchedule(record = record, userId = userId)
                }
              }
            }
            .awaitAll()
      }
    }

    return SendPickedAttachmentsResult(
        totalRequested = inputs.size,
        acceptedCount = initializedRecords.size,
    )
  }

  private suspend fun resolveOne(
      input: PickedAttachmentInput,
      messageTimestamp: Instant,
  ): PendingAttachmentInitItem? {
    val renderType =
        when (val hint = input.hintMessageType) {
          null,
          MessageType.GenericFile,
          -> {
            storageRepository.getMimetypeOrNull(input.path)?.let(::fileMimeTypeToMessageType)
                ?: MessageType.GenericFile
          }
          else -> hint
        }

    val metadata =
        getMetadataOrNullBasedOnMessageType(
            repository = storageRepository,
            path = input.path,
            messageType = renderType,
        )
            ?: run {
              Timber.w("Failed to resolve metadata for ${input.path}, type=$renderType")
              return null
            }

    return PendingAttachmentInitItem(
        sourcePath = AttachmentInitialSourcePath.ExternalPicked(input.path),
        messageTimestamp = messageTimestamp,
        messageType = renderType,
        fileMetadata = metadata,
    )
  }

  private suspend fun copyToCacheAndSchedule(
      record: InitializedAttachmentRecord,
      userId: UserId,
  ) {
    val srcPath = (record.item.sourcePath as? AttachmentInitialSourcePath.ExternalPicked)?.path
    if (srcPath == null) {
      Timber.w(
          "In SendPickedAttachment, src path isn't a valid external-picked value: ${record.item.sourcePath}",
      )
      return
    }
    val result =
        copyFileAndUpdateDbUseCase.copySrcToInternalCache(
            messageId = record.messageId,
            userId = userId,
            srcPath = srcPath,
            messageTimestamp = record.item.messageTimestamp,
            originalDisplayName = record.item.fileMetadata.displayName,
            srcMimeType = record.item.fileMetadata.mimeType,
        )

    when (result) {
      is StageResult.Success -> {
        backgroundTaskRunner.scheduleAttachmentProcessing(record.messageId)
      }
      is StageResult.Failure -> {
        cleanupUseCase.onFailure(
            messageId = record.messageId,
            stage = result.stage,
            errorUserRetryable = result.retryable,
        )
      }
    }
  }
}

private suspend fun getMetadataOrNullBasedOnMessageType(
    repository: StorageRepository,
    path: StoragePathModel,
    messageType: MessageType.Attachment,
): AttachmentMetadata? =
    when (messageType) {
      MessageType.Image -> repository.getImageMetadataOrNull(path)
      MessageType.Video -> repository.getVideoMetadataOrNull(path)
      MessageType.Audio,
      MessageType.Voice,
      -> repository.getAudioMetadataOrNull(path)
      MessageType.GenericFile -> repository.getGenericFileMetadataOrNull(path)
    }
