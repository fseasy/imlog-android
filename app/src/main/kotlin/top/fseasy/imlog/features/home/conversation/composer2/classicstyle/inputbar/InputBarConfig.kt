package top.fseasy.imlog.features.home.conversation.composer2.classicstyle.inputbar

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

internal val ComposerBarMinHeight = 62.dp
internal const val EXPAND_LINE_THRESHOLD = 5 // 出现「展开编辑」按钮时的行数阈值
internal val ActionButtonSize = 30.dp // 按钮外径
internal val ActionIconSize = 24.dp // 图标尺寸（保证充足内部留白）
internal val ActionBorderWidth = 1.5.dp // 增强黑色外框粗细感
internal val ComposerTextBaseStyle
  @Composable get() = MaterialTheme.typography.bodyLarge
