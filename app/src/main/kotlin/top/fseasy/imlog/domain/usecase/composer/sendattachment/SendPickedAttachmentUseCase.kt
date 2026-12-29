package top.fseasy.imlog.domain.usecase.composer.sendattachment

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.MimeCategory
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentHint
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.PickedAttachmentInput
import top.fseasy.imlog.domain.model.message.SendPickedAttachmentsResult
import top.fseasy.imlog.domain.model.resolveMimeCategory
import top.fseasy.imlog.domain.port.storage.FileMetadataInspector
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.AttachmentInitialSourcePath
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializedAttachmentRecord
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.PendingAttachmentInitItem
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.ScheduleBackgroundTaskUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.StagePickedFileToCacheUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.taskstate.MarkAttachmentTaskFailedUseCase
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private const val RESOLVE_METADATA_CONCURRENCY = 4
private const val COPY_TO_CACHE_CONCURRENCY = 2

class SendPickedAttachmentsUseCase(
    private val metadataInspector: FileMetadataInspector,
    private val initializeAttachmentMessagesUseCase: InitializeAttachmentMessagesUseCase,
    private val stagePickedFileToCacheUseCase: StagePickedFileToCacheUseCase,
    private val markAttachmentTaskFailedUseCase: MarkAttachmentTaskFailedUseCase,
    private val scheduleBackgroundTaskUseCase: ScheduleBackgroundTaskUseCase,
    private val applicationScope: CoroutineScope,
) {

  /**
   * 挂起到 DB 事务入库完成为止（通常 < 50ms），随后立即返回，避免阻塞 UI； 耗时的 src -> internalCache 拷贝与 Worker 入队在
   * applicationScope 中流水线并发执行。
   *
   * @throws kotlinx.coroutines.CancellationException only occurs before inserting to db or after
   *   scheduling done
   */
  suspend operator fun invoke(
      inputs: List<PickedAttachmentInput>,
      quotedMessageId: MessageId?,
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
      KermitLoggers.usecase.w {
        "All ${inputs.size} picked attachments failed metadata resolution"
      }
      return SendPickedAttachmentsResult(totalRequested = inputs.size, acceptedCount = 0)
    }

    // fill the quotedMessageId
    val itemsToInsert =
        if (quotedMessageId == null) {
          resolvedItems
        } else {
          resolvedItems.mapIndexed { index, item ->
            if (index == 0) item.copy(quotedMessageId = quotedMessageId) else item
          }
        }

    currentCoroutineContext().ensureActive()
    // NonCancellable 保护的是从 insertBatch 返回瞬间协程结束的情况——让 applicationScope.launch 总是成功执行
    return withContext(NonCancellable) {
      // 2. 单事务批量入库（Message + TaskState + Topic.lastReadMessageId）
      val initializedRecords = runSuspendCatching {
        initializeAttachmentMessagesUseCase.insertBatch(
            senderId = userId,
            topicId = topicId,
            items = itemsToInsert,
        )
      }
          .onFailure { e ->
            KermitLoggers.usecase.w(e) { "Failed to batch initialize picked attachment messages" }
          }
          .getOrElse {
            return@withContext SendPickedAttachmentsResult(
                totalRequested = inputs.size,
                acceptedCount = 0,
            )
          }

      // 3. 在 applicationScope 中有界并发拷贝到 internal cache，每成功一个立即入队 Worker
      applicationScope.launch {
        val semaphore = Semaphore(COPY_TO_CACHE_CONCURRENCY)
        supervisorScope {
          initializedRecords.forEach { record ->
            launch {
              semaphore.withPermit {
                runSuspendCatching {
                  copyToCacheAndSchedule(record = record, userId = userId)
                }
                    .onFailure { e ->
                      KermitLoggers.usecase.w(e) {
                        "Unexpected error processing attachment ${record.messageId}"
                      }
                    }
              }
            }
          }
        }
      }

      return@withContext SendPickedAttachmentsResult(
          totalRequested = inputs.size,
          acceptedCount = initializedRecords.size,
      )
    }
  }

  /** No exception! */
  private suspend fun resolveOne(
      input: PickedAttachmentInput,
      messageTimestamp: Instant,
  ): PendingAttachmentInitItem? {
    val queriedMetadata =
        metadataInspector.queryIndexMetadataOrNull(input.uriStr)
            ?: run {
              KermitLoggers.usecase.w {
                "Failed to resolve metadata as uri is invalid: ${input.uriStr}"
              }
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
        quotedMessageId = null, // fill it in following step
    )
  }

  private suspend fun copyToCacheAndSchedule(
      record: InitializedAttachmentRecord,
      userId: UserId,
  ) {
    val srcUriStr = (record.item.sourcePath as? AttachmentInitialSourcePath.ExternalPicked)?.uriStr
    if (srcUriStr == null) {
      KermitLoggers.usecase.w {
        "In SendPickedAttachment, src path isn't a valid external-picked value: ${record.item.sourcePath}"
      }
      return
    }

    try {
      stagePickedFileToCacheUseCase(
          messageId = record.messageId,
          userId = userId,
          srcUriStr = srcUriStr,
          messageTimestamp = record.item.messageTimestamp,
          originalDisplayName = record.item.metadataSnapshot.displayName,
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      KermitLoggers.usecase.w(e) {
        "Failed to stage picked file to internal cache for ${record.messageId}"
      }
      markAttachmentTaskFailedUseCase(
          messageId = record.messageId,
          stage = AttachmentProcessingStage.CopyExternalToInternalCache,
          errorUserRetryable = e.isAttachmentStepRetryable(),
      )
      return
    }

    scheduleBackgroundTaskUseCase(record.messageId)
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
