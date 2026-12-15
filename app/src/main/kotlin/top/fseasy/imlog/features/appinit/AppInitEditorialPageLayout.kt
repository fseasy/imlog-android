package top.fseasy.imlog.features.appinit

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val EditorialEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
internal fun Modifier.appInitAmbientBackground(): Modifier {
  val ambient = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f)
  return this.background(
      Brush.radialGradient(
          colors = listOf(ambient, Color.Transparent),
          radius = 1000f,
      ),
  )
}

/** 整个 AppInit 引导流（选择目录 + 两屏欢迎）共享的编辑感母版骨架 */
@Composable
internal fun AppInitEditorialPageLayout(
    upperContent: @Composable ColumnScope.() -> Unit,
    lowerContent: @Composable ColumnScope.() -> Unit,
    footerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dividerWidth: Dp = 28.dp,
) {
  Column(
      modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 36.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
      Column(
          modifier = Modifier.widthIn(max = 316.dp).fillMaxWidth(),
          horizontalAlignment = Alignment.Start,
      ) {
        upperContent()

        Spacer(modifier = Modifier.height(22.dp))

        Box(
            modifier =
                Modifier.width(dividerWidth)
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
        )

        Spacer(modifier = Modifier.height(22.dp))

        lowerContent()
      }
    }

    Box(
        modifier = Modifier.widthIn(max = 316.dp).fillMaxWidth().defaultMinSize(minHeight = 76.dp),
        contentAlignment = Alignment.Center,
    ) {
      footerContent()
    }
  }
}
