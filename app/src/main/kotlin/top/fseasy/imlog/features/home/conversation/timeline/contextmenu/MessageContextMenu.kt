package top.fseasy.imlog.features.home.conversation.timeline.contextmenu

import android.content.ClipData
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.fseasy.imlog.R
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.features.home.conversation.ContextMenuAction
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.item.BUBBLE_MAX_WIDTH_IN_DP
import top.fseasy.imlog.features.home.conversation.timeline.item.TextMessageTypograph
import top.fseasy.imlog.ui.components.contextmenu.ContextMenuItem
import top.fseasy.imlog.ui.components.contextmenu.ContextMenuState
import top.fseasy.imlog.ui.components.contextmenu.VerticalContextMenu
import top.fseasy.imlog.ui.util.rememberPx

/** @param contextMenuState define it in the parent component */
@Composable
fun MessageContextMenu(
    contextMenuState: ContextMenuState<TimelineMessageUiModel>,
    onContextMenuAction: (ContextMenuAction) -> Unit,
) {
  val clipboard = LocalClipboard.current
  val coroutineScope = rememberCoroutineScope()
  var textSelectionBottomSheetPayload by rememberSaveable { mutableStateOf<String?>(null) }

  val textMessageContentLineCalculator = rememberTextMessageLineCalculator()

  VerticalContextMenu(
      contextMenuState,
      items = { item ->
        listOf(
            ContextMenuItem(
                title = stringResource(R.string.term_copy),
                iconVector = ImageVector.vectorResource(R.drawable.icon_content_copy),
                isDestructive = false,
                isApplicable = { item.content is MessageContent.Text },
                onClick = {
                  val fullText = item.content as? MessageContent.Text ?: return@ContextMenuItem
                  coroutineScope.launch {
                    clipboard.setClipEntry(
                        ClipEntry(ClipData.newPlainText("copyMessageFullText", fullText.text)),
                    )
                  }
                },
            ),
            ContextMenuItem(
                title = stringResource(R.string.term_select_text),
                iconVector = ImageVector.vectorResource(R.drawable.icon_text_select_start),
                isDestructive = false,
                isApplicable = { item.content is MessageContent.Text },
                onClick = {
                  val fullText =
                      (item.content as? MessageContent.Text)?.text ?: return@ContextMenuItem
                  val lineCount = textMessageContentLineCalculator(fullText)
                  if (lineCount > MIN_LINES_FOR_FULL_SCREEN_TEXT_SELECTION) {
                    onContextMenuAction(
                        ContextMenuAction.ShowFullScreenTextSelection(
                            messageId = item.id,
                            text = fullText,
                        ),
                    )
                  } else {
                    textSelectionBottomSheetPayload = fullText
                  }
                },
            ),
            ContextMenuItem(
                title = stringResource(R.string.term_quote),
                iconVector = ImageVector.vectorResource(R.drawable.icon_format_quote_rounded_24),
                isDestructive = false,
                isApplicable = { true }, // applies all
                onClick = { onContextMenuAction(ContextMenuAction.Quote(item.id)) },
            ),
        )
      },
      focusable = false,
  )

  // Text-Selection Bottom Sheet (for Context Menu action)
  // -- Assign to `val` to enable smart cast
  val currentTextSelectionBottomSheetPayload = textSelectionBottomSheetPayload
  if (!currentTextSelectionBottomSheetPayload.isNullOrEmpty()) {
    KermitLoggers.ui.w { "Now show bottom sheet!" }
    MessageTextSelectionBottomSheet(
        text = currentTextSelectionBottomSheetPayload,
        onDismiss = { textSelectionBottomSheetPayload = null },
    )
  }
}

/**
 * Measure text lines that rendered in message text bubble. Used to decide how to render
 * text-selection: bottom-sheet or fullscreen
 *
 * We previously want to directly get the bubble height, but it needs more changes. This way is more
 * decoupled and should just work.
 */
@Composable
fun rememberTextMessageLineCalculator(): (String) -> Int {
  val textMeasurer = rememberTextMeasurer()
  val maxWidthPx = BUBBLE_MAX_WIDTH_IN_DP.dp.rememberPx()
  val style = TextMessageTypograph

  return remember(textMeasurer, maxWidthPx, style) {
    { text: String ->
      textMeasurer
          .measure(
              text = AnnotatedString(text),
              style = style,
              constraints = Constraints(maxWidth = maxWidthPx),
          )
          .lineCount
    }
  }
}

private const val MIN_LINES_FOR_FULL_SCREEN_TEXT_SELECTION = 10
