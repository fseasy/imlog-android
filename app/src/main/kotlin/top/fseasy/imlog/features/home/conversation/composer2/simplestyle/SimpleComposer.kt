package top.fseasy.imlog.features.home.conversation.composer2.simplestyle

import android.Manifest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import top.fseasy.imlog.domain.port.audio.AudioRecordError
import top.fseasy.imlog.features.home.conversation.composer2.ComposerCoordinator
import top.fseasy.imlog.features.home.conversation.composer2.holdtorecord.GestureEvaluation
import top.fseasy.imlog.features.home.conversation.composer2.holdtorecord.HoldToRecordGestureTarget
import top.fseasy.imlog.features.home.conversation.composer2.holdtorecord.HoldToRecordOverlay
import top.fseasy.imlog.features.home.conversation.composer2.holdtorecord.RadialGeometry
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.attachment.AttachmentFloatingMenuOverlay
import top.fseasy.imlog.features.home.conversation.composer2.voice.VoiceRecordingNotice
import top.fseasy.imlog.features.home.conversation.composer2.voice.toMessage
import top.fseasy.imlog.ui.util.LocalSnackbarController
import kotlin.time.Duration

@Composable
fun SimpleComposer(
    coordinator: ComposerCoordinator,
    uiStateHolder: SimpleComposerUiStateHolder,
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
            ComposerBarAction.DismissAttachment -> uiStateHolder.dismissAttachmentPanel()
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

  SimpleComposerContent(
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
      onTextFieldFocusChanged = uiStateHolder::onTextFieldFocusChanged,
      onComposerBarAction = onComposerBarAction,
      onAttachmentPanelAction = onAttachmentPanelAction,
      onBaseHeightPxChanged = onBaseHeightPxChanged,
      onDismissAttachmentMenu = uiStateHolder::dismissAttachmentPanel,
      modifier = modifier,
  )
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
private fun SimpleComposerContent(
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
    onTextFieldFocusChanged: (focused: Boolean) -> Unit,
    onComposerBarAction: (ComposerBarAction) -> Unit,
    onAttachmentPanelAction: (ComposerAttachmentPanelAction) -> Unit,
    onDismissAttachmentMenu: () -> Unit,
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

  val onHoldToRecordAction: (ComposerHoldToRecordAction) -> Unit = { action ->
    when (action) {
      is ComposerHoldToRecordAction.StartHoldToTalk -> {
        onDismissAttachmentMenu()
        if (micPermissionState.status.isGranted) {
          val geometry =
              RadialGeometry.create(
                  originPosition = action.rootOffset,
                  density = density,
              )
          activeGeometry = geometry
          holdGestureEvaluation = geometry.evaluate(action.rootOffset)
          onComposerBarAction(ComposerBarAction.DismissAttachment)
          onStartHoldingVoice()
          // 注意，这里不触发震动——而是等底层 recorder 真的启动的时候，由其触发一个震动事件——
          // 也就是当录音机启动的时候才震动。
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
                target != HoldToRecordGestureTarget.Normal
        ) {
          haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
        holdGestureEvaluation = currentEvaluation
      }

      is ComposerHoldToRecordAction.ReleaseHoldToTalk -> {
        if (activeGeometry != null) {
          when (holdGestureEvaluation.confirmedTarget) {
            HoldToRecordGestureTarget.Normal -> onSendHoldingVoice()
            HoldToRecordGestureTarget.Cancel -> onCancelHoldingVoice()
            HoldToRecordGestureTarget.Lock -> onLockHoldingVoice()
          }
          haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
        }
        activeGeometry = null
        holdGestureEvaluation = GestureEvaluation.Idle
      }
    }
  }

  var dockHeightPx by remember { mutableIntStateOf(0) }
  val isAttachmentActive =
      (dockState as? ComposerDockState.Ready)?.activePanel?.isAttachmentActive() == true

  Box(modifier = modifier.fillMaxSize()) {
    // 1. + 向上弹出的附件菜单与点击空白遮罩（padding 不计入 onBaseHeightPxChanged，列表不会跳动）
    AttachmentFloatingMenuOverlay(
        visible = isAttachmentActive,
        dockBottomPadding = with(density) { dockHeightPx.toDp() },
        onDismiss = {
          if (isAttachmentActive) onComposerBarAction(ComposerBarAction.ToggleAttachment)
        },
        onSendAttachments = { uriStrs, hint ->
          onAttachmentPanelAction(
              ComposerAttachmentPanelAction.SendAttachments(uriStrs = uriStrs, hint = hint),
          )
        },
    )

    // 2. 底部 Dock（负责汇报真实高度给 Timeline 的 bottomPadding）
    SimpleComposerDock(
        state = dockState,
        textFieldState = textFieldState,
        pulseProvider = pulseProvider,
        recordingDurationProvider = recordingDurationProvider,
        playPositionProvider = playPositionProvider,
        onVoiceNoteAction = onVoiceNoteAction,
        onClearQuote = onClearQuote,
        onTextFieldFocusChanged = onTextFieldFocusChanged,
        onComposerBarAction = onComposerBarAction,
        onHoldToRecordAction = onHoldToRecordAction,
        modifier =
            Modifier.align(Alignment.BottomCenter).onSizeChanged {
              dockHeightPx = it.height
              onBaseHeightPxChanged(it.height)
            },
    )

    // 3. 最顶层：长按说话全屏 Overlay
    activeGeometry?.run {
      HoldToRecordOverlay(
          geometry = this,
          evaluationProvider = { holdGestureEvaluation },
          pulseProvider = pulseProvider,
          recordingDurationProvider = recordingDurationProvider,
          quotedMessage = (dockState as? ComposerDockState.Ready)?.quotedMessage,
          modifier = Modifier.matchParentSize(),
      )
    }
  }
}
