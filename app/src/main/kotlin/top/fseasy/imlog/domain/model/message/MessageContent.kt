package top.fseasy.imlog.domain.model.message

import kotlin.time.Duration
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.domain.model.StoragePathModel

sealed interface MessageContent {

  /**
   * NOTE:
   *
   * 1.现在供 UI 渲染的 thumbnailPath，是通用的 StoragePathModel. 通过注册到 Coil 的 Fetcher，它可以直接找到对应的路径， 无需在
   * viewModel 层面再去解析。
   *
   * 2. 为什么要在 db 层面就解析出 thumbnail path, 而不是延迟到 UI 渲染的时刻？
   *     1. UI 渲染（coil fetch） 是一次性的，当 thumbnail 一开始是空时，它就永远是空了；而 db 是 flow，更新后 ui 层可以立刻更新
   *     2. UI 渲染再去查 DB，相当于是并发查 DB，开销远大于批量查询
   */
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
      val displayFilename: LoadedDisplayName,
      val mimeType: String,
      override val duration: Duration,
      override val waveform: Waveform,
  ) : Playable

  data class GenericFile(
      val displayFilename: LoadedDisplayName,
      val mimeType: String,
      val fileByteSize: Long,
  ) : MessageContent
}

fun MessageContent.WithThumbnail.aspectRatio() =
    if (width > 0 && height > 0) width.toFloat() / height else 1f

