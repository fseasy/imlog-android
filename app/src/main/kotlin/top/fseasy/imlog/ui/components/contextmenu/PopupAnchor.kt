package top.fseasy.imlog.ui.components.contextmenu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import kotlin.math.roundToInt

@Stable
class PopupAnchor {
  internal var coordinatesProvider: (() -> LayoutCoordinates?)? = null

  /** 未裁剪的布局原点，便于在窗口大小变化后还原按下位置。 */
  internal fun originInWindow(): IntOffset? {
    val origin = coordinatesProvider?.invoke()?.localToWindow(Offset.Zero) ?: return null
    return IntOffset(origin.x.roundToInt(), origin.y.roundToInt())
  }

  internal fun windowBounds(): IntRect? {
    val bounds = coordinatesProvider?.invoke()?.boundsInWindow() ?: return null
    return IntRect(
        bounds.left.roundToInt(), bounds.top.roundToInt(),
        bounds.right.roundToInt(), bounds.bottom.roundToInt(),
    )
  }

  /** Get the Center position of the current anchor, in Window Coordinator */
  fun centerInWindow(): IntOffset {
    val coords = coordinatesProvider?.invoke() ?: return IntOffset.Zero
    val pos =
        coords.localToWindow(
            Offset(coords.size.width / 2f, coords.size.height / 2f),
        )
    return IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
  }
}

@Composable fun rememberPopupAnchor(): PopupAnchor = remember { PopupAnchor() }

fun Modifier.popupAnchor(anchor: PopupAnchor): Modifier = this then PopupAnchorElement(anchor)

private data class PopupAnchorElement(
    val anchor: PopupAnchor,
) : ModifierNodeElement<PopupAnchorNode>() {

  override fun create(): PopupAnchorNode = PopupAnchorNode(anchor)

  override fun update(node: PopupAnchorNode) {
    node.bind(anchor)
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "popupAnchor"
    properties["anchor"] = anchor
  }
}

private class PopupAnchorNode(
    private var anchor: PopupAnchor,
) : Modifier.Node() {

  private val coordinatesProvider: () -> LayoutCoordinates? = {
    if (!isAttached) null else requireLayoutCoordinates().takeIf { it.isAttached }
  }

  fun bind(newAnchor: PopupAnchor) {
    if (anchor !== newAnchor) {
      if (anchor.coordinatesProvider === coordinatesProvider) {
        anchor.coordinatesProvider = null
      }
      anchor = newAnchor
    }
    anchor.coordinatesProvider = coordinatesProvider
  }

  override fun onAttach() {
    anchor.coordinatesProvider = coordinatesProvider
  }

  override fun onDetach() {
    if (anchor.coordinatesProvider === coordinatesProvider) {
      anchor.coordinatesProvider = null
    }
  }
}
