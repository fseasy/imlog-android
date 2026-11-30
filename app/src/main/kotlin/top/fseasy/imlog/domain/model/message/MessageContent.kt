package top.fseasy.imlog.domain.model.message

import kotlin.time.Duration
import top.fseasy.imlog.domain.audio.Waveform
import top.fseasy.imlog.domain.model.StoragePathModel

sealed interface MessageContent {
  sealed interface WithThumbnail : MessageContent {
    /**
     * It can be null in following condition:
     * 1. thumbnail generate failed
     * 2. video doesn't use source uri as thumbnail path fallback
     *
     * Keep it be null and do fallback in UI component
     */
    val thumbnailPath: StoragePathModel?
    val width: Int
    val height: Int
  }

  sealed interface Playable : MessageContent {
    val duration: Duration
    val waveform: Waveform
  }

  data class Text(val text: String) : MessageContent

  data class Image(
      override val thumbnailPath: StoragePathModel?,
      override val width: Int,
      override val height: Int,
  ) : WithThumbnail

  data class Video(
      override val thumbnailPath: StoragePathModel?,
      override val width: Int,
      override val height: Int,
      override val duration: Duration,
      override val waveform: Waveform,
  ) : WithThumbnail, Playable

  data class Voice(
      override val duration: Duration,
      override val waveform: Waveform,
  ) : Playable

  data class Audio(
      val displayFilename: String,
      val mimeType: String,
      override val duration: Duration,
      override val waveform: Waveform,
  ) : Playable

  data class GenericFile(
      val displayFilename: String,
      val mimeType: String,
      val fileByteSize: Long,
  ) : MessageContent
}
