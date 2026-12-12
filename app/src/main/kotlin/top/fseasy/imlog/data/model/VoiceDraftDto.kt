package top.fseasy.imlog.data.model

import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.Serializable
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.data.commonmain.mapper.AppManagedPathDto
import top.fseasy.imlog.data.commonmain.mapper.toDto
import top.fseasy.imlog.data.commonmain.media.audio.WaveformCodec5Bit
import top.fseasy.imlog.domain.DbDeserializationException
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.LoadedVoiceDraft
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.model.VoiceDraftDetail
import top.fseasy.imlog.domain.policy.pathpolicy.VoiceDraftPathPolicy

@Serializable
data class VoiceDraftDetailDto(
    val filePath: AppManagedPathDto,
    val durationMs: Long,
    val waveform5BitBase64: String, // 持久化用紧凑格式
)

@Serializable
data class VoiceDraftDto(
    val base: VoiceDraftDetailDto?,
    val pendingSegmentFilePath: AppManagedPathDto? = null,
)

fun VoiceDraftDetail.toDto(): VoiceDraftDetailDto {
  val packedBytes = WaveformCodec5Bit.pack(waveform)
  return VoiceDraftDetailDto(
      filePath = filePath.toDto(),
      durationMs = duration.inWholeMilliseconds,
      waveform5BitBase64 = Base64.encode(packedBytes),
  )
}

fun VoiceDraft.toDto() =
    when (this) {
      is VoiceDraft.ActiveRecording.Appending ->
          VoiceDraftDto(base = base.toDto(), pendingSegmentFilePath = recordingFilePath.toDto())
      is VoiceDraft.ActiveRecording.Base ->
          VoiceDraftDto(base = null, pendingSegmentFilePath = recordingFilePath.toDto())
      is VoiceDraft.Committed -> VoiceDraftDto(base = detail.toDto(), pendingSegmentFilePath = null)
    }

/** @throws DbDeserializationException */
fun VoiceDraftDetailDto.toDomain(): VoiceDraftDetail {
  val packedBytes = Base64.decode(waveform5BitBase64)
  val internalPath =
      filePath.toDomainInternalOrNull()
          ?: throw DbDeserializationException(
              "VoiceDraftDetailDto db filePath $filePath isn't internal",
          )
  return VoiceDraftDetail(
      filePath = internalPath,
      duration = durationMs.milliseconds,
      waveform = WaveformCodec5Bit.unpack(packedBytes),
  )
}

/** No exception. */
fun VoiceDraftDto.toLoadedVoiceDraft(
    draftPathUseCase: VoiceDraftPathPolicy,
    userId: UserId,
): LoadedVoiceDraft {
  val recordingInternalFilePath = pendingSegmentFilePath?.let { pathDto ->
    // NOTE: when db path deserialized failed, we don't need to consider base anymore.
    // - In general, it stands for a system level error.
    pathDto.toDomainInternalOrNull() ?: return LoadedVoiceDraft.Corrupted.DbPathValueInvalid
  }
  if (base != null) {
    try {
      val baseDomain = base.toDomain()
      return LoadedVoiceDraft.Valid(buildVoiceDraftWithBase(baseDomain, recordingInternalFilePath))
    } catch (e: DbDeserializationException) {
      KermitLoggers.database.w(e) { "VoiceDraft: deserialize path failed" }
      return LoadedVoiceDraft.Corrupted.DbPathValueInvalid
    } catch (e: Throwable) {
      KermitLoggers.database.w(e) { "VoiceDraft: unpack waveform failed" }
      val baseInternalPath =
          base.filePath.toDomainInternalOrNull()
              ?: return LoadedVoiceDraft.Corrupted.DbPathValueInvalid // should be impossible here
      return LoadedVoiceDraft.Corrupted.WaveformUnpack(
          baseFilePath = baseInternalPath,
          baseDuration = base.durationMs.milliseconds,
          recordingFilePath = recordingInternalFilePath,
      )
    }
  } else {
    return if (recordingInternalFilePath != null) {
      LoadedVoiceDraft.Valid(VoiceDraft.ActiveRecording.Base(recordingInternalFilePath))
    } else {
      LoadedVoiceDraft.None
    }
  }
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
