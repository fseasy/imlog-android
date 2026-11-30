package top.fseasy.imlog.features.home.conversation.fullscreencontainer

import android.os.Parcelable
import androidx.compose.runtime.Immutable
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.TypeParceler
import top.fseasy.imlog.data.mapper.MessageIdParceler
import top.fseasy.imlog.domain.model.message.MessageId

/** For Full Screen show. */
@Immutable
@Parcelize
@TypeParceler<MessageId, MessageIdParceler>
sealed interface FullScreenContainerUiModel : Parcelable {
  val id: MessageId

  @Immutable
  @Parcelize
  @TypeParceler<MessageId, MessageIdParceler>
  data class ImageShow(
      override val id: MessageId,
  ) : FullScreenContainerUiModel

  @Immutable
  @Parcelize
  @TypeParceler<MessageId, MessageIdParceler>
  data class VideoShow(
      override val id: MessageId,
  ) : FullScreenContainerUiModel

  @Immutable
  @Parcelize
  @TypeParceler<MessageId, MessageIdParceler>
  data class TextSelection(
      override val id: MessageId,
      val text: String,
  ) : FullScreenContainerUiModel
}
