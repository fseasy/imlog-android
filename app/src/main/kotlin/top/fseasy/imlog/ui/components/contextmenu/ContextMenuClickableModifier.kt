package top.fseasy.imlog.ui.components.contextmenu

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** 主要用于支持长按时出现的动作（用作 contextMenu 显示——当然也可以用作别的功能） */
fun Modifier.contextMenuClickable(
    onClick: (() -> Unit)? = null,
    onLongClickWithPosition: (windowOffset: IntOffset) -> Unit,
): Modifier = this then ContextMenuClickableElement(onClick, onLongClickWithPosition)

private data class ContextMenuClickableElement(
    val onClick: (() -> Unit)?,
    val onLongClickWithPosition: (IntOffset) -> Unit,
) : ModifierNodeElement<ContextMenuClickableNode>() {

  override fun create(): ContextMenuClickableNode =
      ContextMenuClickableNode(onClick, onLongClickWithPosition)

  override fun update(node: ContextMenuClickableNode) {
    node.onClick = onClick
    node.onLongClickWithPosition = onLongClickWithPosition
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "contextMenuClickable"
    properties["onClick"] = onClick
    properties["onLongClickWithPosition"] = onLongClickWithPosition
  }
}

private class ContextMenuClickableNode(
    var onClick: (() -> Unit)?,
    var onLongClickWithPosition: (IntOffset) -> Unit,
) : DelegatingNode(), PointerInputModifierNode, SemanticsModifierNode {
  override fun SemanticsPropertyReceiver.applySemantics() {
    onLongClick {
      val size = requireLayoutCoordinates().size
      val center = Offset(size.width / 2f, size.height / 2f)
      val position = resolveWindowOffset(center) ?: return@onLongClick false
      onLongClickWithPosition(position)
      true
    }
  }

  private fun resolveWindowOffset(localOffset: Offset): IntOffset? {
    if (!isAttached) return null
    val coords = requireLayoutCoordinates().takeIf { it.isAttached } ?: return null
    val windowOffset = coords.localToWindow(localOffset)
    return IntOffset(windowOffset.x.roundToInt(), windowOffset.y.roundToInt())
  }

  private val pointerInputNode =
      delegate(
          SuspendingPointerInputModifierNode {
            awaitEachGesture {
              // 不提前消费 down：当 onClick == null 时，短按可直接穿透给外层容器收起键盘
              val down = awaitFirstDown(requireUnconsumed = false)
              val longPressTimeout = viewConfiguration.longPressTimeoutMillis
              val touchSlop = viewConfiguration.touchSlop

              var childConsumed = down.isConsumed
              val completed = withTimeoutOrNull(longPressTimeout) {
                while (true) {
                  val change = awaitPointerEvent().changes.singleOrNull() ?: break
                  if (change.id != down.id ||
                      (change.position - down.position).getDistance() > touchSlop) break
                  if (change.isConsumed) childConsumed = true
                  if (!change.pressed) {
                    val tapClick = onClick
                    if (tapClick != null && !childConsumed) {
                      change.consume()
                      tapClick()
                    }
                    break
                  }
                  if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) {
                    childConsumed = true
                  }
                }
              }

              if (completed == null) {
                resolveWindowOffset(down.position)?.let(onLongClickWithPosition)

                // 在子项收到抬手前拦截，长按缩略图只打开菜单。
                while (true) {
                  val event = awaitPointerEvent(PointerEventPass.Initial)
                  val change = event.changes.firstOrNull { it.id == down.id } ?: break
                  change.consume()
                  if (!change.pressed) break
                }
              }
            }
          },
      )

  override fun onPointerEvent(
      pointerEvent: PointerEvent,
      pass: PointerEventPass,
      bounds: IntSize,
  ) {
    pointerInputNode.onPointerEvent(pointerEvent, pass, bounds)
  }

  override fun onCancelPointerInput() {
    pointerInputNode.onCancelPointerInput()
  }
}
