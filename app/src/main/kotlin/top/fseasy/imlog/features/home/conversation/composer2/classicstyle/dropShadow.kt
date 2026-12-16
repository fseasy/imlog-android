package top.fseasy.imlog.features.home.conversation.composer2.classicstyle

import android.graphics.BlurMaskFilter
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.dropShadow(
  shape: Shape,
  color: Color = Color.Black.copy(alpha = 0.08f), // 调淡，太浓会假
  blur: Dp = 12.dp,
  offsetY: Dp = 3.dp,
  offsetX: Dp = 0.dp,
) =
    this.drawBehind {
      val radiusPx = blur.toPx()
      if (radiusPx <= 0f) return@drawBehind

      drawIntoCanvas { canvas ->
        val paint =
            Paint().apply {
              this.color = color
              isAntiAlias = true
              nativePaint.isAntiAlias = true
              // 使用 NORMAL：中心被 Surface 遮住，外圈柔焦漫反射
              nativePaint.maskFilter = BlurMaskFilter(radiusPx, BlurMaskFilter.Blur.NORMAL)
            }

        canvas.save()
        // 偏移量
        canvas.translate(offsetX.toPx(), offsetY.toPx())

        // 关键点：将 Outline 转化为 Path 绘制
        // Android 硬件加速只对 Path 执行 BlurMaskFilter，直接画 RoundRect 会被显卡吞掉滤镜
        val path = Path()
        when (val outline = shape.createOutline(size, layoutDirection, this)) {
          is Outline.Rectangle -> path.addRect(outline.rect)
          is Outline.Rounded -> path.addRoundRect(outline.roundRect)
          is Outline.Generic -> path.addPath(outline.path)
        }

        canvas.drawPath(path, paint)
        canvas.restore()
      }
    }