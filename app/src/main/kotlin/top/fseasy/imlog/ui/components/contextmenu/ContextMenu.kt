package top.fseasy.imlog.ui.components.contextmenu

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import top.fseasy.imlog.R

data class ContextMenuItem(
    val title: String,
    val iconVector: ImageVector? = null,
    val isDestructive: Boolean = false,
    // Building `ContextMenuItem` will pass the Message, so it doesn't need any param
    val isApplicable: () -> Boolean = { true },
    val onClick: () -> Unit,
)

/**
 * Vertical Context Menu.
 *
 * Usage:
 *
 * 1. in the top/parent component, define a [ContextMenuState]
 *
 *    ```
 *    val contextMenuState = remeberContextMenuState<UiModel>()
 *    ```
 * 2. In the top/parent component, define this menu:
 *    ```
 *    VerticalContextMenu(
 *      state = contextMenuState,
 *      items = { currentModel ->
 *        listOf(
 *          ContextMenuItem(....)
 *        )
 *      }
 *    )
 *    ```
 *
 * @param focusable if focusable, will request focus automatically, which'll affect the IME state.
 * @see top.fseasy.imlog.features.home.main.HomeTopicList TopicItemListContent
 */
@Composable
fun <T> VerticalContextMenu(
    state: ContextMenuState<T>,
    items: @Composable (target: T) -> List<ContextMenuItem>,
    modifier: Modifier = Modifier,
    focusable: Boolean = true,
) {
  val currentTarget = state.target ?: return

  if (!focusable) {
    // Dismiss menu when IME state change
    // 统一防御：只要键盘状态发生任何改变（关->开 或 开->关），直接关掉菜单，防止位置在底部窗口 size 变化后不再对齐
    val isImeVisible = WindowInsets.isImeVisible
    val wasImeOpenAtStart = remember(state.target) { isImeVisible }
    LaunchedEffect(isImeVisible) {
      if (isImeVisible != wasImeOpenAtStart) {
        state.dismiss()
      }
    }
  }

  BackHandler(enabled = !focusable) {
    state.dismiss()
  }

  VerticalMenuPopup(
      position = VerticalListMenuPositionProvider(state.position),
      dismiss = state::dismiss,
      focusable = focusable,
      modifier = modifier,
  ) { items(currentTarget) }
}

/** 只在点击后创建菜单项。按钮保留标准触控区域，图标与标题栏返回键等大。 */
@Composable
fun MoreContextMenuButton(
    modifier: Modifier = Modifier,
    items: @Composable () -> List<ContextMenuItem>,
) {
  val anchor = rememberPopupAnchor()
  var expanded by remember { mutableStateOf(false) }
  Box(modifier) {
    IconButton(onClick = { expanded = true }, modifier = Modifier.popupAnchor(anchor)) {
      Icon(
          painter = painterResource(R.drawable.icon_more_vert),
          contentDescription = stringResource(R.string.term_more_actions),
          modifier = Modifier.size(24.dp),
      )
    }
    if (expanded) {
      val inset = with(LocalDensity.current) { 8.dp.roundToPx() }
      VerticalMenuPopup(
          position = remember(anchor, inset) { ButtonMenuPositionProvider(anchor, inset) },
          dismiss = { expanded = false },
          focusable = true,
          items = items,
      )
    }
  }
}

@Composable
private fun VerticalMenuPopup(
    position: PopupPositionProvider,
    dismiss: () -> Unit,
    focusable: Boolean,
    modifier: Modifier = Modifier,
    items: @Composable () -> List<ContextMenuItem>,
) {
  Popup(
      popupPositionProvider = position,
      onDismissRequest = dismiss,
      properties =
          PopupProperties(
              focusable = focusable,
              // if focusable, leave dismiss logic to the default action
              dismissOnBackPress = focusable,
              dismissOnClickOutside = true,
          ),
  ) {
    // elevated container
    Surface(
        modifier = modifier.width(IntrinsicSize.Max).widthIn(min = 160.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 4.dp,
        tonalElevation = 0.dp,
    ) {
      Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        items()
            .filter { action -> action.isApplicable() }
            .forEach { action ->
              val itemColor =
                  if (action.isDestructive) {
                    MaterialTheme.colorScheme.error
                  } else {
                    LocalContentColor.current
                  }

              Row(
                  modifier =
                      Modifier.fillMaxWidth()
                          .clickable {
                            dismiss()
                            action.onClick()
                          }
                          .padding(horizontal = 16.dp, vertical = 12.dp),
                  verticalAlignment = Alignment.CenterVertically,
              ) {
                // 如果有图标，在左侧显示
                if (action.iconVector != null) {
                  Icon(
                      action.iconVector,
                      contentDescription = null,
                      tint = itemColor,
                      modifier = Modifier.size(20.dp),
                  )
                  Spacer(modifier = Modifier.width(12.dp))
                }

                Text(
                    text = action.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = itemColor,
                )
              }
            }
      }
    }
  }
}

/**
 * Usage:
 *
 * @see VerticalContextMenu
 */
@Composable
fun <T> HorizontalContextMenu(
    state: ContextMenuState<T>,
    items: @Composable (T) -> List<ContextMenuItem>,
    modifier: Modifier = Modifier,
) {
  val currentTarget = state.target ?: return
  Popup(
      popupPositionProvider = HorizontalBubbleMenuPositionProvider(state.position),
      onDismissRequest = state::dismiss,
      properties =
          PopupProperties(
              focusable = true,
              dismissOnBackPress = true,
              dismissOnClickOutside = true,
          ),
  ) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 4.dp,
        tonalElevation = 6.dp,
    ) {
      Row(
          modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp).height(IntrinsicSize.Min),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        val renderItems = items(currentTarget).filter { it.isApplicable() }
        renderItems.forEachIndexed { index, action ->
          Column(
              modifier =
                  Modifier.clickable {
                        state.dismiss()
                        action.onClick()
                      }
                      .padding(horizontal = 12.dp, vertical = 6.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
          ) {
            val itemColor =
                if (action.isDestructive) {
                  MaterialTheme.colorScheme.error
                } else {
                  LocalContentColor.current
                }

            if (action.iconVector != null) {
              Icon(
                  action.iconVector,
                  contentDescription = action.title,
                  modifier = Modifier.size(20.dp),
                  tint = itemColor,
              )

              Spacer(modifier = Modifier.height(4.dp))
            }

            Text(
                text = action.title,
                style = MaterialTheme.typography.labelSmall,
                color = itemColor,
            )
          }

          if (index < renderItems.size - 1) {
            VerticalDivider(
                modifier = Modifier.fillMaxHeight().padding(vertical = 8.dp),
                thickness = 0.5.dp,
                color = LocalContentColor.current.copy(alpha = 0.2f),
            )
          }
        }
      }
    }
  }
}
