package top.fseasy.imlog.features.home.conversation.timeline

import androidx.compose.runtime.Immutable
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import top.fseasy.imlog.ui.model.UserAvatarUiModel

sealed interface QuotedMessageSenderUiModel {
  data object Own : QuotedMessageSenderUiModel

  data class Other(val name: String) : QuotedMessageSenderUiModel
}

fun QuotedMessageSenderUiModel.isOwn() = this is QuotedMessageSenderUiModel.Own

sealed interface MessageSenderUiModel {
  val avatar: UserAvatarUiModel

  data class Own(override val avatar: UserAvatarUiModel) : MessageSenderUiModel

  data class Other(val id: UserId, val name: String, override val avatar: UserAvatarUiModel) :
      MessageSenderUiModel
}

fun MessageSenderUiModel.isOwn() = this is MessageSenderUiModel.Own

// sealed interface QuotedMessageContentUiModel{
//  data class Text(val text: String) : QuotedMessageContentUiModel
//
//  // audio, generic file
//  data class File(val displayFilename: String, @DrawableRes val iconRes: Int) :
//      QuotedMessageContentUiModel
//
//  @Parcelize data class Voice(val duration: Duration) : QuotedMessageContentUiModel
//
//  @Parcelize
//  @TypeParceler<Path?, NioPathParceler>()
//  data class Image(val path: Path?) : QuotedMessageContentUiModel
//
//  @Parcelize
//  @TypeParceler<Path?, NioPathParceler>()
//  data class Video(val path: Path?) : QuotedMessageContentUiModel
// }

sealed interface QuotedMessageUiModel {
  data object Deleted : QuotedMessageUiModel

  data class Matched(
      val messageId: MessageId,
      val sender: QuotedMessageSenderUiModel,
      val content: QuotedMessageContent, // 直接复用 Domain 模型
  ) : QuotedMessageUiModel
}

// @Immutable
// @Parcelize
// sealed interface MessageContentUiModel : Parcelable {
//  @Immutable
//  @Parcelize
//  sealed interface Attachment : MessageContentUiModel {
//    // We parse the stored file Uri lazily, so here just store the file name again.
//    // NOTE: When Rendering message bubble, we don't need the storage Uri at all.
//    //       What's more, get the storage uri will go to SAF system, which is time-consuming.
//    //       so it's a SUSPEND function! We have to change the signature to suspend fun.
//    //       we can do it as .map support the suspend fun. BUT certainly, we don't need it!
//    val storedFilename: String?
//  }
//
//  /** Attachment whose source is Uri */
//  @Immutable
//  @Parcelize
//  sealed interface SourceUriAttachment : Attachment {
//    val sourceTemporaryUri: Uri?
//  }
//
//  @Immutable
//  @Parcelize
//  sealed interface AudioPlaySupported : Attachment {
//    val duration: kotlin.time.Duration
//    val amplitudes: List<Float>
//  }
//
//  @Immutable
//  @Parcelize
//  sealed interface ImageLike : SourceUriAttachment {
//    // 1. from src uri 2. from real thumbnail path 3. illegal state (null)
//    val thumbnailPath: AbsolutePathModel?
//
//    val width: Int
//    val height: Int
//  }
//
//  @Immutable @Parcelize data class Text(val text: String) : MessageContentUiModel
//
//  @Immutable
//  @Parcelize
//  @TypeParceler<AbsolutePathModel?, AbsolutePathModelParceler>()
//  data class Image(
//      override val storedFilename: String?,
//      override val sourceTemporaryUri: Uri?,
//      override val thumbnailPath: AbsolutePathModel?,
//      override val width: Int,
//      override val height: Int,
//  ) : ImageLike
//
//  @Immutable
//  @Parcelize
//  @TypeParceler<AbsolutePathModel?, AbsolutePathModelParceler>()
//  data class Video(
//      override val storedFilename: String?,
//      override val sourceTemporaryUri: Uri?,
//      override val thumbnailPath: AbsolutePathModel?,
//      override val width: Int,
//      override val height: Int,
//      override val duration: Duration,
//      override val amplitudes: List<Float>,
//  ) : ImageLike, AudioPlaySupported
//
//  @Immutable
//  @Parcelize
//  @TypeParceler<Path?, NioPathParceler>
//  data class Voice(
//      override val storedFilename: String?,
//      val cachePath: Path?,
//      override val duration: Duration,
//      override val amplitudes: List<Float>,
//  ) : AudioPlaySupported
//
//  @Immutable
//  @Parcelize
//  data class Audio(
//      override val storedFilename: String?,
//      override val sourceTemporaryUri: Uri?,
//      val displayFilename: String,
//      override val duration: Duration,
//      override val amplitudes: List<Float>,
//      val mimeType: String,
//  ) : AudioPlaySupported, SourceUriAttachment
//
//  @Immutable
//  @Parcelize
//  data class GenericFile(
//      override val storedFilename: String?,
//      override val sourceTemporaryUri: Uri?,
//      val displayFilename: String,
//      val formatedFileSize: String,
//      val mimeType: String,
//      @DrawableRes val iconRes: Int,
//  ) : SourceUriAttachment
// }
//
// val ImageLike.aspectRatio: Float
//  get() = if (height == 0) 1.0f else width.toFloat() / height
//
// @Immutable
// @Parcelize
// @TypeParceler<MessageId, MessageIdParceler>
// data class MessageUiModel<out T : MessageContentUiModel>(
//    val id: MessageId,
//    val sender: MessageSenderUiModel,
//    val quotedMessage: QuotedMessageUiModel? = null,
//    val content: T,
//    val createdAt: kotlin.time.Instant,
//    val formatedCreatedAt: String,
// ) : Parcelable {
//  fun supportAudioPlay() = content is MessageContentUiModel.AudioPlaySupported
// }
//
// typealias AnyMessageUiModel = MessageUiModel<MessageContentUiModel>
//
/// **
// * Very painful point: if sub-field is already narrowed to the specific type, the top data still
// * can't be changed to the narrow type. eg: MessageUiModel<MessageContentUiModel> when
// * MessageContentUiModel -> MessageContentUiModel.Image compiler now
// * - can smart cast content from MessageContentUiModel to MessageContentUiModel.Image
// * - but can't cast MessageUiModel<MessageContentUiModel> to
// *   MessageUiModel<MessageContentUiModel.Image> The unchecked cast is a bit dangerous as human
// will
// *   always typo. BUT I don't want to verbose the code anymore by make a new sealed interface
// type,
// *   or split the model to `meta` and `content` part. Maybe we should do in this way, but I just
// *   don't want to do it.
// */
// @Suppress("UNCHECKED_CAST")
// fun <T : MessageContentUiModel> MessageUiModel<*>.narrow(): MessageUiModel<T> =
//    this as MessageUiModel<T>

@Immutable
data class TimelineMessageUiItem(
    val id: MessageId,
    val sender: MessageSenderUiModel,
    val quotedMessage: QuotedMessageUiModel?,
    val content: MessageContent, // 直接复用 Domain 模型
    val formattedCreatedAt: String,
)
