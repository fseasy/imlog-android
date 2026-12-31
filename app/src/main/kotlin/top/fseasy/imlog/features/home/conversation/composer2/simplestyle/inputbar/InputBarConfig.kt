package top.fseasy.imlog.features.home.conversation.composer2.simplestyle.inputbar

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

internal val ComposerBarMinHeight = 62.dp
internal const val EXPAND_LINE_THRESHOLD = 5 // 出现「展开编辑」按钮时的行数阈值
internal val ComposerTextBaseStyle
  @Composable get() = MaterialTheme.typography.bodyLarge
