package top.fseasy.imlog.features.home.conversation.composer2.simplestyle

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import top.fseasy.imlog.domain.model.ScreenOrientation
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.port.player.MediaPlaybackController
import top.fseasy.imlog.domain.port.player.MediaPlaybackState
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
import top.fseasy.imlog.features.home.conversation.composer2.BasicDraftLoadState
import top.fseasy.imlog.features.home.conversation.composer2.ComposerCoordinator
import top.fseasy.imlog.features.home.conversation.composer2.voice.VoiceComposerMode
import kotlin.time.Duration

/**
 * 将 voiceComposer, mediaPlaybackController 全部汇集到这里，形成统一的 ui state.
 *
 * Gemini 4 hydrogen 写的，真的妙啊，看完直呼妙妙
 */
class SimpleComposerUiStateHolder(
    private val topicId: TopicId,
    private val mediaPlaybackController: MediaPlaybackController,
    composerCoordinator: ComposerCoordinator,
    viewModelScope: CoroutineScope,
) {

  private val prefs = MutableStateFlow(InternalDockUiPrefs())

  // 高频流直接透传给 ViewModel / UI 作为 Provider 源
  private val _voiceComposer = composerCoordinator.voiceComposerStateHolder
  val currentPulse: Flow<Float> = _voiceComposer.currentPulse
  val currentRecordingDuration: Flow<Duration> = _voiceComposer.currentRecordingDuration
  val playPositionState: StateFlow<Duration> = mediaPlaybackController.playPositionState

  private val draftContent =
      combine(
          composerCoordinator.textDraftStateHolder.hasText,
          composerCoordinator.quotedMessageDraftStateHolder.quotedMessage,
      ) { hasText, quoted -> hasText to quoted }

  val dockUiState: StateFlow<ComposerDockState> =
      combine(
              prefs,
              _voiceComposer.composerMode,
              mediaPlaybackController.playbackState,
              composerCoordinator.basicDraftLoadState,
              draftContent,
          ) { uiPrefs, voiceMode, playbackState, draftState, (hasText, quoted) ->
            val imeHeight = uiPrefs.cachedImeHeightInDp
            when {
              draftState == BasicDraftLoadState.Failed ->
                  ComposerDockState.DraftLoadFailed(imeHeight)
              draftState == BasicDraftLoadState.Loading || voiceMode is VoiceComposerMode.Initializing ->
                  ComposerDockState.Initializing(cachedImeHeightInDp = imeHeight)
              else -> {
                val content = mapDockContent(uiPrefs, voiceMode, playbackState, hasText)
                ComposerDockState.Ready(
                    content = content,
                    quotedMessage = quoted,
                    activePanel =
                        if (content is ComposerDockContent.VoiceNote) ActivePanel.NONE
                        else uiPrefs.activePanel,
                    cachedImeHeightInDp = imeHeight,
                )
              }
            }
          }
          .stateIn(
              scope = viewModelScope,
              started = SharingStarted.WhileSubscribed(5000),
              initialValue = ComposerDockState.Initializing(),
          )

  private fun mapDockContent(
      uiPrefs: InternalDockUiPrefs,
      voiceMode: VoiceComposerMode,
      playbackState: MediaPlaybackState,
      hasText: Boolean,
  ): ComposerDockContent {
    return when (voiceMode) {
      is VoiceComposerMode.LockedRecording -> {
        ComposerDockContent.VoiceNote(
            VoiceNoteUiState.Recording(baseWaveform = voiceMode.baseWaveform),
        )
      }
      is VoiceComposerMode.Draft -> {
        val target = buildDraftPlaybackTarget(voiceMode.draft)
        val isActive = playbackState.isThisMediaActive(target.playbackId)
        val isPlaying = playbackState.hasPlayIntent(target.playbackId)
        val totalDuration =
            playbackState.totalDuration?.takeIf { isActive && it.isPositive() }
                ?: voiceMode.draft.detail.duration
        ComposerDockContent.VoiceNote(
            VoiceNoteUiState.Paused(
                waveform = voiceMode.draft.detail.waveform,
                totalDuration = totalDuration,
                playbackId = target.playbackId,
                isPlayingPreview = isPlaying,
                isPlayerActive = isActive,
                cachedPosition =
                    if (isActive) Duration.ZERO
                    else mediaPlaybackController.getCachedPlayPosition(target),
            ),
        )
      }
      VoiceComposerMode.Initializing,
      VoiceComposerMode.Idle,
      VoiceComposerMode.HoldRecording -> {
        ComposerDockContent.InputBar(
            isHoldToRecordMode = uiPrefs.isHoldToRecordMode,
            hasText = hasText,
        )
      }
    }
  }

  private fun buildDraftPlaybackTarget(draft: VoiceDraft.Committed): MediaPlaybackTarget.LocalFile {
    val detail = draft.detail
    return MediaPlaybackTarget.LocalFile(
        key =
            "voice_draft_${topicId.value}_${detail.filePath.hashCode()}_${detail.duration.inWholeMilliseconds}",
        path = detail.filePath,
        duration = detail.duration,
        mimeType = null,
    )
  }

  private fun currentDraftTargetOrNull(): MediaPlaybackTarget.LocalFile? {
    val draftMode = _voiceComposer.composerMode.value as? VoiceComposerMode.Draft ?: return null
    return buildDraftPlaybackTarget(draftMode.draft)
  }

  // ---------------- 对外唯一事件入口 ----------------

  fun onVoiceNoteAction(action: VoiceNoteAction) {
    when (action) {
      VoiceNoteAction.Delete -> {
        currentDraftTargetOrNull()?.let(mediaPlaybackController::stopIfActive)
        _voiceComposer.onDiscardLocked()
      }
      VoiceNoteAction.PauseRecording -> {
        _voiceComposer.onPauseLocked()
      }
      VoiceNoteAction.ResumeRecording -> {
        currentDraftTargetOrNull()?.let(mediaPlaybackController::stopIfActive)
        mediaPlaybackController.pauseAll()
        _voiceComposer.onResumeLocked()
      }
      VoiceNoteAction.Send -> {
        currentDraftTargetOrNull()?.let(mediaPlaybackController::stopIfActive)
        _voiceComposer.onSendLocked()
      }
      VoiceNoteAction.TogglePlayPreview -> {
        currentDraftTargetOrNull()?.let(mediaPlaybackController::togglePlayPause)
      }
      is VoiceNoteAction.SeekPreview -> {
        currentDraftTargetOrNull()?.let { target ->
          mediaPlaybackController.seekToRatio(target, action.progress)
        }
      }
    }
  }

  fun startHoldingVoice() {
    mediaPlaybackController.pauseAll()
    _voiceComposer.onStartHolding()
  }

  fun startDirectVoiceNote() {
    mediaPlaybackController.pauseAll()
    prefs.update { it.copy(activePanel = ActivePanel.NONE) }
    _voiceComposer.onStartDirectLock()
  }

  fun toggleAttachmentPanel() {
    prefs.update { s ->
      s.copy(
          activePanel =
              if (s.activePanel.isAttachmentActive()) ActivePanel.NONE else ActivePanel.ATTACHMENT,
      )
    }
  }

  fun dismissAttachmentPanel() = prefs.update { s -> s.copy(activePanel = ActivePanel.NONE) }

  fun toggleHoldToRecordMode() {
    prefs.update { s -> s.copy(isHoldToRecordMode = !s.isHoldToRecordMode) }
  }

  fun onTextFieldFocusChanged(focused: Boolean) {
    if (focused) {
      prefs.update { it.copy(activePanel = ActivePanel.NONE) }
    }
  }

  fun updateCachedImeHeight(orientation: ScreenOrientation, heightInDp: Float) {
    if (heightInDp < 1e-6f) return
    prefs.update { s ->
      val currentHeight = s.cachedImeHeightInDp.get(orientation)
      if (currentHeight == heightInDp) s
      else s.copy(cachedImeHeightInDp = s.cachedImeHeightInDp.with(orientation, heightInDp))
    }
  }
}

/** 仅保存纯 UI 偏好状态，不保存任何冗余的 VoiceNote 模式 */
private data class InternalDockUiPrefs(
    val isHoldToRecordMode: Boolean = false,
    val activePanel: ActivePanel = ActivePanel.NONE,
    val cachedImeHeightInDp: ImeHeightInDp = ImeHeightInDpDefaults,
)
