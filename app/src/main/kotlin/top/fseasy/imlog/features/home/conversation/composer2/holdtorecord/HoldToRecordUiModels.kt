package top.fseasy.imlog.features.home.conversation.composer2.holdtorecord

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.ui.theme.BackgroundDark
import top.fseasy.imlog.ui.theme.ErrorDark
import top.fseasy.imlog.ui.theme.OnErrorDark
import top.fseasy.imlog.ui.theme.OnPrimaryDark
import top.fseasy.imlog.ui.theme.OnPrimaryLight
import top.fseasy.imlog.ui.theme.OnSurfaceDark
import top.fseasy.imlog.ui.theme.OnSurfaceVariantDark
import top.fseasy.imlog.ui.theme.OutlineDark
import top.fseasy.imlog.ui.theme.PrimaryDark
import top.fseasy.imlog.ui.theme.SurfaceContainerHighDark
import kotlin.math.abs
import kotlin.math.hypot

internal object HoldToRecordOverlayDefaults {
  // 背景遮罩与磨砂容器
  val ScrimTop = BackgroundDark.copy(alpha = 0.76f)
  val ScrimBottom = BackgroundDark.copy(alpha = 0.86f)
  val GlassSurface = SurfaceContainerHighDark.copy(alpha = 0.88f)
  val GlassBorder = OutlineDark.copy(alpha = 0.35f)

  // 原点按压核心（底槽 + 呼吸环/核 + 麦克风图标）
  val OriginTrackColor = OnSurfaceDark.copy(alpha = 0.08f)
  val OriginCoreColor = PrimaryDark
  val OriginIconColor = OnPrimaryDark

  // 引用卡片与常规文本
  val QuoteAccentColor = PrimaryDark
  val QuoteTextColor = OnSurfaceVariantDark // 或 OnSurfaceDark，全卡片只用这一个正文色
  val NormalColor = OnSurfaceDark
  // 终态气泡（取消 / 锁定）
  val CancelColor = ErrorDark
  val CancelContentColor = OnErrorDark
  val LockColor = PrimaryDark
  val LockContentColor = OnPrimaryDark
  val LockRestBorderColor = OnSurfaceDark

  // 双翼扫光文案
  val ShimmerBase = OnSurfaceDark.copy(alpha = 0.62f)
  val ShimmerHighlight = OnPrimaryLight
}

@Immutable
data class RadialGeometryConfig(
    val deadZoneDp: Dp = 16.dp,
    val triggerDistanceDp: Dp = 56.dp,
    val targetDistanceDp: Dp = 96.dp,
    val bubbleRadiusDp: Dp = 48.dp,
)

@Immutable
data class RadialGeometry(
    val originPosition: Offset,
    val lockTargetPos: Offset,
    val cancelTargetDistancePx: Float,
    private val deadZonePx: Float,
    private val triggerDistPx: Float,
) {
  fun evaluate(currentPos: Offset): GestureEvaluation {
    if (currentPos == Offset.Zero) return GestureEvaluation.Idle

    val dx = currentPos.x - originPosition.x
    val dy = currentPos.y - originPosition.y
    val dist = hypot(dx, dy)
    val rawOffset = Offset(dx, dy)

    if (dist < deadZonePx) {
      return GestureEvaluation(HoldToRecordGestureIntent.Idle, 0f, rawOffset)
    }

    val absDx = abs(dx)
    val absDy = abs(dy)
    val effectiveRangePx = (triggerDistPx - deadZonePx).coerceAtLeast(1f)

    return when {
      dy < 0 && absDy > absDx -> {
        val progress = ((-dy - deadZonePx) / effectiveRangePx).coerceIn(0f, 1f)
        GestureEvaluation(HoldToRecordGestureIntent.Lock, progress, rawOffset)
      }
      dx < 0 && absDx >= absDy -> {
        val progress = ((-dx - deadZonePx) / effectiveRangePx).coerceIn(0f, 1f)
        GestureEvaluation(HoldToRecordGestureIntent.CancelLeft, progress, rawOffset)
      }
      dx > 0 && absDx >= absDy -> {
        val progress = ((dx - deadZonePx) / effectiveRangePx).coerceIn(0f, 1f)
        GestureEvaluation(HoldToRecordGestureIntent.CancelRight, progress, rawOffset)
      }
      else -> GestureEvaluation(HoldToRecordGestureIntent.Idle, 0f, rawOffset)
    }
  }

  companion object {
    fun create(
        originPosition: Offset,
        density: Density,
        config: RadialGeometryConfig = RadialGeometryConfig(),
    ): RadialGeometry {
      val targetDistPx = with(density) { config.targetDistanceDp.toPx() }
      val bubbleRadiusPx = with(density) { config.bubbleRadiusDp.toPx() }
      val deadZonePx = with(density) { config.deadZoneDp.toPx() }
      val triggerDistPx = with(density) { config.triggerDistanceDp.toPx() }

      val lockTargetPos =
          Offset(
              x = originPosition.x,
              y = (originPosition.y - targetDistPx).coerceAtLeast(bubbleRadiusPx + 40f),
          )

      return RadialGeometry(
          originPosition = originPosition,
          lockTargetPos = lockTargetPos,
          cancelTargetDistancePx = targetDistPx * 0.85f,
          deadZonePx = deadZonePx,
          triggerDistPx = triggerDistPx,
      )
    }
  }
}
