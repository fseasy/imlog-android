package top.fseasy.imlog.features.home.conversation.messagepresentation.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.components.CircularIconButton

@Composable
internal fun MessageEditorLayout(
    title: String,
    hint: String?,
    isError: Boolean,
    saving: Boolean,
    canSave: Boolean,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
  BoxWithConstraints(Modifier.fillMaxWidth().imePadding().semantics { paneTitle = title }) {
    // 按窗口扣除输入法后的空间决定布局，避免面板随内容增高时反复切换。
    val compact = maxHeight < 248.dp
    val sideActions = compact && (maxWidth >= 360.dp || maxHeight < 152.dp)
    val inset = when {
      !compact -> 12.dp
      maxHeight >= 112.dp -> 8.dp
      else -> 4.dp
    }
    val stackIcons = maxHeight - inset * 2 >= 96.dp
    val hintHeight = minOf(48.dp, maxHeight / 4)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = inset),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(Modifier.weight(1f)) {
        if (!compact) {
          Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              textAlign = TextAlign.Center,
              modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
          )
        }
        // 操作换位时保留输入组件及其焦点。优先测量操作和提示，剩余高度交给内容区。
        content(Modifier.fillMaxWidth().weight(1f, fill = false))
        if (!sideActions || hint != null) {
          Row(
              Modifier.fillMaxWidth().padding(top = if (compact) 4.dp else 8.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
              verticalAlignment = Alignment.CenterVertically,
          ) {
            if (hint != null) {
              Text(
                  text = hint,
                  style = MaterialTheme.typography.bodySmall,
                  color = if (isError) MaterialTheme.colorScheme.error
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.weight(1f).heightIn(max = hintHeight)
                      .verticalScroll(rememberScrollState()),
              )
            }
            if (!sideActions) {
              TextButton(onClick = onCancel, enabled = !saving) {
                Text(stringResource(R.string.btn_cancel))
              }
              Button(onClick = onSave, enabled = canSave, modifier = Modifier.widthIn(min = 80.dp)) {
                if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.btn_save))
              }
            }
          }
        }
      }
      if (sideActions) {
        val actions = @Composable { EditorIcons(saving, canSave, onCancel, onSave) }
        if (stackIcons) Column { actions() }
        else Row { actions() }
      }
    }
  }
}

@Composable
private fun EditorIcons(saving: Boolean, canSave: Boolean, onCancel: () -> Unit, onSave: () -> Unit) {
  val colors = MaterialTheme.colorScheme
  val disabled = colors.onSurface.copy(alpha = 0.38f)
  CircularIconButton(onClick = onCancel, enabled = !saving, modifier = Modifier.size(48.dp)) {
    Icon(
        Icons.Rounded.Close,
        contentDescription = stringResource(R.string.btn_cancel),
        tint = if (saving) disabled else colors.onSurfaceVariant,
        modifier = Modifier.size(22.dp),
    )
  }
  CircularIconButton(
      onClick = onSave,
      enabled = canSave,
      modifier = Modifier.size(48.dp),
      backgroundColor = if (canSave) colors.primary else colors.onSurface.copy(alpha = 0.12f),
  ) {
    if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    else Icon(
        Icons.Rounded.Check,
        contentDescription = stringResource(R.string.btn_save),
        tint = if (canSave) colors.onPrimary else disabled,
        modifier = Modifier.size(22.dp),
    )
  }
}
