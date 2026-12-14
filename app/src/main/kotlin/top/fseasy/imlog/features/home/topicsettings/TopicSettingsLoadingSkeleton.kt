package top.fseasy.imlog.features.home.topicsettings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

@Composable
internal fun TopicSettingsLoadingSkeleton(
    modifier: Modifier = Modifier,
    showDelayMillis: Long = 150L,
) {
  var visible by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(showDelayMillis.milliseconds)
    visible = true
  }

  AnimatedVisibility(
      visible = visible,
      enter = fadeIn(),
      exit = fadeOut(),
  ) {
    val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // 模拟头像 + 标题骨架
      Spacer(modifier = Modifier.height(8.dp))
      Box(modifier = Modifier.size(84.dp).clip(CircleShape).background(placeholderColor))
      Box(
          modifier =
              Modifier.width(120.dp)
                  .height(22.dp)
                  .clip(RoundedCornerShape(6.dp))
                  .background(placeholderColor),
      )
      Spacer(modifier = Modifier.height(4.dp))

      // 模拟设置卡片骨架
      Box(
          modifier =
              Modifier.fillMaxWidth()
                  .height(128.dp)
                  .clip(RoundedCornerShape(16.dp))
                  .background(placeholderColor),
      )
      Box(
          modifier =
              Modifier.fillMaxWidth()
                  .height(128.dp)
                  .clip(RoundedCornerShape(16.dp))
                  .background(placeholderColor),
      )
    }
  }
}
