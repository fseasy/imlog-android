package top.fseasy.imlog.ui.components.waveform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.time.Duration
import top.fseasy.imlog.ui.commonmain.util.calculateDurationProgress

@Composable
fun rememberProgressProvider(
    progressProvider: () -> Duration,
    totalDuration: Duration?,
): () -> Float =
    remember(progressProvider, totalDuration) {
      { calculateDurationProgress(progressProvider(), totalDuration) }
    }
