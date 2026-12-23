package top.fseasy.imlog.domain.model.message

import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.port.audio.Waveform
import kotlin.time.Duration

sealed interface MessageContent {
  val type: MessageType // 用来和 MessageType 内部的继承关系绑定，防止那边改了这边忘了；不增加内存消耗

  /**
   * NOTE:
   *
   * 1.现在供 UI 渲染的 thumbnailPath，是通用的 StoragePathModel. 通过注册到 Coil 的 Fetcher，它可以直接找到对应的路径， 无需在
   * viewModel 层面再去解析。
   *
   * 2. 为什么要在 db 层面就解析出 thumbnail path, 而不是延迟到 UI 渲染的时刻？
   *     1. UI 渲染（coil fetch） 是一次性的，当 thumbnail 一开始是空时，它就永远是空了；而 db 是 flow，更新后 ui 层可以立刻更新
   *     2. UI 渲染再去查 DB，相当于是并发查 DB，开销远大于批量查询
   *
   * 3. 除了 displayName, 所有的 metadata 都是 nullable —— 和 db 对齐，让 ui 层去决定渲染逻辑，而不要在中间层拦截！
   */
  sealed interface WithDimension : MessageContent {
    override val type: MessageType.WithDimension
    /**
     * It can be null in following condition:
     * 1. thumbnail generate failed
     * 2. video doesn't use source uri as thumbnail path fallback
     *
     * Keep it be null and do fallback in UI component
     */
    val thumbnailPath: AppUniformPathModel?
    val width: Int? // nullable, so UI can decide their own strategy
    val height: Int?
  }

  sealed interface WithCaption : MessageContent {
    val caption: String?
  }

  sealed interface Playable : MessageContent {
    override val type: MessageType.Playable
    val duration: Duration?
    val waveform: Waveform?

    /** 这里只存 Timeline 需要显示的内容——不会显示全部，全部在 detail/expand 页面才展示，那时直接查库 */
    val asrPreview: String?
  }

  data class Text(val text: String) : MessageContent {
    override val type: MessageType.Text
      get() = MessageType.Text
  }

  data class Image(
      override val thumbnailPath: AppUniformPathModel?,
      override val width: Int?,
      override val height: Int?,
      override val caption: String? = null,
  ) : WithDimension, WithCaption {
    override val type: MessageType.Image
      get() = MessageType.Image
  }

  data class Video(
      override val thumbnailPath: AppUniformPathModel?,
      override val width: Int?,
      override val height: Int?,
      override val duration: Duration?,
      override val waveform: Waveform?,
      override val caption: String? = null,
      override val asrPreview: String? = null,
  ) : WithDimension, Playable, WithCaption {
    override val type: MessageType.Video
      get() = MessageType.Video
  }

  data class Voice(
      override val duration: Duration?,
      override val waveform: Waveform?,
      override val caption: String? = null,
      override val asrPreview: String? = null,
  ) : Playable, WithCaption {
    override val type: MessageType.Voice
      get() = MessageType.Voice
  }

  data class Audio(
      val displayFilename: LoadedDisplayName,
      val mimeType: String?,
      override val duration: Duration?,
      override val waveform: Waveform?,
      override val caption: String? = null,
      override val asrPreview: String? = null,
  ) : Playable, WithCaption {
    override val type: MessageType.Audio
      get() = MessageType.Audio
  }

  data class GenericFile(
      val displayFilename: LoadedDisplayName,
      val mimeType: String?,
      val fileByteSize: Long?,
      override val caption: String? = null,
  ) : WithCaption {
    override val type: MessageType.GenericFile
      get() = MessageType.GenericFile
  }
}

fun MessageContent.WithDimension.aspectRatioOrNull(): Float? {
  val w = width ?: return null
  val h = height ?: return null
  if (w <= 0 || h <= 0) return null
  return w.toFloat() / h
}
