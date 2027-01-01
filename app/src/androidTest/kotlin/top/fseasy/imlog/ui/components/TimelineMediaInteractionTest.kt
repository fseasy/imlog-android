package top.fseasy.imlog.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import top.fseasy.imlog.features.home.conversation.timeline.item.thumbnailClick
import top.fseasy.imlog.ui.components.contextmenu.contextMenuClickable
import top.fseasy.imlog.ui.components.overlaylayout.OverlayLayout
import top.fseasy.imlog.ui.components.overlaylayout.OverlayScene
import top.fseasy.imlog.ui.components.waveform.WaveformSlider

class TimelineMediaInteractionTest {
  @get:Rule val compose = createComposeRule()

  @Test fun longPressReportsLocalTouchEvenWhenRowIsInset() {
    var touch: Offset? = null
    compose.setContent {
      Box(Modifier.padding(start = 24.dp, top = 32.dp)) {
        Box(
            Modifier.size(200.dp, 80.dp).testTag("row").contextMenuClickable(
                onLongClickWithPosition = { touch = it },
            ),
        )
      }
    }
    val position = Offset(40f, 30f)
    compose.onNodeWithTag("row").performTouchInput { longClick(position) }
    compose.runOnIdle { assertEquals(position, touch) }
  }

  @Test fun thumbnailOnlyOpensOnceAndRowRetainsLongPress() {
    var opens = 0
    var menus = 0
    compose.setContent {
      Box(
          Modifier.size(200.dp, 80.dp).testTag("row").contextMenuClickable(
              onLongClickWithPosition = { menus++ },
          ),
      ) {
        Box(Modifier.size(80.dp).thumbnailClick("media") { opens++ })
      }
    }
    val row = compose.onNodeWithTag("row")
    row.performTouchInput { click(Offset(width * 0.8f, centerY)) }
    row.performTouchInput {
      down(Offset(width * 0.1f, centerY))
      moveTo(Offset(width * 0.3f, centerY))
      up()
    }
    row.performTouchInput { longClick(Offset(width * 0.2f, centerY)) }
    row.performTouchInput { longClick(Offset(width * 0.8f, centerY)) }
    compose.runOnIdle {
      assertEquals(0, opens)
      assertEquals(2, menus)
    }
    row.performTouchInput { click(Offset(width * 0.2f, centerY)) }
    compose.runOnIdle { assertEquals(1, opens) }
  }

  @Test fun waveformIgnoresVerticalAndCancelledGesturesAndCommitsOnceOnRelease() {
    val seeks = mutableListOf<Float>()
    compose.setContent {
      WaveformSlider(
          progressProvider = { 0f },
          waveform = null,
          tintColor = Color.Blue,
          onSeek = { seeks.add(it) },
          stretchToFit = true,
          modifier = Modifier.size(200.dp, 60.dp).testTag("wave"),
      )
    }
    val wave = compose.onNodeWithTag("wave")
    wave.performTouchInput {
      down(center)
      moveTo(Offset(centerX, height * 0.9f))
      up()
      down(center)
      moveTo(Offset(width * 0.8f, centerY))
      cancel()
    }
    wave.performTouchInput {
      down(center)
      moveTo(Offset(width * 0.7f, centerY))
      moveTo(Offset(width * 0.8f, centerY))
    }
    compose.runOnIdle { assertEquals(0, seeks.size) }
    wave.performTouchInput { up() }
    compose.runOnIdle { assertEquals(0.8f, seeks.single(), 0.03f) }
  }

  @Test fun dismissNotifiesBeforeAnimationAndOnlyOnce() {
    val events = mutableListOf<String>()
    lateinit var exit: () -> Unit
    compose.setContent {
      OverlayLayout {
        OverlayScene(
            item = "video",
            itemKey = "video",
            onDismissStarted = { events.add("start") },
            onDismissFinished = { events.add("finish") },
        ) {
          exit = { dismiss() }
        }
      }
    }
    compose.runOnIdle {
      exit()
      exit()
      assertEquals(listOf("start"), events)
    }
    compose.runOnIdle { assertEquals(listOf("start", "finish"), events) }
  }
}
