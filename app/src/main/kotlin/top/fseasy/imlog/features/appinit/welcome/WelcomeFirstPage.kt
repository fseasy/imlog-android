package top.fseasy.imlog.features.appinit.welcome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.appinit.AppInitEditorialPageLayout
import top.fseasy.imlog.features.appinit.EditorialEaseOut

@Composable
internal fun WelcomeFirstPage(
    onNextPageClick: () -> Unit,
) {
  var revealed by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { revealed = true }

  val dividerWidth by
      animateDpAsState(
          targetValue = if (revealed) 28.dp else 0.dp,
          animationSpec = tween(durationMillis = 480, delayMillis = 320, easing = EditorialEaseOut),
          label = "IntroDividerWidth",
      )

  AppInitEditorialPageLayout(
      dividerWidth = dividerWidth,
      upperContent = {
        AnimatedVisibility(
            visible = revealed,
            enter =
                fadeIn(tween(520, easing = EditorialEaseOut)) +
                    slideInVertically(tween(520, easing = EditorialEaseOut)) { it / 10 },
        ) {
          Text(
              text = stringResource(R.string.signinup_signin_intro_line1),
              style =
                  MaterialTheme.typography.bodyLarge.copy(
                      fontFamily = FontFamily.Serif,
                      fontSize = 17.sp,
                      lineHeight = 28.sp,
                      fontWeight = FontWeight.Normal,
                  ),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Start,
          )
        }
      },
      lowerContent = {
        AnimatedVisibility(
            visible = revealed,
            enter =
                fadeIn(tween(580, delayMillis = 450, easing = EditorialEaseOut)) +
                    slideInVertically(tween(580, delayMillis = 450, easing = EditorialEaseOut)) {
                      it / 10
                    },
        ) {
          Text(
              text = stringResource(R.string.signinup_signin_intro_line2),
              style =
                  MaterialTheme.typography.headlineMedium.copy(
                      fontSize = 26.sp,
                      lineHeight = 36.sp,
                      fontWeight = FontWeight.SemiBold,
                      letterSpacing = (-0.3).sp,
                  ),
              color = MaterialTheme.colorScheme.onBackground,
              textAlign = TextAlign.Start,
          )
        }
      },
      footerContent = {
        AnimatedVisibility(
            visible = revealed,
            enter = fadeIn(tween(450, delayMillis = 950, easing = EditorialEaseOut)),
        ) {
          NextPageHintButton(onClick = onNextPageClick)
        }
      },
  )
}

@Composable
private fun NextPageHintButton(onClick: () -> Unit) {
  val infiniteTransition = rememberInfiniteTransition(label = "ArrowNudge")
  val arrowOffsetX by
      infiniteTransition.animateFloat(
          initialValue = 0f,
          targetValue = 4f,
          animationSpec =
              infiniteRepeatable(
                  animation = tween(durationMillis = 1200, easing = EditorialEaseOut),
                  repeatMode = RepeatMode.Reverse,
              ),
          label = "ArrowOffsetX",
      )

  Surface(
      onClick = onClick,
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Box(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
          contentDescription = stringResource(R.string.welcome_btn_next),
          tint = MaterialTheme.colorScheme.primary,
          modifier =
              Modifier.size(18.dp).offset {
                IntOffset(arrowOffsetX.dp.roundToPx(), 0)
              },
      )
    }
  }
}
