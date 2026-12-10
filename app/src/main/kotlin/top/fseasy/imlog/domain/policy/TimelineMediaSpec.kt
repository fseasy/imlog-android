package top.fseasy.imlog.domain.policy

import kotlin.math.roundToInt
import top.fseasy.imlog.domain.model.AppImageFormat

/** 时间线媒体展示与缩略图生成的单一数据源（SSOT）。 修改气泡尺寸或宽高比限制时，缩略图目标像素会自动同步调整。 */
object TimelineMediaSpec {
  const val BUBBLE_MIN_WIDTH_DP = 40
  const val BUBBLE_MAX_WIDTH_DP = 220
  const val BUBBLE_MIN_HEIGHT_DP = 40
  const val BUBBLE_MAX_HEIGHT_DP = 300

  const val MIN_ASPECT_RATIO = 0.5f
  const val MAX_ASPECT_RATIO = 2.5f

  /** 目标屏幕密度倍率（3.2x 可覆盖绝大多数 1080p/3x 及部分高分屏而无需放大） */
  private const val THUMBNAIL_DENSITY_SCALE = 3.2f
  const val THUMBNAIL_MAX_LONG_EDGE_PX = 2048

  val thumbnailMaxWidthPx: Int = (BUBBLE_MAX_WIDTH_DP * THUMBNAIL_DENSITY_SCALE).toEvenPx() // 704
  val thumbnailMaxHeightPx: Int = (BUBBLE_MAX_HEIGHT_DP * THUMBNAIL_DENSITY_SCALE).toEvenPx() // 960

  /**
   * 极端比例下（如长截图被 MIN_ASPECT_RATIO 截断成 150.dp x 300.dp）， 气泡短边最小可达的值，用来防止 ContentScale.Crop 二次放大发糊。
   */
  val thumbnailMinShortEdgePx: Int =
      (maxOf(
              BUBBLE_MAX_HEIGHT_DP * MIN_ASPECT_RATIO,
              BUBBLE_MAX_WIDTH_DP / MAX_ASPECT_RATIO,
          ) * THUMBNAIL_DENSITY_SCALE)
          .toEvenPx() // 480

  const val THUMBNAIL_COMPRESS_QUALITY = 85
  val thumbnailCompressFormat = AppImageFormat.Webp
}

fun Float.toEvenPx(): Int {
  val v = roundToInt()
  return maxOf(2, if (v % 2 == 0) v else v - 1)
}

fun Double.toEvenPx() = toFloat().toEvenPx()