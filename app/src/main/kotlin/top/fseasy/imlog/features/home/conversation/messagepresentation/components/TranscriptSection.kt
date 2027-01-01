package top.fseasy.imlog.features.home.conversation.messagepresentation.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.messagepresentation.TranscriptState
import top.fseasy.imlog.features.home.conversation.timeline.item.readerBlocks
import top.fseasy.imlog.ui.components.StaticDurationText

/** 让音频标题、控件与转写共用滚动区，横屏也能读到最后一段。 */
@Composable
internal fun TranscriptSection(
    state: TranscriptState,
    seek: (Duration) -> Unit,
    seekEnabled: Boolean,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
) {
  val transcript = (state as? TranscriptState.Ready)?.transcript
  var segments by rememberSaveable { mutableStateOf(false) }
  val showSegments = segments && !transcript?.segments.isNullOrEmpty()
  val blocks = remember(transcript?.fullText) { transcript?.fullText?.readerBlocks().orEmpty() }
  LazyColumn(modifier.fillMaxWidth()) {
    if (header != null) item { header() }
    when (state) {
      TranscriptState.Empty -> Unit
      TranscriptState.Loading -> item { Text(stringResource(R.string.common_ui_text_loading_dots)) }
      is TranscriptState.Failed -> item {
        TextButton(onClick = state.retry) {
          Text(stringResource(R.string.transcript_load_failed) + " " + stringResource(R.string.btn_retry))
        }
      }
      is TranscriptState.Ready -> {
        if (state.transcript.segments.isNotEmpty()) item {
          TextButton(onClick = { segments = !segments }) {
            Text(stringResource(if (showSegments) R.string.message_transcript else R.string.transcript_segments))
          }
        }
        if (showSegments) {
          items(state.transcript.segments) { segment ->
            Row(Modifier.fillMaxWidth().clickable(enabled = seekEnabled) { seek(segment.startTime) }.padding(vertical = 12.dp)) {
              StaticDurationText(segment.startTime, MaterialTheme.typography.bodyMedium, MaterialTheme.colorScheme.primary)
              Text(segment.text, Modifier.padding(start = 12.dp))
            }
          }
        } else {
          items(blocks) { block -> SelectionContainer { Text(block) } }
        }
      }
    }
  }
}
