package top.fseasy.imlog.features.home.conversation.composer2.classicstyle

import android.Manifest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlin.time.Duration
import top.fseasy.imlog.domain.model.ScreenOrientation
import top.fseasy.imlog.domain.port.audio.AudioRecordError
import top.fseasy.imlog.features.home.conversation.composer2.ComposerCoordinator
import top.fseasy.imlog.features.home.conversation.composer2.GestureEvaluation
import top.fseasy.imlog.features.home.conversation.composer2.HoldToSpeakOverlay
import top.fseasy.imlog.features.home.conversation.composer2.HoldToTalkGestureTarget
import top.fseasy.imlog.features.home.conversation.composer2.RadialGeometry
import top.fseasy.imlog.features.home.conversation.composer2.voice.VoiceRecordingNotice
import top.fseasy.imlog.features.home.conversation.composer2.voice.toMessage
import top.fseasy.imlog.ui.util.LocalSnackbarController

@Composable
fun ClassicComposer(
    coordinator: ComposerCoordinator,
    uiStateHolder: ClassicComposerUiStateHolder,
    modifier: Modifier = Modifier,
    onBaseHeightPxChanged: (Int) -> Unit = {},
) {
  val dockState by uiStateHolder.dockUiState.collectAsStateWithLifecycle()

  // 高频流：保持 State<T> 对象不读 .value，避免 ClassicComposer 自身高频重组
  val pulseState = uiStateHolder.currentPulse.collectAsStateWithLifecycle(initialValue = 0f)
  val recordingDurationState =
      uiStateHolder.currentRecordingDuration.collectAsStateWithLifecycle(
          initialValue = Duration.ZERO,
      )
  val playPositionState = uiStateHolder.playPositionState.collectAsStateWithLifecycle()

  val pulseProvider = remember(pulseState) { { pulseState.value } }
  val recordingDurationProvider =
      remember(recordingDurationState) { { recordingDurationState.value } }
  val playPositionProvider =
      remember(dockState, playPositionState) {
        {
          val paused =
              ((dockState as? ComposerDockState.Ready)?.content as? ComposerDockContent.VoiceNote)
                  ?.voiceNoteState as? VoiceNoteUiState.Paused
          when {
            paused == null -> Duration.ZERO
            paused.isPlayerActive -> playPositionState.value
            else -> paused.cachedPosition
          }
        }
      }

  val voiceComposer = coordinator.voiceComposerStateHolder

  val onComposerBarAction: (ComposerBarAction) -> Unit =
      remember(coordinator, uiStateHolder) {
        { action ->
          when (action) {
            ComposerBarAction.LogEntry -> coordinator.sendTextMessage()
            ComposerBarAction.ToggleAttachment -> uiStateHolder.toggleAttachmentPanel()
            ComposerBarAction.StartDirectVoiceNote -> uiStateHolder.startDirectVoiceNote()
          }
        }
      }

  val onAttachmentPanelAction: (ComposerAttachmentPanelAction) -> Unit =
      remember(coordinator, uiStateHolder) {
        { action ->
          when (action) {
            is ComposerAttachmentPanelAction.SendAttachments -> {
              coordinator.sendAttachments(action.uriStrs, messageTypeHint = action.hint)
              uiStateHolder.dismissAttachmentPanel()
            }
          }
        }
      }

  ClassicComposerContent(
      dockState = dockState,
      textFieldState = coordinator.textDraftStateHolder.textFieldState,
      pulseProvider = pulseProvider,
      recordingDurationProvider = recordingDurationProvider,
      playPositionProvider = playPositionProvider,
      onStartHoldingVoice = voiceComposer::onStartHolding,
      onSendHoldingVoice = voiceComposer::onStopHolding,
      onCancelHoldingVoice = voiceComposer::onDiscardHolding,
      onLockHoldingVoice = voiceComposer::onLockHolding,
      onVoiceNoteAction = uiStateHolder::onVoiceNoteAction,
      onClearQuote = coordinator.quotedMessageDraftStateHolder::clearQuotedMessage,
      onUpdateCachedImeHeightInDp = uiStateHolder::updateCachedImeHeight,
      onTextFieldFocusChanged = uiStateHolder::onTextFieldFocusChanged,
      onComposerBarAction = onComposerBarAction,
      onAttachmentPanelAction = onAttachmentPanelAction,
      onBaseHeightPxChanged = onBaseHeightPxChanged,
      modifier = modifier,
  )
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
private fun ClassicComposerContent(
    dockState: ComposerDockState,
    textFieldState: TextFieldState,
    pulseProvider: () -> Float,
    recordingDurationProvider: () -> Duration,
    playPositionProvider: () -> Duration,
    onStartHoldingVoice: () -> Unit,
    onSendHoldingVoice: () -> Unit,
    onCancelHoldingVoice: () -> Unit,
    onLockHoldingVoice: () -> Unit,
    onVoiceNoteAction: (VoiceNoteAction) -> Unit,
    onClearQuote: () -> Unit,
    onUpdateCachedImeHeightInDp: (ScreenOrientation, heightValueInDp: Float) -> Unit,
    onTextFieldFocusChanged: (focused: Boolean) -> Unit,
    onComposerBarAction: (ComposerBarAction) -> Unit,
    onAttachmentPanelAction: (ComposerAttachmentPanelAction) -> Unit,
    modifier: Modifier = Modifier,
    onBaseHeightPxChanged: (Int) -> Unit = {},
) {
  val haptic = LocalHapticFeedback.current
  val density = LocalDensity.current
  val snackbarController = LocalSnackbarController.current
  val resources = LocalResources.current

  var activeGeometry by remember { mutableStateOf<RadialGeometry?>(null) }
  var holdGestureEvaluation by remember { mutableStateOf(GestureEvaluation.Idle) }
  // 记录授权成功后需要继续执行的录音动作（用于附件面板点击 Recorder）
  var pendingDirectRecordAfterPermission by remember { mutableStateOf(false) }

  val micPermissionState =
      rememberPermissionState(Manifest.permission.RECORD_AUDIO) { isGranted ->
        val shouldStartDirect = pendingDirectRecordAfterPermission
        pendingDirectRecordAfterPermission = false
        if (isGranted) {
          if (shouldStartDirect) {
            onComposerBarAction(ComposerBarAction.StartDirectVoiceNote)
          }
          // Hold-to-Talk 场景下权限弹窗会打断长按手势，授权后由用户再次按住即可（与微信一致）
        } else {
          val tips =
              VoiceRecordingNotice.StartFailure(
                      recordError = AudioRecordError.PermissionDenied,
                      isAppending = false,
                  )
                  .toMessage(resources)
          snackbarController.show(tips)
        }
      }

  val onRequestDirectVoiceNote: () -> Unit = {
    if (micPermissionState.status.isGranted) {
      onComposerBarAction(ComposerBarAction.StartDirectVoiceNote)
    } else {
      pendingDirectRecordAfterPermission = true
      micPermissionState.launchPermissionRequest()
    }
  }

  val onHoldToRecordAction: (ComposerHoldToRecordAction) -> Unit = { action ->
    when (action) {
      is ComposerHoldToRecordAction.StartHoldToTalk -> {
        if (micPermissionState.status.isGranted) {
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          val geometry =
              RadialGeometry.create(
                  originPosition = action.rootOffset,
                  density = density,
              )
          activeGeometry = geometry
          holdGestureEvaluation = geometry.evaluate(action.rootOffset)
          onStartHoldingVoice()
        } else {
          pendingDirectRecordAfterPermission = false
          micPermissionState.launchPermissionRequest()
        }
      }

      is ComposerHoldToRecordAction.MoveHoldToTalkTouch -> {
        val currentEvaluation =
            activeGeometry?.evaluate(action.rootOffset) ?: GestureEvaluation.Idle
        val target = currentEvaluation.confirmedTarget
        if (
            target != holdGestureEvaluation.confirmedTarget &&
                target != HoldToTalkGestureTarget.Normal
        ) {
          haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
        holdGestureEvaluation = currentEvaluation
      }

      is ComposerHoldToRecordAction.ReleaseHoldToTalk -> {
        if (activeGeometry != null) {
          when (holdGestureEvaluation.confirmedTarget) {
            HoldToTalkGestureTarget.Normal -> onSendHoldingVoice()
            HoldToTalkGestureTarget.Cancel -> onCancelHoldingVoice()
            HoldToTalkGestureTarget.Lock -> onLockHoldingVoice()
          }
          haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
        }
        activeGeometry = null
        holdGestureEvaluation = GestureEvaluation.Idle
      }
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    ClassicComposerDock(
        state = dockState,
        textFieldState = textFieldState,
        pulseProvider = pulseProvider,
        recordingDurationProvider = recordingDurationProvider,
        playPositionProvider = playPositionProvider,
        onVoiceNoteAction = onVoiceNoteAction,
        onClearQuote = onClearQuote,
        onTextFieldFocusChanged = onTextFieldFocusChanged,
        onUpdateCachedImeHeightInDp = onUpdateCachedImeHeightInDp,
        onComposerBarAction = onComposerBarAction,
        onHoldToRecordAction = onHoldToRecordAction,
        modifier =
            Modifier.align(Alignment.BottomCenter).onSizeChanged {
              onBaseHeightPxChanged(it.height)
            },
        onAttachmentPanelAction = onAttachmentPanelAction,
    )

    activeGeometry?.run {
      HoldToSpeakOverlay(
          geometry = this,
          evaluationProvider = { holdGestureEvaluation },
          pulseProvider = pulseProvider,
          recordingDurationProvider = recordingDurationProvider,
          modifier = Modifier.matchParentSize(),
      )
    }
  }
}
