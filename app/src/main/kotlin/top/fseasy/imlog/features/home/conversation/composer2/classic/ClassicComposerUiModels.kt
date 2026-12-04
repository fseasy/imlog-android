package top.fseasy.imlog.features.home.conversation.composer2.classic

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import kotlin.time.Duration
import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.domain.model.ScreenOrientation
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageUiModel

/** 真正决定 Dock 顶部浮层展示什么内容的唯一状态 */
@Immutable
sealed interface ComposerDockContent {
  data class InputBar(
      val isHoldToRecordMode: Boolean = false,
      val hasText: Boolean = false,
  ) : ComposerDockContent

  data class VoiceNote(
      val voiceNoteState: VoiceNoteUiState,
  ) : ComposerDockContent
}

@Immutable
sealed interface VoiceNoteUiState {
  data class Recording(
      val baseWaveform: Waveform? = null,
  ) : VoiceNoteUiState

  data class Paused(
      val waveform: Waveform,
      val totalDuration: Duration,
      val isPlayingPreview: Boolean,
      val isPlayerActive: Boolean,
      val cachedPosition: Duration,
  ) : VoiceNoteUiState
}

enum class ActivePanel {
  NONE,
  ATTACHMENT,
}

fun ActivePanel.isAttachmentActive() = this == ActivePanel.ATTACHMENT

@Immutable
sealed interface ComposerDockState {
  val activePanel: ActivePanel
  val cachedImeHeightInDp: ImeHeightInDp

  @Immutable
  data class Initializing(
      override val activePanel: ActivePanel = ActivePanel.NONE,
      override val cachedImeHeightInDp: ImeHeightInDp = ImeHeightInDpDefaults,
  ) : ComposerDockState

  @Immutable
  data class Ready(
      val content: ComposerDockContent,
      val quotedMessage: QuotedMessageUiModel? = null,
      override val activePanel: ActivePanel = ActivePanel.NONE,
      override val cachedImeHeightInDp: ImeHeightInDp = ImeHeightInDpDefaults,
  ) : ComposerDockState
}

@Immutable
data class ImeHeightInDp(
    val portrait: Float,
    val landscape: Float,
)

val ImeHeightInDpDefaults = ImeHeightInDp(260f, 100f)

/** @return height in dp for specific orientation */
fun ImeHeightInDp.get(orientation: ScreenOrientation) =
    when (orientation) {
      ScreenOrientation.Portrait -> portrait
      ScreenOrientation.Landscape -> landscape
    }

fun ImeHeightInDp.with(orientation: ScreenOrientation, value: Float) =
    when (orientation) {
      ScreenOrientation.Portrait -> copy(portrait = value)
      ScreenOrientation.Landscape -> copy(landscape = value)
    }

sealed interface ClassicComposerAction {}

internal interface ComposerDockAction : ClassicComposerAction {
  data class UpdateImeHeight(val orientation: ScreenOrientation, val heightInDp: Float) :
      ComposerDockAction
}

internal sealed interface ComposerHoldToRecordAction : ClassicComposerAction {
  data class StartHoldToTalk(val rootOffset: Offset) : ComposerHoldToRecordAction

  data class ReleaseHoldToTalk(val rootOffset: Offset) : ComposerHoldToRecordAction

  data class MoveHoldToTalkTouch(val rootOffset: Offset) : ComposerHoldToRecordAction
}

internal sealed interface ComposerBarAction : ClassicComposerAction {

  data object LogEntry : ComposerBarAction

  data object ToggleHoldToRecordMode : ComposerBarAction

  data object ToggleAttachment : ComposerBarAction
}

sealed interface ComposerVoiceRecordingAction : ClassicComposerAction {
  data object StartVoiceRecording : ComposerVoiceRecordingAction

  data object PauseVoiceRecording : ComposerVoiceRecordingAction

  data object ResumeVoiceRecording : ComposerVoiceRecordingAction

  data object DiscardVoiceRecording : ComposerVoiceRecordingAction

  data object ToggleVoiceRecordingPreviewPlay : ComposerVoiceRecordingAction

  data object SendVoiceRecording : ComposerVoiceRecordingAction
}

sealed interface ComposerAttachmentStageAction : ClassicComposerAction {
  data class SelectAlbums(val uris: List<android.net.Uri>) : ComposerAttachmentStageAction

  data class SelectAudios(val uris: List<android.net.Uri>) : ComposerAttachmentStageAction

  data class SelectFiles(val uris: List<android.net.Uri>) : ComposerAttachmentStageAction
}
