package top.fseasy.imlog.ui.components.gesture

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput

/** 用于定义背景（非内容区）的 tap, double tap 行为 */
@Composable
fun Modifier.onUnconsumedTap(
    key: Any? = Unit,
    onTap: (() -> Unit)? = null,
    onDoubleTap: ((Offset) -> Unit)? = null,
): Modifier {
  val latestOnTap by rememberUpdatedState(onTap)
  val latestOnDoubleTap by rememberUpdatedState(onDoubleTap)
  val hasTap = onTap != null
  val hasDoubleTap = onDoubleTap != null

  return this.pointerInput(key, hasTap, hasDoubleTap) {
    detectTapGestures(
        onTap = if (hasTap) ({ latestOnTap?.invoke() }) else null,
        onDoubleTap = if (hasDoubleTap) ({ offset -> latestOnDoubleTap?.invoke(offset) }) else null,
    )
  }
}
