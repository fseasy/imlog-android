package top.fseasy.imlog.features.me

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.fseasy.imlog.R
import top.fseasy.imlog.ui.components.EditableAvatar
import top.fseasy.imlog.ui.components.avatar.AvatarGalleryCropperHost
import top.fseasy.imlog.ui.components.avatar.UserAvatarPickerBottomSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeRoute(onSettings: () -> Unit, viewModel: MeViewModel = hiltViewModel()) {
  val profile by viewModel.profile.collectAsStateWithLifecycle()
  val edit by viewModel.editState.collectAsStateWithLifecycle()
  var showPicker by rememberSaveable { mutableStateOf(false) }

  AvatarGalleryCropperHost(viewModel.imageCropper, viewModel::cropAvatar) { pickPhoto ->
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_me)) }) },
    ) { padding ->
      Column(
          modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
              .padding(horizontal = 20.dp, vertical = 24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        when (val state = profile) {
          ProfileState.Loading -> CircularProgressIndicator()
          ProfileState.Unavailable -> Text(stringResource(R.string.me_profile_unavailable))
          is ProfileState.Ready -> {
            val avatar = state.user.avatarModel
            EditableAvatar(
                avatar = avatar,
                avatarSize = 96.dp,
                isLoading = edit == AvatarEditState.Updating,
                onClick = { showPicker = true },
                contentDescription = stringResource(R.string.term_avatar),
                editActionLabel = stringResource(R.string.me_change_avatar),
            )
            Text(state.user.username, style = MaterialTheme.typography.headlineSmall)
            if (edit == AvatarEditState.Failed) {
              Text(stringResource(R.string.me_avatar_failed), color = MaterialTheme.colorScheme.error)
            }
            if (showPicker) {
              UserAvatarPickerBottomSheet(
                  currentAvatar = avatar,
                  onDismissRequest = { showPicker = false },
                  onSelectPreset = viewModel::selectPreset,
                  onPickFromGallery = pickPhoto,
              )
            }
          }
        }
        Spacer(Modifier.height(12.dp))
        Surface(shape = MaterialTheme.shapes.large) {
          ListItem(
              modifier = Modifier.clickable(onClick = onSettings),
              colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
              leadingContent = { Icon(Icons.Default.Settings, contentDescription = null) },
              trailingContent = {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
              },
          ) {
            Text(stringResource(R.string.feature_app_settings_title))
          }
        }
      }
    }
  }
}
