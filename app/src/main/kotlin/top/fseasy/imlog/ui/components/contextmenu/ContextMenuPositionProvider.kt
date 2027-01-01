package top.fseasy.imlog.ui.components.contextmenu

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider

// 1. 适合【横向气泡菜单】的定位器（居中对齐手指，优先在上方，触顶翻转到下方）
class HorizontalBubbleMenuPositionProvider(
    private val touchOffset: IntOffset,
    private val margin: Int = 20,
) : PopupPositionProvider {
  override fun calculatePosition(
      anchorBounds: IntRect,
      windowSize: IntSize,
      layoutDirection: LayoutDirection,
      popupContentSize: IntSize,
  ): IntOffset {
    val maxX = (windowSize.width - popupContentSize.width - 16).coerceAtLeast(16)
    val x = (touchOffset.x - popupContentSize.width / 2).coerceIn(16, maxX)
    val y =
        if (touchOffset.y - popupContentSize.height - margin >= 16) {
          touchOffset.y - popupContentSize.height - margin // 上方
        } else {
          touchOffset.y + margin // 下方
        }
    return IntOffset(x, y)
  }
}

// 2. 适合【会话列表纵向菜单】的定位器（左/右对齐手指，优先在下方，触底翻转到上方）
class VerticalListMenuPositionProvider(
    private val margin: Int = 10,
    private val touchPosition: (IntRect) -> IntOffset,
) : PopupPositionProvider {
  override fun calculatePosition(
      anchorBounds: IntRect,
      windowSize: IntSize,
      layoutDirection: LayoutDirection,
      popupContentSize: IntSize,
  ): IntOffset {
    val touchOffset = touchPosition(anchorBounds)
    val x =
        if (touchOffset.x + popupContentSize.width <= windowSize.width - 16) {
              touchOffset.x
            } else {
              touchOffset.x - popupContentSize.width
            }
            .coerceAtLeast(16)

    val y =
        if (touchOffset.y + popupContentSize.height + margin <= windowSize.height - 16) {
              touchOffset.y + margin // 下方
            } else {
              touchOffset.y - popupContentSize.height - margin // 向上翻转
            }
            .coerceAtLeast(16)

    return IntOffset(x, y)
  }
}

/** 固定按钮菜单与按钮尾端对齐。优先向下，空间不足时选择更宽裕的一侧。 */
internal class ButtonMenuPositionProvider(
    private val anchor: PopupAnchor,
    private val inset: Int,
) : PopupPositionProvider {
  override fun calculatePosition(
      anchorBounds: IntRect,
      windowSize: IntSize,
      layoutDirection: LayoutDirection,
      popupContentSize: IntSize,
  ): IntOffset {
    val bounds = anchor.windowBounds() ?: anchorBounds
    val x = if (layoutDirection == LayoutDirection.Ltr) bounds.right - popupContentSize.width
        else bounds.left
    val below = windowSize.height - bounds.bottom
    val y = if (below >= popupContentSize.height + inset || below >= bounds.top) bounds.bottom
        else bounds.top - popupContentSize.height
    val maxX = (windowSize.width - popupContentSize.width - inset).coerceAtLeast(inset)
    val maxY = (windowSize.height - popupContentSize.height - inset).coerceAtLeast(inset)
    return IntOffset(x.coerceIn(inset, maxX), y.coerceIn(inset, maxY))
  }
}
