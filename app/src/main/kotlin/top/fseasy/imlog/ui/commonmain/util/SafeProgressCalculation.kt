package top.fseasy.imlog.ui.commonmain.util

import kotlin.time.Duration

fun calculateDurationProgress(
    position: Duration,
    totalDuration: Duration?,
): Float {
  if (totalDuration == null || !totalDuration.isPositive() || !totalDuration.isFinite()) {
    return 0f
  }
  val safePosition = position.coerceAtLeast(Duration.ZERO)
  return (safePosition / totalDuration).coerceIn(0.0, 1.0).toFloat()
}
