package top.fseasy.imlog.features.home.conversation.timeline.item

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.aspectRatioOrNull
import top.fseasy.imlog.domain.policy.TimelineMediaSpec
import top.fseasy.imlog.ui.components.overlaylayout.recordThumbnailBounds

const val BUBBLE_MEDIA_INNER_CORNER_DP = TimelineDefaults.CARD_CORNER_DP

/** clickable 负责短按和无障碍动作。滑动时只取消点击，不消费列表的移动事件。 */
internal fun Modifier.thumbnailClick(label: String, open: () -> Unit): Modifier =
    pointerInput(Unit) {
      awaitEachGesture {
        val down = awaitFirstDown(pass = PointerEventPass.Initial)
        val bounds = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
        var moved = down.position !in bounds
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.firstOrNull { it.id == down.id } ?: break
          if (event.changes.size > 1 ||
              (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
            moved = true
          }
          if (!change.pressed) {
            if (moved || change.position !in bounds) change.consume()
            break
          }
        }
      }
    }.clickable(onClickLabel = label, role = Role.Button, onClick = open)

@Composable
fun MediaThumbnailContent(
    content: MessageContent.WithDimension,
    coilCacheKey: String,
    overlayItemKey: String,
    modifier: Modifier = Modifier,
    overlayContent: (@Composable BoxScope.() -> Unit)? = null,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val mediaSize =
      remember(content.width, content.height, density) {
        calculateIMMediaSize(content.width, content.height, density)
      }
  val radius = BUBBLE_MEDIA_INNER_CORNER_DP.dp
  val imageRequest =
      remember(content.thumbnailPath, context, coilCacheKey) {
        // placeholderMemoryCacheKey 用于切换数据时临时顶替，防闪烁。
        ImageRequest.Builder(context)
            .data(content.thumbnailPath)
            .memoryCacheKey(coilCacheKey)
            .placeholderMemoryCacheKey(coilCacheKey)
            .build()
      }
  Box(
      modifier = modifier.size(mediaSize).clip(RoundedCornerShape(radius)),
      contentAlignment = Alignment.Center,
  ) {
    AsyncImage(
        model = imageRequest,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier =
            Modifier.fillMaxSize()
                .recordThumbnailBounds(
                    overlayItemKey,
                    cornerRadius = radius,
                    aspectRatio = content.aspectRatioOrNull(),
                ),
        fallback = painterResource(R.drawable.icon_broken_image),
        error = painterResource(R.drawable.icon_error),
    )
    overlayContent?.invoke(this)
  }
}

fun calculateIMMediaSize(
    srcWidthPx: Int?,
    srcHeightPx: Int?,
    density: Density,
    minWidth: Dp = TimelineMediaSpec.BUBBLE_MIN_WIDTH_DP.dp,
    maxWidth: Dp = TimelineMediaSpec.BUBBLE_MAX_WIDTH_DP.dp,
    minHeight: Dp = TimelineMediaSpec.BUBBLE_MIN_HEIGHT_DP.dp,
    maxHeight: Dp = TimelineMediaSpec.BUBBLE_MAX_HEIGHT_DP.dp,
    minRatio: Float = TimelineMediaSpec.MIN_ASPECT_RATIO,
    maxRatio: Float = TimelineMediaSpec.MAX_ASPECT_RATIO,
): DpSize {
  if (srcWidthPx == null || srcWidthPx <= 0 || srcHeightPx == null || srcHeightPx <= 0) {
    return DpSize(minWidth, minHeight)
  }
  val originalWidthDp = with(density) { srcWidthPx.toDp() }
  val originalHeightDp = with(density) { srcHeightPx.toDp() }

  // 1. 先限制极端宽高比，得到受控的基准尺寸。
  val rawRatio = srcWidthPx.toFloat() / srcHeightPx
  val (baseWidth, baseHeight) =
      when {
        rawRatio < minRatio -> originalHeightDp * minRatio to originalHeightDp // 太高 → 以高度为基准拉宽
        rawRatio > maxRatio -> originalWidthDp to originalWidthDp / maxRatio // 太宽 → 以宽度为基准拉高
        else -> originalWidthDp to originalHeightDp
      }
  // 2. 优先保持原尺寸，超出 max 再缩小，不足 min 再放大。
  val scaleDown = minOf(maxWidth / baseWidth, maxHeight / baseHeight, 1f)
  val scaledW = baseWidth * scaleDown
  val scaledH = baseHeight * scaleDown
  val scaleUp = maxOf(1f, minWidth / scaledW, minHeight / scaledH)

  // 3. coerceIn 作为安全兜底，极端情况下可能轻微破坏比例。
  return DpSize(
      (scaledW * scaleUp).coerceIn(minWidth, maxWidth),
      (scaledH * scaleUp).coerceIn(minHeight, maxHeight),
  )
}
