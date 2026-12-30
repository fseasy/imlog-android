package top.fseasy.imlog.features.home.conversation.timeline.contextmenu

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.Destination
import top.fseasy.imlog.features.home.conversation.MessageAction
import top.fseasy.imlog.features.home.conversation.MessagePresentation
import top.fseasy.imlog.features.home.conversation.menuActions
import top.fseasy.imlog.features.home.conversation.timeline.TimelineContentNoteUiModel
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiModel
import top.fseasy.imlog.ui.components.contextmenu.ContextMenuItem
import top.fseasy.imlog.ui.components.contextmenu.ContextMenuState
import top.fseasy.imlog.ui.components.contextmenu.VerticalContextMenu

@Composable
fun MessageContextMenu(
    contextMenuState: ContextMenuState<TimelineMessageUiModel>,
    onAction: (MessageAction) -> Unit,
) {
  VerticalContextMenu(
      contextMenuState,
      items = { item ->
        item.menuActions().map { action ->
          val (label, icon) = when (action) {
            is MessageAction.Copy -> R.string.term_copy to R.drawable.icon_content_copy
            is MessageAction.Quote -> R.string.term_quote to R.drawable.icon_format_quote_rounded_24
            is MessagePresentation -> when (action.destination) {
              Destination.Reader -> R.string.term_select_text to R.drawable.icon_text_select_start
              Destination.Playback -> R.string.message_transcript to R.drawable.icon_graphic_eq_rounded_24
              Destination.EditBody -> R.string.edit_message_body to R.drawable.icon_description
              Destination.Rename -> R.string.rename_message_file to R.drawable.icon_description
              Destination.EditCaption -> {
                val title = if (item.note is TimelineContentNoteUiModel.Caption)
                    R.string.edit_message_caption else R.string.add_message_caption
                title to R.drawable.icon_description
              }
              else -> error("Card action in menu")
            }
            is MessageAction.OpenFile -> error("Card action in menu")
          }
          ContextMenuItem(stringResource(label), ImageVector.vectorResource(icon)) { onAction(action) }
        }
      },
      focusable = false,
  )
}
