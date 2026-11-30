package top.fseasy.imlog.domain.util

fun kotlin.time.Duration?.safeDivision(duration: kotlin.time.Duration): Float {
  return if (this == null || duration == kotlin.time.Duration.ZERO) {
    0f
  } else {
    (this / duration).toFloat()
  }
}
