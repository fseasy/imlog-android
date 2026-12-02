@file:UseSerializers(WaveformBase64Serializer::class)

package top.fseasy.imlog.data.commonmain.mapper

import kotlin.time.Duration
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import top.fseasy.imlog.data.commonmain.media.audio.WaveformBase64Serializer
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.domain.model.message.AttachmentMetadata
import top.fseasy.imlog.domain.model.message.AudioMetadata
import top.fseasy.imlog.domain.model.message.GenericFileMetadata
import top.fseasy.imlog.domain.model.message.ImageMetadata
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.message.VideoMetadata

@Serializable
data class AttachmentMetadataDto(
    val displayName: String,
    val fileSize: Long,
    val mimeType: String,
    val width: Int?,
    val height: Int?,
    val duration: Duration?,
    val waveform: Waveform?, // 直接复用 data 层的 WaveformBase64Serializer
)

fun AttachmentMetadata.toDto(): AttachmentMetadataDto =
    when (this) {
      is AudioMetadata ->
          AttachmentMetadataDto(
              displayName = displayName,
              fileSize = fileSize,
              mimeType = mimeType,
              width = null,
              height = null,
              duration = duration,
              waveform = waveform,
          )
      is VideoMetadata ->
          AttachmentMetadataDto(
              displayName = displayName,
              fileSize = fileSize,
              mimeType = mimeType,
              width = width,
              height = height,
              duration = duration,
              waveform = waveform,
          )
      is ImageMetadata ->
          AttachmentMetadataDto(
              displayName = displayName,
              fileSize = fileSize,
              mimeType = mimeType,
              width = width,
              height = height,
              duration = null,
              waveform = null,
          )
      is GenericFileMetadata ->
          AttachmentMetadataDto(
              displayName = displayName,
              fileSize = fileSize,
              mimeType = mimeType,
              width = null,
              height = null,
              duration = null,
              waveform = null,
          )
    }

/** 依赖一个 messageType 来确定 source 类型 */
fun AttachmentMetadataDto.toDomain(attachmentType: MessageType.Attachment): AttachmentMetadata =
    when (attachmentType) {
      MessageType.Voice,
      MessageType.Audio ->
          AudioMetadata(
              displayName = displayName,
              fileSize = fileSize,
              mimeType = mimeType,
              duration = duration ?: Duration.ZERO,
              waveform = waveform ?: Waveform.EMPTY,
          )
      MessageType.Video ->
          VideoMetadata(
              displayName = displayName,
              fileSize = fileSize,
              mimeType = mimeType,
              duration = duration ?: Duration.ZERO,
              width = width ?: 0,
              height = height ?: 0,
              waveform = waveform ?: Waveform.EMPTY,
          )
      MessageType.Image ->
          ImageMetadata(
              displayName = displayName,
              fileSize = fileSize,
              mimeType = mimeType,
              width = width ?: 0,
              height = height ?: 0,
          )
      MessageType.GenericFile ->
          GenericFileMetadata(
              displayName = displayName,
              fileSize = fileSize,
              mimeType = mimeType,
          )
    }
