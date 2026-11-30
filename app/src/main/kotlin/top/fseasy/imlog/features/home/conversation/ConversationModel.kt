package top.fseasy.imlog.features.home.conversation

import androidx.compose.runtime.Immutable
import kotlin.time.Duration
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.Topic
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.player.MediaPlaybackState
import top.fseasy.imlog.domain.player.MediaPlaybackTarget
import top.fseasy.imlog.domain.player.VideoSurfaceSource
import top.fseasy.imlog.domain.usecase.composer.DraftRecoveryNotice
import top.fseasy.imlog.features.home.conversation.composer2.voice.VoiceRecordingNotice

sealed interface ConversationBasicUiState {
  object Loading : ConversationBasicUiState

  data class Error(val reason: String) : ConversationBasicUiState

  data class Success(
      val topic: Topic,
  ) : ConversationBasicUiState
}

sealed interface GeneralNotice {
  data object FailedToResolveFile : GeneralNotice

  data class FailedToResolveFileWithName(val displayName: String) : GeneralNotice
}

sealed interface ConversationUiEvent {
  data class ShowVoiceRecordingNotice(val notice: VoiceRecordingNotice) : ConversationUiEvent

  data class ShowVoiceDraftRecoveryNotice(val notice: DraftRecoveryNotice) : ConversationUiEvent

  data class ShowGeneralNotice(val notice: GeneralNotice) : ConversationUiEvent

  data class OpenFileWithChooser(val path: StoragePathModel) : ConversationUiEvent
}

data object EmptyVideoSurfaceSource : VideoSurfaceSource

@Immutable
data class MediaPlaybackUiBridge(
    val activePlaybackState: () -> MediaPlaybackState,
    val activePlayPositionProvider: () -> Duration,
    val getCachedPosition: (MediaPlaybackTarget) -> Duration,
    val onTogglePlay: (MediaPlaybackTarget) -> Unit,
    val onSeek: (MediaPlaybackTarget, Float) -> Unit,
    val onCycleSpeed: (MediaPlaybackTarget) -> Unit,
    val videoSurfaceSource: VideoSurfaceSource = EmptyVideoSurfaceSource,
)

@Immutable
data class ShowFullScreenMessageUiModelAction(
    val showImage: (MessageId) -> Unit,
    val showVideo: (MessageId) -> Unit,
    val showTextSelection: (MessageId, text: String) -> Unit,
)
