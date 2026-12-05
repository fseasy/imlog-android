package top.fseasy.imlog.features.home.conversation.composer2.classicstyle.inputbar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.ComposerBarAction

/** 右侧按钮行为组合 */
@Composable
internal fun ComposerActionArea(
    hasSendableContent: Boolean,
    textFieldLineCount: Int,
    isHoldToRecordMode: Boolean,
    isAttachmentActive: Boolean,
    onComposerBarAction: (ComposerBarAction) -> Unit,
    modifier: Modifier = Modifier,
) {
  val keyboardController = LocalSoftwareKeyboardController.current
  val attachmentRotateAngle by
      animateFloatAsState(
          targetValue = if (isAttachmentActive) 45f else 0f,
          animationSpec =
              tween(
                  durationMillis = 380, // Make it slow
                  easing = LinearOutSlowInEasing,
              ),
          label = "attachmentRotateAngle",
      )

  var currentHeightPx by remember { mutableIntStateOf(0) }

  val density = LocalDensity.current
  val composerBarInitialHeightPx =
      remember(density) {
        with(density) { ComposerBarMinHeight.roundToPx() }
      }

  val isContainerExpanded by remember {
    // +2px 容差，防止浮点计算精度抖动
    derivedStateOf { currentHeightPx > (composerBarInitialHeightPx + 2) }
  }

  val shouldShowExpandButton = textFieldLineCount >= EXPAND_LINE_THRESHOLD

  Row(
      modifier = modifier.fillMaxHeight().onSizeChanged { currentHeightPx = it.height },
      verticalAlignment = Alignment.CenterVertically,
  ) {
    AnimatedContent(
        targetState = hasSendableContent,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "composerActionButtons",
    ) { canSend ->
      if (canSend) {
        Column(
            modifier = Modifier.fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement =
                when {
                  // 1. 出现两个按钮：顶底拉开
                  shouldShowExpandButton -> Arrangement.SpaceBetween
                  // 2. 多行撑高：沉底，跟随最后一行文字
                  isContainerExpanded -> Arrangement.Bottom
                  // 3. 单行：绝对垂直居中
                  else -> Arrangement.Center
                },
        ) {
          // 顶部全屏按钮（按需渲染）
          if (shouldShowExpandButton) {
            CircularIconButton(onClick = {}, borderColor = null) {
              Icon(
                  imageVector = Icons.Rounded.Face,
                  contentDescription = stringResource(R.string.composer_bar_btn_expand_desc),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(ActionIconSize),
              )
            }
          }

          CircularIconButton(
              onClick = { onComposerBarAction(ComposerBarAction.LogEntry) },
              backgroundColor = MaterialTheme.colorScheme.primary,
          ) {
            Icon(
                painter = painterResource(R.drawable.icon_arrow_upward_alt_24px),
                contentDescription = stringResource(R.string.composer_send_btn_desc),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(ActionIconSize),
            )
          }
        }
      } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          // 切换语音 / 键盘
          CircularIconButton(
              onClick = {
                val willBeHoldToRecord = !isHoldToRecordMode
                if (willBeHoldToRecord) {
                  // do side effect directly
                  keyboardController?.hide()
                }
                onComposerBarAction(ComposerBarAction.ToggleHoldToRecordMode)
              },
              borderColor = MaterialTheme.colorScheme.outline,
          ) {
            val iconRes =
                if (isHoldToRecordMode) R.drawable.icon_keyboard_keys_24px_refactor
                else R.drawable.icon_hold_to_record_24px_scaled
            val descriptionRes =
                if (isHoldToRecordMode) R.string.composer_bar_btn_toggle_to_default_desc
                else R.string.composer_bar_btn_toggle_to_hold_to_record_desc
            Icon(
                painter = painterResource(iconRes),
                contentDescription = stringResource(descriptionRes),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(ActionIconSize),
            )
          }

          // 附件展开/收起按钮
          CircularIconButton(
              onClick = { onComposerBarAction(ComposerBarAction.ToggleAttachment) },
              borderColor = MaterialTheme.colorScheme.outline,
          ) {
            val descriptionRes =
                if (isAttachmentActive) R.string.composer_bar_btn_hide_attachment_panel
                else R.string.composer_bar_btn_show_attachment_panel
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(descriptionRes),
                tint = MaterialTheme.colorScheme.onSurface,
                // 2. 核心性能优化：在 graphicsLayer 中旋转，走 Draw 阶段，不触发组件 Recompose
                modifier =
                    Modifier.size(ActionIconSize).graphicsLayer {
                      rotationZ = attachmentRotateAngle
                    },
            )
          }
        }
      }
    }
  }
}
