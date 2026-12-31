package top.fseasy.imlog.ui.components.overlaylayout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/** 为底层缩略图和上层 [OverlayScene] 共享同一份转场坐标。子项按声明顺序叠放。 */
@Composable
fun OverlayLayout(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
  val registry = remember { OverlayLayoutMetadataRegistry() }
  CompositionLocalProvider(LocalOverlayLayoutMetadataRegistry provides registry) {
    Box(modifier = modifier.fillMaxSize()) { content() }
  }
}
