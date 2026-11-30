package top.fseasy.imlog.features.home.conversation.composer

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.ui.commonmain.util.toAppMessageTimeFormat

@Composable
fun VoiceRecodingRow(
    voiceRecordingUiStateHolder: State<VoiceRecordingUiState>,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
  VoiceRecordingContent(
      voiceRecordingUiState = voiceRecordingUiStateHolder.value,
      onCancel = onCancel,
      onSend = onSend,
      modifier = modifier,
  )
}

// WhatsApp Colors
private val WhatsAppRed = Color(0xFFEA4335)
private val WhatsAppGreen = Color(0xFF00A884)

@Composable
private fun VoiceRecordingContent(
    voiceRecordingUiState: VoiceRecordingUiState,
    onCancel: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    // Optional: Pass live amplitude list (0f..1f) if your recorder exposes it
    amplitudes: List<Float> = emptyList(),
) {
  // 1. Efficient Blinking Animation (no coroutine overhead)
  val infiniteTransition = rememberInfiniteTransition(label = "RecordingPulse")
  val redDotAlpha by
      infiniteTransition.animateFloat(
          initialValue = 1f,
          targetValue = 0.2f,
          animationSpec =
              infiniteRepeatable(
                  animation = tween(durationMillis = 600, easing = FastOutSlowInEasing),
                  repeatMode = RepeatMode.Reverse,
              ),
          label = "RedDotAlpha",
      )
  Row(
      modifier =
          modifier
              .fillMaxWidth()
              .height(IntrinsicSize.Min)
              .padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Main Pill Container
    Row(
        modifier =
            Modifier.weight(1f)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Delete / Cancel Button (secondary, prefer box instead of IconButton whose minimal size is
      // 48.dp)
      Box(
          modifier =
              // 48.dp - padding(12.dp) = 36, circle clip should be fine
              Modifier.size(36.dp)
                  .clip(CircleShape)
                  .clickable(role = Role.Button, onClick = onCancel),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            imageVector = Icons.Default.Delete,
            contentDescription = stringResource(R.string.composer_delete_voice_btn_desc),
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(ComposerIconSize),
        )
      }

      // Pulsing Red Dot
      Box(modifier = Modifier.size(10.dp).alpha(redDotAlpha).background(WhatsAppRed, CircleShape))

      // Elapsed Recording Time
      Text(
          text = voiceRecordingUiState.elapsed.toAppMessageTimeFormat(),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
      )

      // Sound Wave Amplitude Visualizer
      AudioWaveVisualizer(
          modifier = Modifier.weight(1f).height(24.dp),
          amplitudes = amplitudes,
      )
    }

    // Send button. As the height bar
    IconButton(
        onClick = onSend,
        modifier =
            Modifier.size(ComposerMinActionHeight).clip(CircleShape).background(WhatsAppGreen),
    ) {
      Icon(
          imageVector = Icons.AutoMirrored.Filled.Send,
          contentDescription = stringResource(R.string.composer_send_voice_btn_desc),
          tint = Color.White,
          modifier = Modifier.size(ComposerIconSize),
      )
    }
  }
}

@Composable
private fun AudioWaveVisualizer(
    amplitudes: List<Float>,
    modifier: Modifier = Modifier,
    waveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
) {
  // Default placeholder wave bars if no real-time stream is provided
  val bars =
      amplitudes.takeLast(16).ifEmpty {
        listOf(0.2f, 0.5f, 0.8f, 0.4f, 0.9f, 0.6f, 0.3f, 0.7f, 0.5f, 0.8f, 0.4f)
      }

  Row(
      modifier = modifier,
      horizontalArrangement = Arrangement.spacedBy(2.5.dp, Alignment.End),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    bars.forEach { amplitude ->
      val normalizedHeight = (amplitude.coerceIn(0.1f, 1f) * 20).dp
      Box(
          modifier =
              Modifier.width(3.dp)
                  .height(normalizedHeight)
                  .clip(RoundedCornerShape(2.dp))
                  .background(waveColor)
      )
    }
  }
}
