package top.fseasy.imlog.features.home.main

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import top.fseasy.imlog.R
import top.fseasy.imlog.ui.components.contextmenu.ContextMenuItem
import top.fseasy.imlog.ui.components.contextmenu.MoreContextMenuButton

@Composable
internal fun TopBarAction(moreOptionMenuAction: MoreOptionMenuAction) {
  MoreContextMenuButton {
    listOf(
        ContextMenuItem(
            title = stringResource(R.string.home_screen_more_options_menu_item_create_topic),
            iconVector = Icons.Default.Add,
            onClick = { moreOptionMenuAction.onCreateTopic() },
        ),
        ContextMenuItem(
            title = stringResource(R.string.home_screen_more_options_menu_item_setting),
            iconVector = Icons.Default.Settings,
            onClick = { moreOptionMenuAction.onOpenAppSettings() },
        ),
    )
  }
}

@Composable
internal fun Logo() {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(
        text = stringResource(R.string.app_name),
        style =
            MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            ),
    )
  }
}
