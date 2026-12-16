package top.fseasy.imlog.features.home.conversation.composer2.classicstyle.voicenote

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.home.conversation.composer2.classicstyle.inputbar.ActionButtonSize

@Composable
fun VoiceNoteCenterActionButton(
    isPaused: Boolean,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme

  val buttonBgColor by
      animateColorAsState(
          targetValue =
              if (isPaused) colorScheme.secondaryContainer else colorScheme.surfaceContainerHigh,
          animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
          label = "VoiceNoteButtonBgColor",
      )

  val buttonContentColor by
      animateColorAsState(
          targetValue = if (isPaused) colorScheme.onSecondaryContainer else colorScheme.onSurface,
          animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
          label = "VoiceNoteButtonContentColor",
      )

  val borderStroke =
      if (!isPaused) {
        BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.6f))
      } else {
        null
      }

  FilledTonalButton(
      onClick = { if (isPaused) onResumeClick() else onPauseClick() },
      modifier = modifier.height(ActionButtonSize).widthIn(min = 146.dp),
      shape = RoundedCornerShape(8.dp),
      border = borderStroke,
      colors =
          ButtonDefaults.filledTonalButtonColors(
              containerColor = buttonBgColor,
              contentColor = buttonContentColor,
          ),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
  ) {
    AnimatedContent(
        targetState = isPaused,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "VoiceNoteButtonContentTransition",
    ) { paused ->
      val icon =
          if (paused) painterResource(R.drawable.icon_mic_rounded_24)
          else painterResource(R.drawable.icon_pause_rounded_nonfill_24)
      val label =
          if (paused) stringResource(R.string.composer_voice_note_btn_resume)
          else stringResource(R.string.composer_voice_note_btn_pause)
      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
            painter = icon,
            contentDescription = label,
            modifier = Modifier.size(18.dp),
        )
        Text(text = label, maxLines = 1)
      }
    }
  }
}
