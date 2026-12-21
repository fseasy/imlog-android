package top.fseasy.imlog.features.home.conversation

import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.Topic
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
import top.fseasy.imlog.domain.port.player.VideoSurfaceSource
import top.fseasy.imlog.domain.usecase.composer.DraftRecoveryNotice
import top.fseasy.imlog.features.home.conversation.composer2.ComposerCoordinator
import top.fseasy.imlog.features.home.conversation.composer2.ComposerSendFailureNotice
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.SimpleComposerUiStateHolder
import top.fseasy.imlog.features.home.conversation.composer2.voice.VoiceRecordingNotice
import kotlin.time.Duration

sealed interface ConversationBasicUiState {
  object Loading : ConversationBasicUiState

  data class Error(val reason: String) : ConversationBasicUiState

  data class Success(
      val topic: Topic,
  ) : ConversationBasicUiState
}

sealed interface ComposerPresentation {
  data class Simple(
      val coordinator: ComposerCoordinator,
      val uiStateHolder: SimpleComposerUiStateHolder,
  ) : ComposerPresentation

  // 未来加第二套 UI 时只在这里扩一个分支：
  // data class Modern(
  //     val coordinator: ComposerCoordinator,
  //     val uiStateHolder: ModernComposerUiStateHolder,
  // ) : ComposerPresentation
}

sealed interface GeneralNotice {
  data object FailedToResolveFile : GeneralNotice

  data class FailedToResolveFileWithName(val displayName: String) : GeneralNotice

  data object AttachmentFileIsProcessing : GeneralNotice
}

sealed interface ConversationUiEvent {
  data class ShowVoiceRecordingNotice(val notice: VoiceRecordingNotice) : ConversationUiEvent

  data class ShowVoiceDraftRecoveryNotice(val notice: DraftRecoveryNotice) : ConversationUiEvent

  data class ShowComposerSendFailureNotice(val notice: ComposerSendFailureNotice) :
      ConversationUiEvent

  data class ShowGeneralNotice(val notice: GeneralNotice) : ConversationUiEvent

  data class OpenFileWithChooser(
      val path: AppManagedPathModel,
      val displayName: String,
      val mimeType: String?,
  ) : ConversationUiEvent

  data object PopBackStack : ConversationUiEvent

  /** When Recorder really started, send this event */
  data object RecordingStartedVibrate : ConversationUiEvent
}

data object EmptyVideoSurfaceSource : VideoSurfaceSource

data class MediaPlaybackUiBridge(
    val activePlaybackState: () -> MediaPlaybackState,
    val activePlayPositionProvider: () -> Duration,
    val getCachedPosition: (MediaPlaybackTarget) -> Duration,
    val onTogglePlay: (MediaPlaybackTarget) -> Unit,
    val onSeek: (MediaPlaybackTarget, Float) -> Unit,
    val onCycleSpeed: (MediaPlaybackTarget) -> Unit,
    val videoSurfaceSource: VideoSurfaceSource = EmptyVideoSurfaceSource,
)

sealed interface ShowFullScreenAction {
  data class ShowImage(val messageId: MessageId) : ShowFullScreenAction

  data class ShowVideo(val messageId: MessageId, val content: MessageContent.Video) :
      ShowFullScreenAction

  data class ShowTextSelection(val messageId: MessageId, val text: String) : ShowFullScreenAction
}

sealed interface ContextMenuAction {
  data class Quote(val messageId: MessageId) : ContextMenuAction

  data class ShowFullScreenTextSelection(val messageId: MessageId, val text: String) :
      ContextMenuAction
}

// We don't limit it to GenericFile
/** displayName must be existed in UI side */
typealias OpenFileAction = (messageId: MessageId, displayName: String, mimeType: String?) -> Unit
