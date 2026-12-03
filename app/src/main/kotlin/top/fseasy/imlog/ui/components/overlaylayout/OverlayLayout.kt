package top.fseasy.imlog.ui.components.overlaylayout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * 最顶层的入口，框定了底层的 [content] 和 顶层的 [OverlayScene]
 *
 * 其中 [overlayContent] 在 [OverlayLayoutScope] 之下，用于调用、配置 overlay 的 state.
 */
@Composable
fun <T : Any> OverlayLayout(
    activeItem: T?,
    itemKey: (T) -> Any,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit,
    content: @Composable () -> Unit,
    overlayContent: @Composable OverlayLayoutScope.(item: T) -> Unit,
) {

  /**
   * 注入 registry, 用于 content 和 overlay 层的信息共享，实现点击 content 层的元素（thumbnail） 动态变换到浮层的效果 -
   * sharedTransition, 或者说 [OverlayTransitionMode.Fade].
   * - 在 content 侧记录 source 的位置等信息——用 [Modifier.recordThumbnailBounds]
   * - 在 overlay 层，查询初始 thumbnail 的信息，计算变换、遮罩的动画。
   *
   * 如果 content 侧不绑定source，那就对应为 [OverlayTransitionMode.Geometry] mode.
   */
  val registry = remember { OverlayLayoutMetadataRegistry() }

  CompositionLocalProvider(LocalOverlayLayoutMetadataRegistry provides registry) {
    Box(modifier = modifier.fillMaxSize()) {
      // 1. 底层常规 UI
      content()

      // 2. 顶层转场浮层
      activeItem?.let { item ->
        // [overlayContent] 还在 overlayScene 之下； overlayScene 实现浮层：遮罩、浮层内容、scope、state 等
        OverlayScene(
            item = item,
            itemKey = itemKey(item),
            registry = registry,
            onDismissFinished = onDismissFinished,
            overlayContent = overlayContent,
        )
      }
    }
  }
}
