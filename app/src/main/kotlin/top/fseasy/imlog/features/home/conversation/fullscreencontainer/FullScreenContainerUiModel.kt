package top.fseasy.imlog.features.home.conversation.fullscreencontainer

import androidx.compose.runtime.Immutable
import kotlin.time.Duration
import kotlinx.serialization.Serializable
import top.fseasy.imlog.data.commonmain.media.audio.WaveformBase64Serializer
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.model.message.MessageId

/**
 * For Full Screen show. It'll be stored in UI side to support
 * [androidx.compose.runtime.saveable.rememberSerializable], so must define a Serializable
 */
@Immutable
@Serializable
sealed interface FullScreenContainerUiModel {
  val id: MessageId

  @Immutable
  @Serializable
  data class ImageShow(
      override val id: MessageId,
  ) : FullScreenContainerUiModel

  @Immutable
  @Serializable
  data class VideoShow(
      override val id: MessageId,
      val totalDuration: Duration?,
      @Serializable(with = WaveformBase64Serializer::class) val waveform: Waveform?,
  ) : FullScreenContainerUiModel

  @Immutable
  @Serializable
  data class TextSelection(
      override val id: MessageId,
      val text: String,
  ) : FullScreenContainerUiModel
}
