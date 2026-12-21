package top.fseasy.imlog.features.home.conversation.composer2.simplestyle

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.composer2.holdtorecord.holdToRecordGesture

@Composable
internal fun IdleThreeActionDock(
    isAttachmentActive: Boolean,
    onEnterTypingClick: () -> Unit,
    onToggleAttachmentClick: () -> Unit,
    onHoldToRecordAction: (ComposerHoldToRecordAction) -> Unit,
    modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isDark = isSystemInDarkTheme()
  val sideShape = CircleShape
  val micShape = CircleShape

  val subtleBorder =
      BorderStroke(
          width = 0.5.dp,
          color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f),
      )
  // 浅色用纯白浮起，深色用高阶炭灰浮起
  val sideBgColor = if (isDark) colorScheme.surfaceContainerHigh else colorScheme.surface
  val shadowColor = Color.Black.copy(alpha = if (isDark) 0.25f else 0.08f)

  val plusRotateAngle by
      animateFloatAsState(
          targetValue = if (isAttachmentActive) 45f else 0f,
          animationSpec = tween(durationMillis = 300, easing = LinearOutSlowInEasing),
          label = "IdlePlusRotateAngle",
      )
  val plusBgColor by
      animateColorAsState(
          targetValue = if (isAttachmentActive) colorScheme.inverseSurface else sideBgColor,
          animationSpec = tween(durationMillis = 200),
          label = "IdlePlusBgColor",
      )
  val plusContentColor by
      animateColorAsState(
          targetValue =
              if (isAttachmentActive) colorScheme.inverseOnSurface else colorScheme.onSurface,
          animationSpec = tween(durationMillis = 200),
          label = "IdlePlusContentColor",
      )

  Row(
      modifier = modifier.fillMaxWidth().padding(bottom = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // 1. 左侧：T
    Surface(
        onClick = onEnterTypingClick,
        modifier =
            Modifier.size(52.dp)
                .dropShadow(
                    shape = sideShape,
                    blur = 10.dp,
                    offsetY = 3.dp,
                    color = shadowColor,
                ),
        shape = sideShape,
        color = sideBgColor,
        contentColor = colorScheme.onSurface,
        border = subtleBorder,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Text(
            text = "T",
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
      }
    }

    // 2. 中间：🎤（稍微拉长一点到 92.dp，比例更舒展）
    Surface(
        modifier =
            Modifier.width(92.dp)
                .height(52.dp)
                .dropShadow(
                    shape = micShape,
                    blur = 12.dp,
                    offsetY = 4.dp,
                    color =
                        if (isDark) Color.Black.copy(alpha = 0.28f)
                        else colorScheme.primary.copy(alpha = 0.24f),
                )
                .holdToRecordGesture(
                    onHoldStart = {
                      onHoldToRecordAction(ComposerHoldToRecordAction.StartHoldToTalk(it))
                    },
                    onMove = {
                      onHoldToRecordAction(ComposerHoldToRecordAction.MoveHoldToTalkTouch(it))
                    },
                    onRelease = {
                      onHoldToRecordAction(ComposerHoldToRecordAction.ReleaseHoldToTalk(it))
                    },
                ),
        shape = micShape,
        color = colorScheme.primary,
        contentColor = colorScheme.onPrimary,
    ) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(
            painter = painterResource(R.drawable.icon_mic_rounded_24),
            contentDescription = stringResource(R.string.composer_bar_btn_hold_to_record_label),
            modifier = Modifier.size(24.dp),
        )
      }
    }

    // 3. 右侧：+
    Surface(
        onClick = onToggleAttachmentClick,
        modifier =
            Modifier.size(52.dp)
                .dropShadow(
                    shape = sideShape,
                    blur = 10.dp,
                    offsetY = 3.dp,
                    color = shadowColor,
                ),
        shape = sideShape,
        color = plusBgColor,
        contentColor = plusContentColor,
        border = if (isAttachmentActive) null else subtleBorder,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription =
                stringResource(
                    if (isAttachmentActive) R.string.composer_bar_btn_hide_attachment_panel
                    else R.string.composer_bar_btn_show_attachment_panel,
                ),
            modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = plusRotateAngle },
        )
      }
    }
  }
}
