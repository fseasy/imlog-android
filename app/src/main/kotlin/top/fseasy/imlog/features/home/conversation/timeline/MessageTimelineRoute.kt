package top.fseasy.imlog.features.home.conversation.timeline

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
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
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.features.home.conversation.ContextMenuAction
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.OpenFileAction
import top.fseasy.imlog.features.home.conversation.ShowFullScreenAction
import top.fseasy.imlog.features.home.conversation.timeline.card.MessageCard
import top.fseasy.imlog.features.home.conversation.timeline.card.ThreadStackPosition
import top.fseasy.imlog.features.home.conversation.timeline.contextmenu.MessageContextMenu
import top.fseasy.imlog.ui.components.contextmenu.rememberContextMenuState
import top.fseasy.imlog.ui.components.overlaylayout.overlayRegisterViewport

@Composable
fun MessageTimelineRoute(
    topicId: TopicId,
    userId: UserId,
    composerBaseHeightPx: Int, // TODO: 可以传入一个 state? provider? 现在 Int 会导致高度改变时会依旧重组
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
          factory.create(
              userIdRaw = userId.value,
              topicIdRaw = topicId.value,
          )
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
    composerBaseHeightPx: Int, // 传入输入框无键盘时的基准像素高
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

  // Clear focus & inputMode when user drag timeline list
  val currentOnDragList by rememberUpdatedState(onDragList)
  LaunchedEffect(messageListState) {
    messageListState.interactionSource.interactions.collect { interaction ->
      if (interaction is DragInteraction.Start) {
        currentOnDragList()
      }
    }
  }

  // 绑定 topicKey，防止切换 Topic 时残留 上一会话 的 lastSeenMessageKey
  var lastSeenMessageKey by rememberSaveable(topicKey) { mutableStateOf<String?>(null) }

  // Scroll to latest message if getting new and user isn't in history viewing.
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
            val historyMessageNumThreshold = 2
            val isViewingHistory =
                messageListState.firstVisibleItemIndex >= historyMessageNumThreshold
            val isOwnMessage = latestItem.message.sender.isOwn()
            if (isOwnMessage || !isViewingHistory) {
              val longDistanceMessageNumThreshold = 6
              if (messageListState.firstVisibleItemIndex >= longDistanceMessageNumThreshold) {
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

  val density = LocalDensity.current
  val imeInsets = WindowInsets.ime

  // 1. 如果在最底部，键盘弹起瞬间吸底
  val isAtBottom by remember {
    derivedStateOf { messageListState.firstVisibleItemIndex <= 1 }
  }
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
              // NOTE: only padding status bar! don't pad for navigation bar
              .statusBarsPadding()
              .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                      onTapEmptyArea()
                    },
                    // 必须声明：阻止任何未消费的长按手势回退触发 onTap
                    onLongPress = {},
                )
              }
              .overlayRegisterViewport(),
  ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = messageListState,
        // items are ordered in time DESC, reverse will make latest message show in bottom
        reverseLayout = true,
        contentPadding = PaddingValues(16.dp),
    ) {
      // =========================================================================
      // 【核心武器】：占位 Spacer
      // 在 reverseLayout = true 下，第一个声明的 item 位于屏幕的最物理底端！
      // 它的高度 = 输入框基础高度 + 键盘实时高度。
      // 它像一块隐形的砖头，把所有真实消息垫在输入框和键盘上方！
      // =========================================================================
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

      // Key must be savable in bundle => primitive String does
      items(pagedItems.itemCount, key = pagedItems.itemKey { it.key }) { index ->
        when (val item = pagedItems[index]) {
          is TimelineItemUiModel.DateSeparator -> {
            TimelineItemDateDivider(
                separatingDateMs = item.separatingDateMs,
                modifier =
                    Modifier.padding(
                        top = if (index == pagedItems.itemCount - 1) 0.dp else 12.dp,
                        bottom = if (index == 0) 12.dp else 0.dp,
                    ),
            )
          }

          is TimelineItemUiModel.MessageItem -> {
            // TODO: 后续 TimelineMessageUiModel 新增 threadId 后，替换为 item.message.threadId
            val threadId: String? = null

            // 注意 reverseLayout = true：
            // index + 1 在屏幕上方（更早的消息），index - 1 在屏幕下方（更新的消息）
            // 使用 peek() 读取相邻项，避免误触发 Paging 预加载
            val olderAbove =
                if (index + 1 < pagedItems.itemCount) {
                  pagedItems.peek(index + 1) as? TimelineItemUiModel.MessageItem
                } else {
                  null
                }
            val newerBelow =
                if (index > 0) {
                  pagedItems.peek(index - 1) as? TimelineItemUiModel.MessageItem
                } else {
                  null
                }

            // TODO: 同步替换 olderAbove / newerBelow 的 threadId 读取
            val olderThreadId: String? = olderAbove?.let { null }
            val newerThreadId: String? = newerBelow?.let { null }

            val sameThreadAbove = threadId != null && olderThreadId == threadId
            val sameThreadBelow = threadId != null && newerThreadId == threadId

            val stackPosition =
                when {
                  sameThreadAbove && sameThreadBelow -> ThreadStackPosition.MIDDLE
                  !sameThreadAbove && sameThreadBelow -> ThreadStackPosition.TOP
                  sameThreadAbove && !sameThreadBelow -> ThreadStackPosition.BOTTOM
                  else -> ThreadStackPosition.STANDALONE
                }

            val topGap =
                when {
                  index == pagedItems.itemCount - 1 -> 0.dp
                  sameThreadAbove -> 2.dp // Thread 组内紧密叠放
                  else -> 12.dp // 独立消息/组间正常留白
                }
            val bottomGap = if (index == 0) 12.dp else 0.dp

            // Thread 片段的底部条目统一提供 <view full> 入口（独立片段或连续片段最后一条）
            val showThreadViewFull = threadId != null && !sameThreadBelow

            MessageCard(
                messageItem = item.message,
                mediaPlaybackUiBridge = mediaPlaybackUiBridge,
                onShowFullScreenMessage = onShowFullScreenMessage,
                onOpenFile = onOpenFile,
                onShowContextMenu = { position ->
                  contextMenuState.show(item.message, position)
                },
                threadStackPosition = stackPosition,
                showThreadViewFull = showThreadViewFull,
                onOpenThread = if (threadId != null) ({ onOpenThread(threadId) }) else null,
                onTagClick = onTagClick,
                modifier = Modifier.padding(top = topGap, bottom = bottomGap),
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
      contextMenuState,
      onContextMenuAction = onContextMenuAction,
  )
}
