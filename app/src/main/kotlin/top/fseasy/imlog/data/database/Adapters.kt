package top.fseasy.imlog.data.database

import app.cash.sqldelight.ColumnAdapter
import kotlin.time.Duration.Companion.milliseconds
import timber.log.Timber
import top.fseasy.imlog.data.commonmain.media.audio.WaveformCodec5Bit
import top.fseasy.imlog.data.commonmain.mapper.createAvatarAdapter
import top.fseasy.imlog.data.commonmain.util.defaultJson
import top.fseasy.imlog.data.model.VoiceDraftEntity
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicMemberRole
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.UserPresetAvatar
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
    object : ColumnAdapter<kotlin.time.Instant, Long> {
      override fun decode(databaseValue: Long): kotlin.time.Instant =
          kotlin.time.Instant.fromEpochMilliseconds(databaseValue)

      override fun encode(value: kotlin.time.Instant): Long = value.toEpochMilliseconds()
    }

val durationAdapter =
    object : ColumnAdapter<kotlin.time.Duration, Long> {
      override fun decode(databaseValue: Long): kotlin.time.Duration = databaseValue.milliseconds

      override fun encode(value: kotlin.time.Duration): Long = value.inWholeMilliseconds
    }

val waveformAdapter =
    object : ColumnAdapter<Waveform, ByteArray> {
      override fun decode(databaseValue: ByteArray): Waveform =
          WaveformCodec5Bit.unpack(databaseValue)

      override fun encode(value: Waveform): ByteArray = WaveformCodec5Bit.pack(value)
    }
