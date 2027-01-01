package top.fseasy.imlog.features.home.conversation.timeline.contextmenu

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.Destination
import top.fseasy.imlog.features.home.conversation.MessageAction
import top.fseasy.imlog.features.home.conversation.MessagePresentation
import top.fseasy.imlog.features.home.conversation.menuActions
import top.fseasy.imlog.features.home.conversation.timeline.TimelineContentNoteUiModel
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiModel
import top.fseasy.imlog.ui.components.contextmenu.ContextMenuItem
import top.fseasy.imlog.ui.components.contextmenu.VerticalListMenuPositionProvider
import top.fseasy.imlog.ui.components.contextmenu.VerticalMenuPopup

private sealed interface MenuState {
  data object Hidden : MenuState
  data class Open(val touch: IntOffset) : MenuState
  data object Fading : MenuState
}

@Composable
internal fun MessageContextMenu(
    item: TimelineMessageUiModel,
    onAction: (MessageAction) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (showMenu: (IntOffset) -> Unit) -> Unit,
) {
  val keyboard = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current
  var state by remember(item.id) { mutableStateOf<MenuState>(MenuState.Hidden) }

  // Popup 与消息共用父布局。只保存行内触点，IME 动画期间由 Popup 按最新行位置定位。
  val row = modifier.messageMenuHighlight(state) {
    if (state == MenuState.Fading) state = MenuState.Hidden
  }
  Box(row) {
    content { position ->
      state = MenuState.Open(position)
      keyboard?.hide()
      focusManager.clearFocus()
    }
    (state as? MenuState.Open)?.let { menu ->
      VerticalMenuPopup(
          position = remember(menu) { VerticalListMenuPositionProvider { it.topLeft + menu.touch } },
          dismiss = { state = MenuState.Fading },
          focusable = false,
      ) {
        messageMenuItems(
            actions = item.menuActions(),
            hasCaption = item.note is TimelineContentNoteUiModel.Caption,
            onAction = onAction,
        )
      }
    }
  }
}

@Composable
private fun Modifier.messageMenuHighlight(state: MenuState, onFaded: () -> Unit): Modifier {
  if (state == MenuState.Hidden) return this

  val visible = state is MenuState.Open
  val color = MaterialTheme.colorScheme.primary
  val alpha by animateFloatAsState(
      targetValue = if (visible) 0.10f else 0f,
      animationSpec = if (visible) snap() else tween(150),
      label = "MessageMenuHighlight",
      finishedListener = { if (it == 0f) onFaded() },
  )
  return drawBehind {
    if (alpha <= 0f) return@drawBehind
    // 借用行间留白绘制，不改变消息尺寸、触控范围和菜单锚点。
    val inset = 8.dp.toPx()
    val outset = 4.dp.toPx()
    drawRoundRect(
        color = color,
        alpha = alpha,
        topLeft = Offset(inset, -outset),
        size = Size(size.width - 2 * inset, size.height + 2 * outset),
        cornerRadius = CornerRadius(12.dp.toPx()),
    )
  }
}

/** 阅读页与卡片共用操作、图标和顺序。阅读页在原地切换选区。 */
@Composable
internal fun messageMenuItems(
    actions: List<MessageAction>,
    hasCaption: Boolean = false,
    readerSelecting: Boolean? = null,
    onAction: (MessageAction) -> Unit,
): List<ContextMenuItem> = actions.map { action ->
  val (label, icon) = when (action) {
    is MessageAction.Copy -> {
      val title = if (readerSelecting == null) R.string.term_copy else R.string.timeline_copy_all
      title to R.drawable.icon_content_copy
    }
    is MessageAction.Quote -> R.string.term_quote to R.drawable.icon_format_quote_rounded_24
    is MessagePresentation -> when (action.destination) {
      Destination.Reader -> {
        val title = if (readerSelecting == true) R.string.term_deselect else R.string.term_select_text
        title to R.drawable.icon_text_select_start
      }
      Destination.Playback -> R.string.message_transcript to R.drawable.icon_graphic_eq_rounded_24
      Destination.EditBody -> R.string.edit_message_body to R.drawable.icon_description
      Destination.Rename -> R.string.rename_message_file to R.drawable.icon_description
      Destination.EditCaption -> {
        val title = if (hasCaption) R.string.edit_message_caption else R.string.add_message_caption
        title to R.drawable.icon_description
      }
      else -> error("Card action in menu")
    }
    is MessageAction.OpenFile -> error("Card action in menu")
  }
  ContextMenuItem(stringResource(label), ImageVector.vectorResource(icon)) { onAction(action) }
}
