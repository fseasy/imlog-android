package top.fseasy.imlog.data.commonmain.database

import app.cash.sqldelight.ColumnAdapter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import timber.log.Timber
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.data.commonmain.mapper.createAvatarAdapter
import top.fseasy.imlog.data.commonmain.audio.WaveformCodec5Bit
import top.fseasy.imlog.data.commonmain.util.defaultJson
import top.fseasy.imlog.data.model.VoiceDraftEntity
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicMemberRole
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.UserPresetAvatar
import top.fseasy.imlog.domain.model.message.AttachmentProcessingStage
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType

val userIdAdapter =
    object : ColumnAdapter<UserId, String> {
      override fun decode(databaseValue: String): UserId = UserId(databaseValue)

      override fun encode(value: UserId): String = value.value
    }

val userAvatarModelAdapter = createAvatarAdapter<UserPresetAvatar>()
val topicAvatarModelAdapter = createAvatarAdapter<TopicPresetAvatar>()

val topicIdAdapter =
    object : ColumnAdapter<TopicId, String> {
      override fun decode(databaseValue: String): TopicId = TopicId(databaseValue)

      override fun encode(value: TopicId): String = value.value
    }

val topicMemberRoleAdapter =
    object : ColumnAdapter<TopicMemberRole, String> {
      override fun decode(databaseValue: String) =
          TopicMemberRole.fromValue(databaseValue) ?: TopicMemberRole.default

      override fun encode(value: TopicMemberRole) = value.value
    }

val messageIdAdapter =
    object : ColumnAdapter<MessageId, String> {
      override fun decode(databaseValue: String): MessageId = MessageId(databaseValue)

      override fun encode(value: MessageId): String = value.value
    }

val messageTypeAdapter =
    object : ColumnAdapter<MessageType, String> {
      override fun decode(databaseValue: String): MessageType =
          MessageType.fromValueOrNull(databaseValue)
              ?: run {
                Timber.w(
                    "Invalid message type: $databaseValue, fallback to ${MessageType.defaultType}",
                )
                MessageType.defaultType
              }

      override fun encode(value: MessageType): String = value.value
    }

val voiceDraftEntityAdapter =
    object : ColumnAdapter<Result<VoiceDraftEntity>, String> {

      override fun decode(databaseValue: String) = runCatching {
        defaultJson.decodeFromString<VoiceDraftEntity>(databaseValue)
      }

      override fun encode(value: Result<VoiceDraftEntity>): String =
          value.fold(
              onSuccess = { defaultJson.encodeToString(it) },
              onFailure = { error("Encode must pass the actual value!") },
          )
    }

val uriStrAdapter =
    object : ColumnAdapter<UriStr, String> {
      override fun decode(databaseValue: String): UriStr = UriStr(databaseValue)

      override fun encode(value: UriStr): String = value.value
    }

val intAdapter =
    object : ColumnAdapter<Int, Long> {
      override fun decode(databaseValue: Long): Int = databaseValue.toInt()

      override fun encode(value: Int): Long = value.toLong()
    }

val instantAdapter =
    object : ColumnAdapter<Instant, Long> {
      override fun decode(databaseValue: Long): Instant =
          Instant.fromEpochMilliseconds(databaseValue)

      override fun encode(value: Instant): Long = value.toEpochMilliseconds()
    }

val durationAdapter =
    object : ColumnAdapter<Duration, Long> {
      override fun decode(databaseValue: Long): Duration = databaseValue.milliseconds

      override fun encode(value: Duration): Long = value.inWholeMilliseconds
    }

internal object WaveformAdapter : ColumnAdapter<Waveform, ByteArray> {
  private const val VERSION_5BIT: Byte = 1 // in case future enc/dec upgrade

  override fun encode(value: Waveform): ByteArray {
    val payload = WaveformCodec5Bit.pack(value)
    return byteArrayOf(VERSION_5BIT) + payload
  }

  override fun decode(databaseValue: ByteArray): Waveform {
    if (databaseValue.isEmpty()) return Waveform.Empty
    return when (databaseValue[0]) {
      VERSION_5BIT -> WaveformCodec5Bit.unpack(databaseValue.copyOfRange(1, databaseValue.size))
      else -> Waveform.Empty
    }
  }
}

object AttachmentProcessingStageAdapter : ColumnAdapter<AttachmentProcessingStage, String> {

  override fun encode(value: AttachmentProcessingStage): String =
      when (value) {
        AttachmentProcessingStage.CopyExternalToInternalCache -> "copy_external_to_internal_cache"
        AttachmentProcessingStage.ReviewMetadata -> "review_metadata"
        AttachmentProcessingStage.RemuxAudio -> "remux_audio"
        AttachmentProcessingStage.GenerateThumbnail -> "generate_thumbnail"
        AttachmentProcessingStage.CopyToSharedStorage -> "copy_to_shared_storage"
        AttachmentProcessingStage.Cleanup -> "cleanup"
        AttachmentProcessingStage.PersistState -> "persist_state"
      }

  override fun decode(databaseValue: String): AttachmentProcessingStage =
      when (databaseValue) {
        "copy_external_to_internal_cache" -> AttachmentProcessingStage.CopyExternalToInternalCache
        "review_metadata" -> AttachmentProcessingStage.ReviewMetadata
        "remux_audio" -> AttachmentProcessingStage.RemuxAudio
        "generate_thumbnail" -> AttachmentProcessingStage.GenerateThumbnail
        "copy_to_shared_storage" -> AttachmentProcessingStage.CopyToSharedStorage
        "cleanup" -> AttachmentProcessingStage.Cleanup
        "persist_state" -> AttachmentProcessingStage.PersistState
        else -> {
          // 容错降级：记录告警日志，回退到起始阶段重新校验检查点
          KermitLoggers.database.w {
            "Unknown AttachmentProcessingStage: $databaseValue, fallback to initial stage"
          }
          AttachmentProcessingStage.CopyExternalToInternalCache
        }
      }
}
