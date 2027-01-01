package top.fseasy.imlog.features.home.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.features.home.getPinListItemResource
import top.fseasy.imlog.ui.commonmain.LocalCurrentUserId
import top.fseasy.imlog.ui.components.contextmenu.ContextMenuItem
import top.fseasy.imlog.ui.components.contextmenu.VerticalContextMenu
import top.fseasy.imlog.ui.components.contextmenu.contextMenuClickable
import top.fseasy.imlog.ui.components.contextmenu.rememberContextMenuState
import top.fseasy.imlog.ui.util.ObserveAsEvents
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun HomeTopicList(
    onClickTopic: (TopicId) -> Unit,
    onClickTopicSetting: (TopicId) -> Unit,
    onClickCreateTopic: () -> Unit,
    onShowSnackbar: suspend (String) -> Unit,
    modifier: Modifier = Modifier,
    userId: UserId = LocalCurrentUserId.current,
    viewModel: HomeTopicListViewModel =
        hiltViewModel(
            creationCallback = { factory: HomeTopicListViewModel.Factory ->
              factory.create(userId.value)
            },
        ),
) {
  val topicsState by viewModel.topicListUiStateFlow.collectAsStateWithLifecycle()
  val resources = LocalResources.current

  ObserveAsEvents(viewModel.uiEvent, viewModel) { event ->
    when (event) {
      is HomeTopicUiEvent.ShowError -> onShowSnackbar(event.error.toMessage(resources))
    }
  }

  TopicItemListDispatcher(
      topicsState = topicsState,
      onClickTopic = onClickTopic,
      onTogglePin = viewModel::pinTopic,
      onClickTopicSetting = onClickTopicSetting,
      onClickCreateTopic = onClickCreateTopic,
      modifier = modifier,
  )
}

@Composable
private fun TopicItemListDispatcher(
    topicsState: HomeTopicListUiState,
    onClickTopic: (TopicId) -> Unit,
    onTogglePin: (TopicId, Boolean) -> Unit,
    onClickTopicSetting: (TopicId) -> Unit,
    onClickCreateTopic: () -> Unit,
    modifier: Modifier = Modifier,
) {
  when {
    topicsState.loading -> HomeTopicListSkeleton(modifier = modifier)
    topicsState.topics.isEmpty() ->
        HomeTopicEmptyState(onClickCreateTopic = onClickCreateTopic, modifier = modifier)
    else ->
        TopicItemListContent(
            topics = topicsState.topics,
            onClickTopic = onClickTopic,
            onTogglePin = onTogglePin,
            onClickTopicSetting = onClickTopicSetting,
            modifier = modifier,
        )
  }
}

/** 前 150ms 保持留白，消灭本地 DB 秒开时的首帧闪烁；真慢时再淡入骨架列表 */
@Composable
private fun HomeTopicListSkeleton(
    modifier: Modifier = Modifier,
    showDelayMillis: Long = 150L,
) {
  var visible by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(showDelayMillis.milliseconds)
    visible = true
  }

  AnimatedVisibility(
      visible = visible,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = modifier.fillMaxSize(),
  ) {
    val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
      repeat(6) { index ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(modifier = Modifier.size(52.dp).clip(CircleShape).background(placeholderColor))
          Spacer(modifier = Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Box(
                  modifier =
                      Modifier.fillMaxWidth(if (index % 2 == 0) 0.42f else 0.55f)
                          .height(16.dp)
                          .clip(RoundedCornerShape(4.dp))
                          .background(placeholderColor),
              )
              Box(
                  modifier =
                      Modifier.width(36.dp)
                          .height(12.dp)
                          .clip(RoundedCornerShape(4.dp))
                          .background(placeholderColor),
              )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier =
                    Modifier.fillMaxWidth(if (index % 2 == 0) 0.72f else 0.6f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(placeholderColor),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun HomeTopicEmptyState(
    onClickCreateTopic: () -> Unit,
    modifier: Modifier = Modifier,
) {
  Column(
      modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
      verticalArrangement = Arrangement.Center,
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
        text = stringResource(R.string.topic_list_empty_text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(16.dp))
    FilledTonalButton(onClick = onClickCreateTopic) {
      Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(stringResource(R.string.home_screen_more_options_menu_item_create_topic))
    }
  }
}

@Composable
internal fun TopicItemListContent(
    topics: List<HomeTopicUiModel>,
    onClickTopic: (TopicId) -> Unit,
    onTogglePin: (TopicId, Boolean) -> Unit,
    onClickTopicSetting: (TopicId) -> Unit,
    modifier: Modifier = Modifier,
) {
  val contextMenuState = rememberContextMenuState<HomeTopicUiModel>()
  val listState = rememberLazyListState()

  LaunchedEffect(listState.isScrollInProgress) {
    if (listState.isScrollInProgress) {
      contextMenuState.dismiss()
    }
  }

  LazyColumn(
      modifier = modifier.fillMaxSize(),
      contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
      state = listState,
  ) {
    items(topics, key = { it.id.value }) { topic ->
      Column {
        HomeTopicListItem(
            topic = topic,
            modifier =
                Modifier.contextMenuClickable(
                    onClick = { onClickTopic(topic.id) },
                    onLongClickWithPosition = { position ->
                      contextMenuState.show(topic, localToWindow(position).round())
                    },
                ),
        )
        // IM 经典的头像右对齐缩进分割线，列表层次感更清晰
        HorizontalDivider(
            modifier = Modifier.padding(start = 82.dp, end = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        )
      }
    }
  }

  VerticalContextMenu(
      state = contextMenuState,
      items = { currentTopic ->
        val pinRes = getPinListItemResource(currentTopic.isPinned)
        listOf(
            ContextMenuItem(
                title = stringResource(pinRes.buttonStringRes),
                iconVector = ImageVector.vectorResource(pinRes.iconRes),
                isDestructive = false,
                onClick = { onTogglePin(currentTopic.id, currentTopic.isPinned) },
            ),
            ContextMenuItem(
                title = stringResource(R.string.btn_setting),
                iconVector = Icons.Default.Settings,
                isDestructive = false,
                onClick = { onClickTopicSetting(currentTopic.id) },
            ),
        )
      },
  )
}
