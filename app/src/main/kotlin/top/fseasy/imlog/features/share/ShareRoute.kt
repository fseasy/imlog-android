package top.fseasy.imlog.features.share

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.ui.components.avatar.TopicAvatarImage

@Composable
internal fun ShareRoute(
    userId: UserId,
    share: IncomingShare,
    finish: () -> Unit,
    onOpenTopic: (TopicId) -> Unit,
    viewModel: ShareViewModel = hiltViewModel(key = userId.value),
) {
  val context = LocalContext.current
  val focus = LocalFocusManager.current
  val topics by remember(userId) { viewModel.observeTopics(userId) }
      .collectAsStateWithLifecycle(initialValue = null)
  var selected by rememberSaveable(userId) { mutableStateOf<String?>(null) }
  var text by rememberSaveable(userId) { mutableStateOf(share.text) }
  var openTopic by rememberSaveable(userId) { mutableStateOf(false) }
  val target = topics?.find { it.id.value == selected }
  val state = viewModel.state
  val busy = state.busy
  BackHandler(enabled = busy) {}
  LaunchedEffect(state) {
    if (state is SaveState.Saved) {
      Toast.makeText(context, R.string.share_saved, Toast.LENGTH_SHORT).show()
      state.topicToOpen?.let(onOpenTopic) ?: finish()
    }
  }

  Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
    Text(
        stringResource(R.string.share_title),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(vertical = 16.dp),
    )
    LazyColumn(Modifier.weight(1f).selectableGroup()) {
      if (share.images.isNotEmpty()) {
        item {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(share.images) { image ->
              AsyncImage(
                  model = image.value,
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(88.dp).clip(MaterialTheme.shapes.medium),
              )
            }
          }
        }
      }
      item {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = {
              val label = if (share.images.isEmpty()) R.string.share_text else R.string.share_note
              Text(stringResource(label))
            },
            maxLines = 4,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        )
      }
      if (topics == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
      if (topics?.isEmpty() == true) item { Text(stringResource(R.string.share_empty)) }
      items(topics.orEmpty(), key = { it.id.value }) { topic ->
        val checked = selected == topic.id.value
        ListItem(
            leadingContent = { TopicAvatarImage(topic.avatarModel, Modifier.size(40.dp), null) },
            trailingContent = { RadioButton(checked, onClick = null, enabled = !busy) },
            modifier = Modifier.selectable(checked, enabled = !busy, role = Role.RadioButton) {
              focus.clearFocus()
              selected = topic.id.value
            },
        ) {
          Text(topic.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
    }
    if (state == SaveState.Failed) {
      Text(stringResource(R.string.share_failed), color = MaterialTheme.colorScheme.error)
    }
    Row(
        modifier =
            Modifier.fillMaxWidth().toggleable(
                value = openTopic,
                enabled = !busy,
                role = Role.Checkbox,
                onValueChange = { openTopic = it },
            ).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Checkbox(checked = openTopic, onCheckedChange = null, enabled = !busy)
      Text(stringResource(R.string.share_open_topic))
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
      TextButton(onClick = finish, enabled = !busy) { Text(stringResource(R.string.btn_cancel)) }
      Button(
          enabled = !busy && target != null && (share.images.isNotEmpty() || text.isNotBlank()),
          onClick = {
            focus.clearFocus()
            target?.let { viewModel.save(userId, it.id, share.copy(text = text), openTopic) }
          },
      ) { Text(stringResource(R.string.share_save)) }
    }
  }
}
