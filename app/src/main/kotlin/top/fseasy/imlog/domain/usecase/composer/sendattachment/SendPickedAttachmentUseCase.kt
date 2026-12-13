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
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.StageResult
import top.fseasy.imlog.domain.port.FileMetadataInspector
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.port.StringResId
import top.fseasy.imlog.domain.repository.BackgroundTaskRunner
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.AttachmentInitialSourcePath
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializedAttachmentRecord
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.PendingAttachmentInitItem
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.StagePickedFileToCacheUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.taskstate.MarkAttachmentTaskFailedUseCase

private const val RESOLVE_METADATA_CONCURRENCY = 4
private const val COPY_TO_CACHE_CONCURRENCY = 2

data class PickedAttachmentInput(
    val uriStr: UriStr,
    /** 如果明确知道来自某种特定选择器（如仅图片）可传入；传 null 或 GenericFile 会自动嗅探实际类型 */
    val hintMessageType: MessageType.Attachment? = null,
)

data class SendPickedAttachmentsResult(
    val totalRequested: Int,
    val acceptedCount: Int,
)

class SendPickedAttachmentsUseCase(
    private val metadataInspector: FileMetadataInspector,
    private val initializeAttachmentMessagesUseCase: InitializeAttachmentMessagesUseCase,
    private val stagePickedFileToCacheUseCase: StagePickedFileToCacheUseCase,
    private val markAttachmentTaskFailedUseCase: MarkAttachmentTaskFailedUseCase,
    private val backgroundTaskRunner: BackgroundTaskRunner,
    private val resourceProvider: ResourceProvider,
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

    val finalMessageType =
        when (val hint = input.hintMessageType) {
          null,
          MessageType.GenericFile -> queriedMetadata.mimeType.mimeTypeToMessageType()
          else -> hint
        }

    val resolvedDisplayName =
        queriedMetadata.displayName?.takeIf(String::isNotBlank)
            ?: buildFallbackDisplayName(
                type = finalMessageType,
                mimeType = queriedMetadata.mimeType,
            )

    return PendingAttachmentInitItem(
        sourcePath = AttachmentInitialSourcePath.ExternalPicked(input.uriStr),
        messageTimestamp = messageTimestamp,
        messageType = finalMessageType,
        metadataSnapshot =
            AttachmentMetadataSnapshot(
                displayName = resolvedDisplayName,
                fileSize = queriedMetadata.fileSize,
                mimeType = queriedMetadata.mimeType,
                width = queriedMetadata.width,
                height = queriedMetadata.height,
                duration = queriedMetadata.duration,
            ),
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

  private fun buildFallbackDisplayName(
      type: MessageType.Attachment,
      mimeType: String?,
  ): String {
    val baseNameRes =
        when (type) {
          MessageType.Image -> StringResId.DefaultImageFilename
          MessageType.Video -> StringResId.DefaultVideoFilename
          MessageType.Audio,
          MessageType.Voice -> StringResId.DefaultAudioFilename
          MessageType.GenericFile -> StringResId.DefaultGenericFilename
        }
    val baseName = resourceProvider.getString(baseNameRes)
    val ext = mimeType.mimeTypeToExtensionOrNull()
    return if (ext != null) "$baseName.$ext" else baseName
  }
}

/** Helper function to map mimetype to MessageType. Mainly for GenericFile */
fun String?.mimeTypeToMessageType(): MessageType.Attachment =
    if (this == null) MessageType.GenericFile
    else if (startsWith("video")) MessageType.Video
    else if (startsWith("audio")) MessageType.Audio
    else if (startsWith("image")) MessageType.Image else MessageType.GenericFile

/** 纯 KMP 常见 MIME -> 扩展名映射（不依赖 Android MimeTypeMap） */
fun String?.mimeTypeToExtensionOrNull(): String? {
  val normalized = this?.substringBefore(';')?.trim()?.lowercase() ?: return null
  return when (normalized) {
    "image/jpeg",
    "image/jpg" -> "jpg"
    "image/png" -> "png"
    "image/webp" -> "webp"
    "image/gif" -> "gif"
    "image/heic" -> "heic"
    "image/heif" -> "heif"
    "image/avif" -> "avif"
    "image/bmp" -> "bmp"
    "video/mp4" -> "mp4"
    "video/webm" -> "webm"
    "video/x-matroska" -> "mkv"
    "video/3gpp" -> "3gp"
    "video/quicktime" -> "mov"
    "audio/mp4",
    "audio/mp4a-latm" -> "m4a"
    "audio/aac" -> "aac"
    "audio/mpeg" -> "mp3"
    "audio/wav",
    "audio/x-wav" -> "wav"
    "audio/flac" -> "flac"
    "audio/ogg" -> "ogg"
    "application/pdf" -> "pdf"
    "application/zip" -> "zip"
    "text/plain" -> "txt"
    else -> null
  }
}
