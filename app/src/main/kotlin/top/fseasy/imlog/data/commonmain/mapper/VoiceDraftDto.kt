package top.fseasy.imlog.data.commonmain.mapper

import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.data.commonmain.media.audio.WaveformCodec5Bit
import top.fseasy.imlog.data.commonmain.util.dbSerializationJson
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.LoadedVoiceDraft
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.model.VoiceDraftDetail

/**
 * 用于 DB 序列化的格式
 *
 * 1. 用 value class + String,
 *     - 保证读写对等，不需要在 decode 时处理异常
 *     - value class 也保证了 db 里字段的语义
 *
 * 整个序列化逻辑：先将 domain 变为 dto, 在 json encode 成 string，再变为此 value class
 */
@JvmInline value class VoiceDraftJson(val raw: String)

/** 定义一个 dto 类型方便快速做 json 序列化 */
@Serializable
internal data class VoiceDraftDetailDto(
    @SerialName("file_path") val filePath: AppManagedPathDto,
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("waveform_5bit_b64") val waveform5BitBase64: String,
)

@Serializable
internal data class VoiceDraftDto(
    @SerialName("base") val base: VoiceDraftDetailDto? = null,
    @SerialName("pending_segment_file_path") val pendingSegmentFilePath: AppManagedPathDto? = null,
)

// region Domain -> Storage

fun VoiceDraft.toVoiceDraftJson(): VoiceDraftJson =
    VoiceDraftJson(dbSerializationJson.encodeToString(toDto()))

internal fun VoiceDraftDetail.toDto(): VoiceDraftDetailDto {
  val packedBytes = WaveformCodec5Bit.pack(waveform)
  return VoiceDraftDetailDto(
      filePath = filePath.toDto(),
      durationMs = duration.inWholeMilliseconds,
      waveform5BitBase64 = Base64.encode(packedBytes),
  )
}

internal fun VoiceDraft.toDto(): VoiceDraftDto =
    when (this) {
      is VoiceDraft.ActiveRecording.Appending ->
          VoiceDraftDto(base = base.toDto(), pendingSegmentFilePath = recordingFilePath.toDto())
      is VoiceDraft.ActiveRecording.Base ->
          VoiceDraftDto(base = null, pendingSegmentFilePath = recordingFilePath.toDto())
      is VoiceDraft.Committed -> VoiceDraftDto(base = detail.toDto(), pendingSegmentFilePath = null)
    }

// endregion

// region Storage -> Domain

/** No exception. */
fun VoiceDraftJson?.toLoadedVoiceDraft(): LoadedVoiceDraft {
  if (this == null) return LoadedVoiceDraft.None

  val dto =
      try {
        dbSerializationJson.decodeFromString<VoiceDraftDto>(raw)
      } catch (e: Exception) {
        KermitLoggers.database.w(e) { "VoiceDraft: parse JSON failed" }
        return LoadedVoiceDraft.Corrupted.Json
      }

  return dto.toLoadedVoiceDraft()
}

internal fun VoiceDraftDto.toLoadedVoiceDraft(): LoadedVoiceDraft {
  val recordingInternalFilePath = pendingSegmentFilePath?.let { pathDto ->
    // NOTE: when db path deserialized failed, we don't need to consider base anymore.
    // - In general, it stands for a system level error.
    pathDto.toDomainInternalOrNull()
        ?: run {
          KermitLoggers.database.w { "VoiceDraft: deserialize pending path failed: $pathDto" }
          return LoadedVoiceDraft.Corrupted.DbPathValueInvalid
        }
  }

  val baseDto =
      base
          ?: return if (recordingInternalFilePath != null) {
            LoadedVoiceDraft.Valid(VoiceDraft.ActiveRecording.Base(recordingInternalFilePath))
          } else {
            LoadedVoiceDraft.None
          }

  val baseInternalPath =
      baseDto.filePath.toDomainInternalOrNull()
          ?: run {
            KermitLoggers.database.w {
              "VoiceDraft: deserialize base path failed: ${baseDto.filePath}"
            }
            return LoadedVoiceDraft.Corrupted.DbPathValueInvalid
          }

  val waveform =
      try {
        WaveformCodec5Bit.unpack(Base64.decode(baseDto.waveform5BitBase64))
      } catch (e: Exception) {
        KermitLoggers.database.w(e) { "VoiceDraft: unpack waveform failed" }
        return LoadedVoiceDraft.Corrupted.WaveformUnpack(
            baseFilePath = baseInternalPath,
            baseDuration = baseDto.durationMs.milliseconds,
            recordingFilePath = recordingInternalFilePath,
        )
      }

  val baseDetail =
      VoiceDraftDetail(
          filePath = baseInternalPath,
          duration = baseDto.durationMs.milliseconds,
          waveform = waveform,
      )

  return LoadedVoiceDraft.Valid(buildVoiceDraftWithBase(baseDetail, recordingInternalFilePath))
}

private fun buildVoiceDraftWithBase(
    baseDetail: VoiceDraftDetail,
    recordingFilePath: AppManagedPathModel.Internal?,
): VoiceDraft =
    if (recordingFilePath != null) {
      VoiceDraft.ActiveRecording.Appending(
          base = baseDetail,
          recordingFilePath = recordingFilePath,
      )
    } else {
      VoiceDraft.Committed(detail = baseDetail)
    }

// endregion
