package top.fseasy.imlog.worker

import kotlin.time.Instant
import kotlinx.serialization.Serializable
import top.fseasy.imlog.data.commonmain.mapper.AttachmentMetadataDto
import top.fseasy.imlog.data.commonmain.mapper.StoragePathDto
import top.fseasy.imlog.data.commonmain.mapper.toDomain
import top.fseasy.imlog.data.commonmain.mapper.toDto
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.usecase.composer.sendattachment.FinishSendAttachmentMessagePayload

@Serializable
data class FinishSendAttachmentMessagePayloadDto(
    // -- Message Info
    val messageId: String,
    val userId: String,
    val topicId: String,
    val messageTimestampMs: Long, // 用 EpochMillis 避免 Instant 版本/格式差异，与 DB 一致
    val messageType: String,
    // -- File Info
    val srcPath: StoragePathDto,
    val internalCacheFilename: String,
    val fileMetadata: AttachmentMetadataDto,
)

// ==================== Domain -> DTO ====================

fun FinishSendAttachmentMessagePayload.toDto(): FinishSendAttachmentMessagePayloadDto =
    FinishSendAttachmentMessagePayloadDto(
        messageId = messageId.value,
        userId = userId.value,
        topicId = topicId.value,
        messageTimestampMs = messageTimestamp.toEpochMilliseconds(),
        messageType = messageType.value,
        srcPath = srcPath.toDto(),
        internalCacheFilename = internalCacheFilename,
        fileMetadata = fileMetadata.toDto(),
    )

// ==================== DTO -> Domain  ====================

fun FinishSendAttachmentMessagePayloadDto.toDomain(): FinishSendAttachmentMessagePayload {
  val domainType = MessageType.Attachment.fromValueOrNull(messageType) ?: MessageType.GenericFile
  return FinishSendAttachmentMessagePayload(
      messageId = MessageId(messageId),
      userId = UserId(userId),
      topicId = TopicId(topicId),
      messageTimestamp = Instant.fromEpochMilliseconds(messageTimestampMs),
      messageType = domainType,
      srcPath = srcPath.toDomain(),
      internalCacheFilename = internalCacheFilename,
      fileMetadata = fileMetadata.toDomain(domainType),
  )
}
