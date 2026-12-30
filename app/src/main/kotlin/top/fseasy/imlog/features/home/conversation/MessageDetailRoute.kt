package top.fseasy.imlog.features.home.conversation

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.delay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.take
import top.fseasy.imlog.R
import top.fseasy.imlog.common.ObserveResult
import top.fseasy.imlog.domain.model.message.AsrTranscript
import top.fseasy.imlog.domain.model.message.MessageDetail
import top.fseasy.imlog.domain.model.message.MessageId

@Composable
internal fun MessageDetailRoute(
    session: MessageSession,
    target: MessagePresentation,
    dismiss: () -> Unit,
    content: @Composable (MessageDetail) -> Unit,
) {
  val editor = session.editor
  if (editor != null) {
    MessageEditorSheet(editor, { session.save(editor) }, dismiss)
    return
  }
  var attempt by remember(session, target) { mutableIntStateOf(0) }
  val result = key(session, target, attempt) {
    val flow = remember {
      val source = session.detail(target)
      if (target.destination.field != null || target.destination == Destination.Reader) source.take(1)
      else source
    }
    flow.collectAsStateWithLifecycle(initialValue = null).value
  }
  when (result) {
    null -> {
      // 本地读取通常只需一帧，延迟显示进度指示。Sheet 加载期间仍拦截底层交互。
      var slow by remember(target) { mutableStateOf(false) }
      LaunchedEffect(target) {
        delay(180)
        slow = true
      }
      if (slow || !target.destination.fullScreen) {
        Dialog(onDismissRequest = dismiss) { if (slow) CircularProgressIndicator() }
      }
    }
    is ObserveResult.Error -> AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.message_load_failed)) },
        confirmButton = { TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.btn_retry)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.btn_cancel)) } },
    )
    is ObserveResult.Success -> {
      val detail = result.data
      when {
        detail == null || !target.accepts(detail, session.user) -> LaunchedEffect(target) { dismiss() }
        target.destination.field != null -> LaunchedEffect(target) { session.startEditing(target, detail) }
        else -> content(detail)
      }
    }
  }
}

internal sealed interface TranscriptState {
  data object Loading : TranscriptState
  data object Empty : TranscriptState
  data class Ready(val transcript: AsrTranscript) : TranscriptState
  data class Failed(val retry: () -> Unit) : TranscriptState
}

@Composable
internal fun MessageSession.transcriptState(id: MessageId): TranscriptState = key(this, id) {
  var attempt by remember { mutableIntStateOf(0) }
  key(attempt) {
    val result = remember { transcript(id) }.collectAsStateWithLifecycle(initialValue = null).value
    when (result) {
      null -> TranscriptState.Loading
      is ObserveResult.Error -> TranscriptState.Failed { attempt++ }
      is ObserveResult.Success -> result.data?.let { TranscriptState.Ready(it) } ?: TranscriptState.Empty
    }
  }
}
