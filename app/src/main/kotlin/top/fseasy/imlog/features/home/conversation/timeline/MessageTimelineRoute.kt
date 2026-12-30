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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.MessageAction
import top.fseasy.imlog.features.home.conversation.timeline.contextmenu.MessageContextMenu
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineDefaults
import top.fseasy.imlog.features.home.conversation.timeline.item.TimelineMessageItem
import top.fseasy.imlog.ui.components.contextmenu.rememberContextMenuState
import top.fseasy.imlog.ui.components.overlaylayout.overlayRegisterViewport

private const val COMPOSER_GAP_DP = 8
private const val FIRST_HEADER_TOP_DP = 4
private const val DATE_GROUP_GAP_DP = 24
private const val TIME_GROUP_GAP_DP = 18
private const val HEADER_TO_CONTENT_GAP_DP = 6
private const val SAME_GROUP_MESSAGE_SPACING_DP = 10

@Composable
fun MessageTimelineRoute(
    topicId: TopicId,
    userId: UserId,
    composerPadding: PaddingValues,
    onTapEmptyArea: () -> Unit,
    onDragList: () -> Unit,
    onAction: (MessageAction) -> Unit,
    pauseAutoFollow: Boolean,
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
      composerPadding = composerPadding,
      onTapEmptyArea = onTapEmptyArea,
      onDragList = onDragList,
      mediaPlaybackUiBridge = mediaPlaybackUiBridge,
      onAction = onAction,
      pauseAutoFollow = pauseAutoFollow,
      onOpenThread = onOpenThread,
      onTagClick = onTagClick,
      modifier = modifier,
  )
}

@Composable
fun TimelineContent(
    pagedItems: LazyPagingItems<TimelineItemUiModel>,
    composerPadding: PaddingValues,
    onTapEmptyArea: () -> Unit,
    onDragList: () -> Unit,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    onAction: (MessageAction) -> Unit,
    pauseAutoFollow: Boolean,
    modifier: Modifier = Modifier,
    topicKey: String = "",
    onOpenThread: (String) -> Unit = {},
    onTagClick: (String) -> Unit = {},
) {
  val messageListState = rememberLazyListState()
  val paused by rememberUpdatedState(pauseAutoFollow)
  val coroutineScope = rememberCoroutineScope()

  val currentOnTapEmptyArea by rememberUpdatedState(onTapEmptyArea)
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
            if (!paused && (isOwnMessage || !isViewingHistory)) {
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

  val onJumpToQuotedMessage: (MessageId) -> Unit = { targetMessageId ->
    val snapshot = pagedItems.itemSnapshotList
    val snapshotIndex =
        snapshot.items.indexOfFirst {
          it is TimelineItemUiModel.MessageItem && it.message.id == targetMessageId
        }
    if (snapshotIndex >= 0) {
      coroutineScope.launch {
        // +1 补偿索引 0 的 BOTTOM_IME_INSET_SPACER
        messageListState.animateScrollToItem(snapshot.placeholdersBefore + snapshotIndex + 1)
      }
    }
  }

  Box(
      modifier =
          modifier
              .fillMaxSize()
              .pointerInput(Unit) {
                detectTapGestures(onTap = { currentOnTapEmptyArea() }, onLongPress = {})
              }
              .overlayRegisterViewport(),
  ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = messageListState,
        reverseLayout = true,
        // TOP -> make sure ure it lays in top when few messages
        verticalArrangement = Arrangement.Top,
        contentPadding = PaddingValues(vertical = TimelineDefaults.LIST_EDGE_PADDING_DP.dp),
    ) {
      item(key = "BOTTOM_IME_INSET_SPACER") {
        Spacer(
            modifier = Modifier.fillMaxWidth().padding(composerPadding).height(COMPOSER_GAP_DP.dp),
        )
      }

      items(
          count = pagedItems.itemCount,
          key = pagedItems.itemKey { it.key },
          contentType =
              pagedItems.itemContentType { item ->
                when (item) {
                  is TimelineItemUiModel.TimeGroupHeader -> item::class
                  is TimelineItemUiModel.MessageItem -> item.message.content::class
                }
              },
      ) { index ->
        val item = pagedItems[index] ?: return@items
        // 倒序下屏幕上方是 index + 1。peek 仅读当前快照，不为计算间距触发翻页。
        val older = if (index + 1 < pagedItems.itemCount) pagedItems.peek(index + 1) else null
        val spacing = Modifier.padding(top = gapAbove(item, older))
        when (item) {
          is TimelineItemUiModel.TimeGroupHeader -> {
            TimelineTimeGroupHeader(
                timestampMs = item.timestampMs,
                showDate = item.showDate,
                modifier = spacing,
            )
          }
          is TimelineItemUiModel.MessageItem -> {
            val threadId = item.message.threadId
            TimelineMessageItem(
                messageItem = item.message,
                modifier = spacing,
                mediaPlaybackUiBridge = mediaPlaybackUiBridge,
                onAction = onAction,
                onShowContextMenu = { position ->
                  contextMenuState.show(item.message, position)
                },
                onQuoteClick = onJumpToQuotedMessage,
                onTagClick = onTagClick,
                onOpenThread = if (threadId != null) ({ onOpenThread(threadId) }) else null,
            )
          }
        }
      }
    }

    AnimatedVisibility(
        visible = isListEmpty,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.Center).padding(composerPadding),
    ) {
      EmptyTimelinePlaceholder()
    }
  }

  MessageContextMenu(contextMenuState, onAction)
}

/** DESC + reverseLayout 下，older 是屏幕上方的邻居。每个 item 只负责自己上方的间距。 */
private fun gapAbove(item: TimelineItemUiModel, older: TimelineItemUiModel?): Dp =
    when (item) {
      is TimelineItemUiModel.TimeGroupHeader ->
          when {
            older == null -> FIRST_HEADER_TOP_DP.dp
            item.showDate -> DATE_GROUP_GAP_DP.dp
            else -> TIME_GROUP_GAP_DP.dp
          }
      is TimelineItemUiModel.MessageItem ->
          when (older) {
            is TimelineItemUiModel.TimeGroupHeader -> HEADER_TO_CONTENT_GAP_DP.dp
            is TimelineItemUiModel.MessageItem -> SAME_GROUP_MESSAGE_SPACING_DP.dp
            null -> 0.dp
          }
    }
