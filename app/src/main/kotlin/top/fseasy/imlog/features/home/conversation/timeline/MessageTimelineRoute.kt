package top.fseasy.imlog.features.home.conversation.timeline

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.features.home.conversation.ContextMenuAction
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.OpenFileAction
import top.fseasy.imlog.features.home.conversation.ShowFullScreenAction
import top.fseasy.imlog.features.home.conversation.timeline.card.TimelineDefaults
import top.fseasy.imlog.features.home.conversation.timeline.card.TimelineMessageItem
import top.fseasy.imlog.features.home.conversation.timeline.card.VoiceDetailBottomSheet
import top.fseasy.imlog.features.home.conversation.timeline.contextmenu.MessageContextMenu
import top.fseasy.imlog.ui.components.contextmenu.rememberContextMenuState
import top.fseasy.imlog.ui.components.overlaylayout.overlayRegisterViewport

@Composable
fun MessageTimelineRoute(
    topicId: TopicId,
    userId: UserId,
    composerBaseHeightPx: Int,
    onTapEmptyArea: () -> Unit,
    onDragList: () -> Unit,
    onContextMenuAction: (ContextMenuAction) -> Unit,
    onShowFullScreen: (ShowFullScreenAction) -> Unit,
    onOpenFile: OpenFileAction,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    modifier: Modifier = Modifier,
    onOpenThread: (String) -> Unit = {},
    onTagClick: (String) -> Unit = {},
    viewModel: MessageTimelineViewModel =
        hiltViewModel<MessageTimelineViewModel, MessageTimelineViewModel.Factory>(
            key = "msg-timeline-${topicId.value}-${userId.value}",
        ) { factory ->
          factory.create(userIdRaw = userId.value, topicIdRaw = topicId.value)
        },
) {
  val lazyPagingMessages = viewModel.pagedMessagesStateFlow.collectAsLazyPagingItems()

  TimelineContent(
      pagedItems = lazyPagingMessages,
      topicKey = topicId.value,
      composerBaseHeightPx = composerBaseHeightPx,
      onTapEmptyArea = onTapEmptyArea,
      onDragList = onDragList,
      mediaPlaybackUiBridge = mediaPlaybackUiBridge,
      onShowFullScreenMessage = onShowFullScreen,
      onContextMenuAction = onContextMenuAction,
      onOpenFile = onOpenFile,
      onOpenThread = onOpenThread,
      onTagClick = onTagClick,
      modifier = modifier,
  )
}

