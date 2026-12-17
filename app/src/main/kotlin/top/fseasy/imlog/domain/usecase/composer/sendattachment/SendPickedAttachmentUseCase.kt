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
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.MimeCategory
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentHint
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.PickedAttachmentInput
import top.fseasy.imlog.domain.model.message.SendPickedAttachmentsResult
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.model.resolveMimeCategory
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector
import top.fseasy.imlog.domain.port.BackgroundTaskRunner
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.AttachmentInitialSourcePath
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializedAttachmentRecord
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.PendingAttachmentInitItem
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.StagePickedFileToCacheUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.taskstate.MarkAttachmentTaskFailedUseCase

private const val RESOLVE_METADATA_CONCURRENCY = 4
private const val COPY_TO_CACHE_CONCURRENCY = 2

class SendPickedAttachmentsUseCase(
    private val metadataInspector: FileMetadataInspector,
    private val initializeAttachmentMessagesUseCase: InitializeAttachmentMessagesUseCase,
    private val stagePickedFileToCacheUseCase: StagePickedFileToCacheUseCase,
    private val markAttachmentTaskFailedUseCase: MarkAttachmentTaskFailedUseCase,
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
    val queriedMetadata =
        metadataInspector.queryIndexMetadataOrNull(input.uriStr)
            ?: run {
              Timber.w("Failed to resolve metadata as uri is invalid: ${input.uriStr}")
              return null
            }

    val exactMessageType =
        resolveExtractMessageType(
            hintMessageType = input.hintMessageType,
            mimeType = queriedMetadata.mimeType,
        )

    return PendingAttachmentInitItem(
        sourcePath = AttachmentInitialSourcePath.ExternalPicked(input.uriStr),
        messageTimestamp = messageTimestamp,
        messageType = exactMessageType,
        metadataSnapshot = queriedMetadata,
    )
  }

  private suspend fun copyToCacheAndSchedule(
      record: InitializedAttachmentRecord,
      userId: UserId,
  ) {
    val srcUriStr = (record.item.sourcePath as? AttachmentInitialSourcePath.ExternalPicked)?.uriStr
    if (srcUriStr == null) {
      Timber.w(
          "In SendPickedAttachment, src path isn't a valid external-picked value: ${record.item.sourcePath}",
      )
      return
    }
    val result =
        stagePickedFileToCacheUseCase(
            messageId = record.messageId,
            userId = userId,
            srcUriStr = srcUriStr,
            messageTimestamp = record.item.messageTimestamp,
            originalDisplayName = record.item.metadataSnapshot.displayName,
        )

    when (result) {
      is StageResult.Success -> {
        backgroundTaskRunner.scheduleAttachmentProcessing(record.messageId)
      }
      is StageResult.Failure -> {
        markAttachmentTaskFailedUseCase(
            messageId = record.messageId,
            stage = result.stage,
            errorUserRetryable = result.retryable,
        )
      }
    }
  }
}

/** Helper function to map mimetype to MessageType. Mainly for GenericFile */
private fun resolveExtractMessageType(
    hintMessageType: AttachmentHint,
    mimeType: String?,
): MessageType.Attachment =
    when (hintMessageType) {
      is AttachmentHint.Exact -> hintMessageType.type
      AttachmentHint.AutoDetect -> {
        val mimeCategory = resolveMimeCategory(mimeType)
        when (mimeCategory) {
          MimeCategory.IMAGE -> MessageType.Image
          MimeCategory.VIDEO -> MessageType.Video
          MimeCategory.AUDIO -> MessageType.Audio
          else -> MessageType.GenericFile
        }
      }
      AttachmentHint.VisualMedia -> {
        when (val mimeCategory = resolveMimeCategory(mimeType)) {
          MimeCategory.IMAGE -> MessageType.Image
          MimeCategory.VIDEO -> MessageType.Video
          else -> {
            KermitLoggers.usecase.w {
              "AttachmentHint VisualMedia while mime=$mimeType,category=$mimeCategory"
            }
            MessageType.GenericFile
          }
        }
      }
    }
