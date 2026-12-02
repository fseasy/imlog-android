package top.fseasy.imlog.features.home.conversation

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.features.home.conversation.composer.COMPOSER_MIN_ACTION_HEIGHT_IN_DP
import top.fseasy.imlog.features.home.conversation.composer2.Composer2ViewModel
import top.fseasy.imlog.features.home.conversation.composer2.classic.ClassicComposer
import top.fseasy.imlog.features.home.conversation.composer2.voice.toActionLabel
import top.fseasy.imlog.features.home.conversation.composer2.voice.toMessage
import top.fseasy.imlog.features.home.conversation.fullscreencontainer.FullScreenContainer
import top.fseasy.imlog.features.home.conversation.fullscreencontainer.FullScreenContainerUiModel
import top.fseasy.imlog.features.home.conversation.timeline.MessageTimeline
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
          factory.create(userId = userId, topicId = topicId)
        },
    // Manage composer viewmodel here as we need to call its clearInputMode
    composerViewModel: Composer2ViewModel =
        hiltViewModel<Composer2ViewModel, Composer2ViewModel.Factory>(
            key = "composer-vm-${topicId.value}-${userId.value}",
        ) { factory ->
          factory.create(
              userId = userId,
              topicId = topicId,
              onSendUiEvent = viewModel::onSendUiEvent,
          )
        },
) {
  val basicUiStateHolder = viewModel.basicUiStateFlow.collectAsStateWithLifecycle()
  val topicName by remember {
    derivedStateOf {
      (basicUiStateHolder.value as? ConversationBasicUiState.Success)?.topic?.name
    }
  }

  val focusManager = LocalFocusManager.current

  // Used to close composer and reset composer input mode. It has to be set in the parent level of
  // the composer
  val handleComposerDismiss: () -> Unit =
      remember(focusManager, composerViewModel) {
        {
          focusManager.clearFocus()
          composerViewModel.clearInputMode()
        }
      }

  val snackbarHostState = remember { SnackbarHostState() }
  val resources = LocalResources.current
  // it must support Serializable
  var currentFullScreenViewMessage by
      rememberSerializable(userId, topicId) { mutableStateOf<FullScreenContainerUiModel?>(null) }
  val externalFileActions = LocalExternalFileActions.current
  // Effect listener, belongs to Smart level
  ObserveAsEvents(viewModel.uiEvents, viewModel) { event ->
    when (event) {
      is ConversationUiEvent.OpenFileWithChooser ->
          launchLatest("externalFile") {
            externalFileActions.openFile(event.path)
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
            externalFileActions.openAudio(quarantinedFilePath)
          }
        }
      }
      is ConversationUiEvent.ShowGeneralNotice ->
          launchLatest("snackbar") {
            val message = event.notice.toMessage(resources)
            snackbarHostState.showSnackbar(message)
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

  val showFullScreenMessage =
      remember(handleComposerDismiss) {
        ShowFullScreenMessageUiModelAction(
            showImage = { messageId ->
              handleComposerDismiss() // first close the composer if opened
              currentFullScreenViewMessage = FullScreenContainerUiModel.ImageShow(messageId)
            },
            showVideo = { messageId, content ->
              handleComposerDismiss()
              currentFullScreenViewMessage =
                  FullScreenContainerUiModel.VideoShow(
                      messageId,
                      totalDuration = content.duration,
                      waveform = content.waveform,
                  )
            },
            showTextSelection = { messageId, text ->
              handleComposerDismiss()
              currentFullScreenViewMessage =
                  FullScreenContainerUiModel.TextSelection(messageId, text)
            },
        )
      }

  val scope = rememberCoroutineScope()
  val snackbarController =
      remember(snackbarHostState, scope) {
        DefaultSnackbarController(hostState = snackbarHostState, scope = scope)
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
              // proxy to composer viewModel to handle the inputMode correctly and then navigate
              // back
              onNavigateBack = composerViewModel::handleNavigationBack,
              onSettingsClick = onSettingsClick,
              timelineSection = { modifier, composerBaseHeightPx ->
                MessageTimeline(
                    composerBaseHeightPx = composerBaseHeightPx,
                    onTapEmptyArea = handleComposerDismiss,
                    onDragList = handleComposerDismiss,
                    onShowFullScreenMessage = showFullScreenMessage,
                    mediaPlaybackUiBridge = playbackBridge,
                    onOpenFile = viewModel::requestOpenGenericFile,
                    modifier = modifier,
                )
              },
              composerSection = { onBaseHeightPxChanged ->
                ClassicComposer(
                    onNavigateBack = onNavigateBack,
                    viewModel = composerViewModel,
                    onBaseHeightPxChanged = onBaseHeightPxChanged,
                )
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
@OptIn(ExperimentalMaterial3Api::class)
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
