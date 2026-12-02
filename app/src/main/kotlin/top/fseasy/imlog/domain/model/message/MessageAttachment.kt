package top.fseasy.imlog.domain.model.message

import kotlin.time.Duration
import top.fseasy.imlog.domain.media.audio.Waveform

/** Used for DTO -> Domain */
enum class MessageAttachmentType {
  Image,
  Video,
  Audio,
  GenericFile,
}

fun MessageType.toMessageAttachmentType() =
    when (this) {
      MessageType.Text -> null
      MessageType.Image -> MessageAttachmentType.Image
      MessageType.Video -> MessageAttachmentType.Video
      // Voice/Audio share the same AttachmentType.
      MessageType.Voice,
      MessageType.Audio -> MessageAttachmentType.Audio
      MessageType.GenericFile -> MessageAttachmentType.GenericFile
    }

sealed interface AttachmentMetadata {
  val displayName: String
  val fileSize: Long
  val mimeType: String
}

data class AudioMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
    val duration: Duration,
    val waveform: Waveform,
) : AttachmentMetadata

data class VideoMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
    val duration: Duration,
    val width: Int,
    val height: Int,
    val waveform: Waveform,
) : AttachmentMetadata

data class ImageMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
    val width: Int,
    val height: Int,
) : AttachmentMetadata

data class GenericFileMetadata(
    override val displayName: String,
    override val fileSize: Long,
    override val mimeType: String,
) : AttachmentMetadata

sealed interface MessageProcessingErrorStage {
  val value: String
}

// =============
// DEFINE Error Stage mapper for each message type
// - Why almost duplicated?
//   - To make the whole stages more clear for each type.
// ==============

enum class AudioMessageProcessingErrorStage(override val value: String) :
    MessageProcessingErrorStage {
  CopySrcToInternalCache(value = "copy_src2internal_cache"),
  SetInternalFilenameToDb(value = "set_internal_filename2db"),
  CopyToSharedStorage("copy2shared_storage"),
  SetRawFilenameToDb("set_raw_filename2db"),
  DeleteInternalFileCache("delete_internal_file_cache"),
  DeleteTaskStateFromDb("delete_task_state_from_db"),
  IllegalState("illegal_state") // e.g: update message/task_state table with 0 row affected
  ;

  companion object {
    private val valueMap = entries.associateBy(AudioMessageProcessingErrorStage::value)

    fun fromValue(value: String) = valueMap[value]
  }
}

fun String?.toAudioMessageProcessingErrorStage(): AudioMessageProcessingErrorStage? =
    this?.let { AudioMessageProcessingErrorStage.fromValue(it) }

enum class VoiceMessageProcessingErrorStage(override val value: String) :
    MessageProcessingErrorStage {
  CopyToSharedStorage("copy2shared_storage"),
  SetRawFilenameToDb("set_raw_filename2db"),
  DeleteInternalFileCache("delete_internal_file_cache"),
  DeleteTaskStateFromDb("delete_task_state_from_db"),
  IllegalState("illegal_state") // e.g: update message/task_state table with 0 row affected
  ;

  companion object {
    private val valueMap = entries.associateBy(VoiceMessageProcessingErrorStage::value)

    fun fromValue(value: String) = valueMap[value]
  }
}

fun String?.toVoiceMessageProcessingErrorStage(): VoiceMessageProcessingErrorStage? =
    this?.let { VoiceMessageProcessingErrorStage.fromValue(it) }

enum class ImageMessageProcessingErrorStage(override val value: String) :
    MessageProcessingErrorStage {
  CopySrcToInternalCache(value = "copy_src2internal_cache"),
  SetInternalFilenameToDb(value = "set_internal_filename2db"),
  CopyToSharedStorage("copy2shared_storage"),
  SetRawFilenameToDb("set_raw_filename2db"),
  GenerateThumbnail("generate_thumbnail"),
  SaveThumbnailFile("save_thumbnail_file"),
  SetThumbnailFilenameToDb("set_thumbnail_filename2db"),
  DeleteInternalFileCache("delete_internal_file_cache"),
  DeleteTaskStateFromDb("delete_task_state_from_db"),
  IllegalState("illegal_state") // e.g: update message/task_state table with 0 row affected
  ;

  companion object {
    private val valueMap = entries.associateBy(ImageMessageProcessingErrorStage::value)

    fun fromValue(value: String) = valueMap[value]
  }
}

fun String?.toImageMessageProcessingErrorStage(): ImageMessageProcessingErrorStage? =
    this?.let { ImageMessageProcessingErrorStage.fromValue(it) }

enum class VideoMessageProcessingErrorStage(override val value: String) :
    MessageProcessingErrorStage {
  CopySrcToInternalCache(value = "copy_src2internal_cache"),
  SetInternalFilenameToDb(value = "set_internal_filename2db"),
  CopyToSharedStorage("copy2shared_storage"),
  SetRawFilenameToDb("set_raw_filename2db"),
  GenerateThumbnail("generate_thumbnail"),
  SaveThumbnailFile("save_thumbnail_file"),
  SetThumbnailFilenameToDb("set_thumbnail_filename2db"),
  DeleteInternalFileCache("delete_internal_file_cache"),
  DeleteTaskStateFromDb("delete_task_state_from_db"),
  IllegalState("illegal_state") // e.g: update message/task_state table with 0 row affected
  ;

  companion object {
    private val valueMap = entries.associateBy(VideoMessageProcessingErrorStage::value)

    fun fromValue(value: String) = valueMap[value]
  }
}

fun String?.toVideoMessageProcessingErrorStage(): VideoMessageProcessingErrorStage? =
    this?.let { VideoMessageProcessingErrorStage.fromValue(it) }

enum class GenericFileMessageProcessingErrorStage(override val value: String) :
    MessageProcessingErrorStage {
  CopySrcToInternalCache(value = "copy_src2internal_cache"),
  SetInternalFilenameToDb(value = "set_internal_filename2db"),
  CopyToSharedStorage("copy2shared_storage"),
  SetRawFilenameToDb("set_raw_filename2db"),
  GenerateThumbnail("generate_thumbnail"),
  SaveThumbnailFile("save_thumbnail_file"),
  SetThumbnailFilenameToDb("set_thumbnail_filename2db"),
  DeleteInternalFileCache("delete_internal_file_cache"),
  DeleteTaskStateFromDb("delete_task_state_from_db"),
  IllegalState("illegal_state") // e.g: update message/task_state table with 0 row affected
  ;

  companion object {
    private val valueMap = entries.associateBy(GenericFileMessageProcessingErrorStage::value)

    fun fromValue(value: String) = valueMap[value]
  }
}

fun String?.toGenericFileMessageProcessingErrorStage(): GenericFileMessageProcessingErrorStage? =
    this?.let { GenericFileMessageProcessingErrorStage.fromValue(it) }
