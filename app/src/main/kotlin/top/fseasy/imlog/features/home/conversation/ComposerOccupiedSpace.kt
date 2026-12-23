package top.fseasy.imlog.features.home.conversation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val INITIAL_COMPOSER_HEIGHT_DP = 60

@Stable
class ComposerOccupiedSpace(
    private val density: Density,
    initialHeightPx: Int,
) : PaddingValues by PaddingValues(0.dp) {

  private val heightPx = mutableIntStateOf(initialHeightPx)

  fun updateHeightPx(height: Int) {
    heightPx.intValue = height
  }

  /**
   * 延迟到实际计算 padding 时读取高度。
   *
   * 配合 Modifier.padding(PaddingValues) 使用， 避免 IME 动画期间触发上层组件重组。
   */
  override fun calculateBottomPadding(): Dp =
      with(density) {
        heightPx.intValue.toDp()
      }
}

@Composable
fun rememberComposerOccupiedSpace(): ComposerOccupiedSpace {
  val density = LocalDensity.current

  return remember(density) {
    ComposerOccupiedSpace(
        density = density,
        initialHeightPx =
            with(density) {
              INITIAL_COMPOSER_HEIGHT_DP.dp.roundToPx()
            },
    )
  }
}