@Composable
fun TimelineContent(
    pagedItems: LazyPagingItems<TimelineItemUiModel>,
    composerBaseHeightPx: Int,
    onTapEmptyArea: () -> Unit,
    onDragList: () -> Unit,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    onShowFullScreenMessage: (ShowFullScreenAction) -> Unit,
    onContextMenuAction: (ContextMenuAction) -> Unit,
    onOpenFile: OpenFileAction,
    modifier: Modifier = Modifier,
    topicKey: String = "",
    onOpenThread: (String) -> Unit = {},
    onTagClick: (String) -> Unit = {},
) {
  val messageListState = rememberLazyListState()
  val coroutineScope = rememberCoroutineScope()

  val currentOnDragList by rememberUpdatedState(onDragList)
  LaunchedEffect(messageListState) {
    messageListState.interactionSource.interactions.collect { interaction ->
      if (interaction is DragInteraction.Start) {
        currentOnDragList()
      }
    }
  }

  var lastSeenMessageKey by rememberSaveable(topicKey) { mutableStateOf<String?>(null) }

  LaunchedEffect(pagedItems, topicKey) {
    snapshotFlow {
      pagedItems.itemSnapshotList.items.firstOrNull { it is TimelineItemUiModel.MessageItem }
          as? TimelineItemUiModel.MessageItem
    }
        .filterNotNull()
        .distinctUntilChanged { old, new -> old.key == new.key }
        .collect { latestItem ->
          if (lastSeenMessageKey == null) {
            lastSeenMessageKey = latestItem.key
            return@collect
          }
          if (lastSeenMessageKey != latestItem.key) {
            lastSeenMessageKey = latestItem.key
            val isViewingHistory = messageListState.firstVisibleItemIndex >= 2
            val isOwnMessage = latestItem.message.sender.isOwn()
            if (isOwnMessage || !isViewingHistory) {
              if (messageListState.firstVisibleItemIndex >= 6) {
                messageListState.scrollToItem(0)
              } else {
                messageListState.animateScrollToItem(0)
              }
            }
          }
        }
  }

  val isListEmpty =
      pagedItems.loadState.refresh is LoadState.NotLoading && pagedItems.itemCount == 0

  val contextMenuState = rememberContextMenuState<TimelineMessageUiModel>()

  // 语音详情 Bottom Sheet 状态：存 messageId + 快照兜底，支持 ASR 流式更新时 Sheet 实时刷新
  var activeVoiceMessageIdRaw by rememberSaveable(topicKey) { mutableStateOf<String?>(null) }
  var voiceSheetFallback by remember(topicKey) { mutableStateOf<TimelineMessageUiModel?>(null) }
  val activeVoiceMessage = activeVoiceMessageIdRaw?.let { targetId ->
    pagedItems.itemSnapshotList.items
        .firstOrNull {
          it is TimelineItemUiModel.MessageItem && it.message.id.value == targetId
        }
        ?.let { (it as TimelineItemUiModel.MessageItem).message }
        ?: voiceSheetFallback?.takeIf { it.id.value == targetId }
  }

  val onJumpToQuotedMessage: (MessageId) -> Unit = { targetMessageId ->
    val snapshotIndex =
        pagedItems.itemSnapshotList.items.indexOfFirst {
          it is TimelineItemUiModel.MessageItem && it.message.id == targetMessageId
        }
    if (snapshotIndex >= 0) {
      coroutineScope.launch {
        // +1 补偿索引 0 的 BOTTOM_IME_INSET_SPACER
        messageListState.animateScrollToItem(snapshotIndex + 1)
      }
    }
  }

  val density = LocalDensity.current
  val imeInsets = WindowInsets.ime
  val isAtBottom by remember { derivedStateOf { messageListState.firstVisibleItemIndex <= 1 } }
  LaunchedEffect(Unit) {
    snapshotFlow { imeInsets.getBottom(density) }
        .collect { height ->
          if (height > 0 && isAtBottom) {
            messageListState.scrollToItem(0, 0)
          }
        }
  }

  Box(
      modifier =
          modifier
              .fillMaxSize()
              .statusBarsPadding()
              .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTapEmptyArea() },
                    onLongPress = {},
                )
              }
              .overlayRegisterViewport(),
  ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = messageListState,
        reverseLayout = true,
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(TimelineDefaults.SameGroupMessageSpacing),
    ) {
      item(key = "BOTTOM_IME_INSET_SPACER") {
        Spacer(
            modifier =
                Modifier.fillMaxWidth().layout { measurable, constraints ->
                  val totalSpacerHeight = composerBaseHeightPx
                  val placeable =
                      measurable.measure(
                          constraints.copy(
                              minHeight = totalSpacerHeight,
                              maxHeight = totalSpacerHeight,
                          ),
                      )
                  layout(placeable.width, placeable.height) {
                    placeable.place(0, 0)
                  }
                },
        )
      }

      items(pagedItems.itemCount, key = pagedItems.itemKey { it.key }) { index ->
        when (val item = pagedItems[index]) {
          is TimelineItemUiModel.TimeGroupHeader -> {
            TimelineTimeGroupHeader(
                timestampMs = item.timestampMs,
                showDate = item.showDate,
                modifier =
                    Modifier.padding(
                        top = if (index == pagedItems.itemCount - 1) 4.dp else 16.dp,
                    ),
            )
          }

          is TimelineItemUiModel.MessageItem -> {
            val threadId = item.message.threadId
            TimelineMessageItem(
                messageItem = item.message,
                mediaPlaybackUiBridge = mediaPlaybackUiBridge,
                onShowFullScreenMessage = onShowFullScreenMessage,
                onOpenFile = onOpenFile,
                onOpenVoiceDetail = { clickedMessage ->
                  onTapEmptyArea()
                  voiceSheetFallback = clickedMessage
                  activeVoiceMessageIdRaw = clickedMessage.id.value
                },
                onShowContextMenu = { position ->
                  contextMenuState.show(item.message, position)
                },
                onQuoteClick = onJumpToQuotedMessage,
                onTagClick = onTagClick,
                onOpenThread = if (threadId != null) ({ onOpenThread(threadId) }) else null,
            )
          }

          null -> Unit
        }
      }
    }

    val composerBaseHeightDp = with(density) { composerBaseHeightPx.toDp() }
    AnimatedVisibility(
        visible = isListEmpty,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.Center).padding(bottom = composerBaseHeightDp),
    ) {
      EmptyTimelinePlaceholder()
    }
  }

  MessageContextMenu(
      contextMenuState = contextMenuState,
      onContextMenuAction = onContextMenuAction,
  )

  if (activeVoiceMessage != null) {
    VoiceDetailBottomSheet(
        message = activeVoiceMessage,
        mediaPlaybackUiBridge = mediaPlaybackUiBridge,
        onDismiss = { activeVoiceMessageIdRaw = null },
    )
  }
}
