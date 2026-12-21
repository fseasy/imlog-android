package top.fseasy.imlog.features.home.conversation

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.SimpleComposer
import top.fseasy.imlog.features.home.conversation.composer2.toMessage
import top.fseasy.imlog.features.home.conversation.composer2.voice.toActionLabel
import top.fseasy.imlog.features.home.conversation.composer2.voice.toMessage
import top.fseasy.imlog.features.home.conversation.fullscreencontainer.FullScreenContainer
import top.fseasy.imlog.features.home.conversation.fullscreencontainer.FullScreenContainerUiModel
import top.fseasy.imlog.features.home.conversation.timeline.MessageTimelineRoute
import top.fseasy.imlog.ui.commonmain.LocalCurrentUserId
import top.fseasy.imlog.ui.commonmain.LocalExternalFileActions
import top.fseasy.imlog.ui.components.overlaylayout.OverlayLayout
import top.fseasy.imlog.ui.util.DefaultSnackbarController
import top.fseasy.imlog.ui.util.LocalSnackbarController
import top.fseasy.imlog.ui.util.ObserveAsEvents

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ConversationRoute(
    topicId: TopicId,
    userId: UserId = LocalCurrentUserId.current,
    onNavigateBack: () -> Unit,
    onSettingsClick: (TopicId) -> Unit,
    viewModel: ConversationViewModel =
        hiltViewModel<ConversationViewModel, ConversationViewModel.Factory>(
            key = "conversation-vm-${topicId.value}-${userId.value}",
        ) { factory ->
          factory.create(userIdRaw = userId.value, topicIdRaw = topicId.value)
        },
) {
  val basicUiStateHolder = viewModel.basicUiStateFlow.collectAsStateWithLifecycle()
  val topicName by remember {
    derivedStateOf {
      (basicUiStateHolder.value as? ConversationBasicUiState.Success)?.topic?.name
    }
  }

  val focusManager = LocalFocusManager.current

  val composerPresentation = viewModel.composerPresentation
  // 2. handleComposerDismiss 改为清焦点 + 收起当前浮层面板
  val handleComposerDismiss: () -> Unit =
      remember(focusManager, composerPresentation) {
        {
          focusManager.clearFocus()
          when (composerPresentation) {
            is ComposerPresentation.Simple ->
                composerPresentation.uiStateHolder.dismissAttachmentPanel()
          }
        }
      }

  val snackbarHostState = remember { SnackbarHostState() }
  val resources = LocalResources.current
  // it must support Serializable
  var currentFullScreenViewMessage by
      rememberSerializable(userId, topicId) { mutableStateOf<FullScreenContainerUiModel?>(null) }
  val externalFileActions = LocalExternalFileActions.current
  val haptic = LocalHapticFeedback.current
  // Effect listener, belongs to Smart level
  ObserveAsEvents(viewModel.uiEvents, viewModel) { event ->
    when (event) {
      is ConversationUiEvent.OpenFileWithChooser ->
          launchLatest("externalFile") {
            externalFileActions.openFile(
                event.path,
                displayName = event.displayName,
                mimeType = event.mimeType,
            )
          }

      is ConversationUiEvent.ShowVoiceRecordingNotice -> {
        launchLatest("snackbar") {
          val message = event.notice.toMessage(resources)
          snackbarHostState.showSnackbar(message)
        }
      }
      is ConversationUiEvent.ShowVoiceDraftRecoveryNotice -> {
        // will open audio if it has quarantined file, so use `externalFile`
        launchLatest("externalFile") {
          val message = event.notice.toMessage(resources)
          val actionLabel = event.notice.toActionLabel(resources)
          val result =
              snackbarHostState.showSnackbar(message, actionLabel, withDismissAction = true)
          val quarantinedFilePath = event.notice.quarantinedFilePath
          if (
              result == SnackbarResult.ActionPerformed &&
                  actionLabel != null &&
                  // In fact, actionLabel != null => quarantinedFilePath != null. But we have to
                  // write it down here
                  quarantinedFilePath != null
          ) {
            externalFileActions.openAudio(quarantinedFilePath, displayName = null)
          }
        }
      }

      is ConversationUiEvent.ShowComposerSendFailureNotice ->
          launchLatest("snackbar") {
            snackbarHostState.showSnackbar((event.notice.toMessage(resources)))
          }
      is ConversationUiEvent.ShowGeneralNotice ->
          launchLatest("snackbar") {
            val message = event.notice.toMessage(resources)
            snackbarHostState.showSnackbar(message)
          }

      ConversationUiEvent.PopBackStack -> onNavigateBack() // TODO: CHECK
      ConversationUiEvent.RecordingStartedVibrate -> {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm) // TODO: CHECK
      }
    }
  }

  val activeStateHolder = viewModel.activeMediaPlaybackState.collectAsStateWithLifecycle()
  val activePositionHolder = viewModel.activeMediaPlayPosition.collectAsStateWithLifecycle()

  val playbackBridge =
      remember(viewModel, activeStateHolder, activePositionHolder) {
        MediaPlaybackUiBridge(
            activePlaybackState = { activeStateHolder.value }, // 外层未调用 Lambda，依然零重组
            activePlayPositionProvider = { activePositionHolder.value }, // 延迟到最内层才读取
            getCachedPosition = viewModel::getMediaCachedPlayPosition,
            onTogglePlay = viewModel::toggleMediaPlay,
            onSeek = viewModel::seekMedia,
            onCycleSpeed = viewModel::cycleMediaPlaybackSpeed,
            videoSurfaceSource = viewModel.videoSurfaceSource,
        )
      }

  val onShowFullScreen: (ShowFullScreenAction) -> Unit =
      remember(handleComposerDismiss) {
        { action ->
          handleComposerDismiss()
          currentFullScreenViewMessage =
              when (action) {
                is ShowFullScreenAction.ShowImage -> {
                  FullScreenContainerUiModel.ImageShow(action.messageId)
                }
                is ShowFullScreenAction.ShowVideo ->
                    FullScreenContainerUiModel.VideoShow(
                        action.messageId,
                        totalDuration = action.content.duration,
                        waveform = action.content.waveform,
                    )
                is ShowFullScreenAction.ShowTextSelection ->
                    FullScreenContainerUiModel.TextSelection(action.messageId, action.text)
              }
        }
      }

  val scope = rememberCoroutineScope()
  val snackbarController =
      remember(snackbarHostState, scope) {
        DefaultSnackbarController(hostState = snackbarHostState, scope = scope)
      }

  val onContextMenuAction: (ContextMenuAction) -> Unit =
      remember(viewModel.composerCoordinator, onShowFullScreen) {
        { action ->
          when (action) {
            is ContextMenuAction.Quote ->
                viewModel.composerCoordinator.quotedMessageDraftStateHolder.quoteMessage(
                    action.messageId,
                )
            is ContextMenuAction.ShowFullScreenTextSelection ->
                onShowFullScreen(
                    ShowFullScreenAction.ShowTextSelection(action.messageId, action.text),
                )
          }
        }
      }

  CompositionLocalProvider(LocalSnackbarController provides snackbarController) {
    OverlayLayout(
        activeItem = currentFullScreenViewMessage,
        itemKey = { m -> toOverlayItemKey(m.id) },
        onDismissFinished = { currentFullScreenViewMessage = null },
        content = {
          ConversationContent(
              topicId = topicId,
              topicName = topicName,
              onNavigateBack = onNavigateBack, // 直接使用路由返回的 onNavigateBack
              onSettingsClick = onSettingsClick,
              timelineSection = { modifier, composerBaseHeightPx ->
                MessageTimelineRoute(
                    topicId = topicId,
                    userId = userId,
                    composerBaseHeightPx = composerBaseHeightPx,
                    onTapEmptyArea = handleComposerDismiss,
                    onDragList = handleComposerDismiss,
                    onContextMenuAction = onContextMenuAction,
                    onShowFullScreen = onShowFullScreen,
                    mediaPlaybackUiBridge = playbackBridge,
                    onOpenFile = viewModel::requestOpenGenericFile,
                    modifier = modifier,
                )
              },
              composerSection = { onBaseHeightPxChanged ->
                when (composerPresentation) {
                  is ComposerPresentation.Simple -> {
                    SimpleComposer(
                        coordinator = composerPresentation.coordinator,
                        uiStateHolder = composerPresentation.uiStateHolder,
                        onBaseHeightPxChanged = onBaseHeightPxChanged,
                    )
                  }
                }
              },
              snackbarHostState = snackbarHostState,
          )
        },
    ) { fullScreenViewMessage ->
      FullScreenContainer(
          model = fullScreenViewMessage,
          mediaPlaybackUiBridge = playbackBridge,
      )
    }
  }
}

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
private fun ConversationContent(
    topicId: TopicId,
    topicName: String?,
    onNavigateBack: () -> Unit,
    onSettingsClick: (TopicId) -> Unit,
    timelineSection: @Composable (modifier: Modifier, composerBaseHeightPx: Int) -> Unit,
    composerSection: @Composable (onBaseHeightChanged: (Int) -> Unit) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {

  // 记录输入栏本身的真实高度（不包含键盘）. 初始时用预设高度，防止跳变
  val density = LocalDensity.current
  val initialComposerBaseHeightPx =
      with(density) { COMPOSER_MIN_ACTION_HEIGHT_IN_DP.dp.toPx().toInt() }
  var composerBaseHeightPx by remember { mutableIntStateOf(initialComposerBaseHeightPx) }

  // For timeline
  Scaffold(
      topBar = {
        TopAppBar(
            title = {
              Text(topicName ?: stringResource(R.string.common_ui_text_loading_dots))
            },
            navigationIcon = {
              IconButton(onClick = { onNavigateBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.btn_back))
              }
            },
            actions = {
              IconButton(onClick = { onSettingsClick(topicId) }) {
                Icon(Icons.Default.Settings, stringResource(R.string.btn_setting))
              }
            },
            colors =
                TopAppBarDefaults.topAppBarColors(
                    // 1. 设置正常状态和滚动状态下的容器颜色为微透（0.7f ~ 0.85f 比较合适）
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    scrolledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                ),
        )
      },
      snackbarHost = { SnackbarHost(snackbarHostState) },
      modifier = modifier.fillMaxSize(),
  ) {
    // 1. 列表铺满整个空间，完全不再做 layout 压缩裁切！
    timelineSection(
        Modifier.fillMaxSize(),
        composerBaseHeightPx,
    )
  }
  // 2. Composer part, now it's totally a full-screen overlay (to support internal e2e overlay)
  composerSection { baseHeight ->
    composerBaseHeightPx = baseHeight
  }
}

private const val COMPOSER_MIN_ACTION_HEIGHT_IN_DP = 60
