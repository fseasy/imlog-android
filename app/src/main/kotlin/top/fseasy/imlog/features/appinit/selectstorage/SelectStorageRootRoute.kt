package top.fseasy.imlog.features.appinit.selectstorage

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.fseasy.imlog.R
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.features.appinit.AppInitEditorialPageLayout
import top.fseasy.imlog.features.appinit.EditorialEaseOut
import top.fseasy.imlog.features.appinit.appInitAmbientBackground
import top.fseasy.imlog.ui.components.AppOutlinedButton
import top.fseasy.imlog.ui.components.AppPrimaryButton

@Composable
fun SharedStorageSelectRoute(
    modifier: Modifier = Modifier,
    viewModel: SelectSharedStorageViewModel = hiltViewModel(key = "select_shared_storage"),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  SharedStorageSelectContent(
      uiState = uiState,
      onSelect = { uri ->
        try {
          val takeFlags =
              Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
          context.contentResolver.takePersistableUriPermission(uri, takeFlags)
          viewModel.onSelectUriPermissionGrantSuccess(uri.toUriStr())
        } catch (e: Exception) {
          viewModel.onSelectUriPermissionDenied(e)
        }
      },
      modifier = modifier,
  )
}

@Composable
private fun SharedStorageSelectContent(
    uiState: SelectSharedStorageUiState,
    onSelect: (uri: Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
  val folderPickerLauncher =
      rememberLauncherForActivityResult(contract = ActivityResultContracts.OpenDocumentTree()) { uri
        ->
        if (uri == null) return@rememberLauncherForActivityResult
        onSelect(uri)
      }

  var revealed by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { revealed = true }

  val dividerWidth by
      animateDpAsState(
          targetValue = if (revealed) 28.dp else 0.dp,
          animationSpec = tween(durationMillis = 480, delayMillis = 160, easing = EditorialEaseOut),
          label = "StorageDividerWidth",
      )

  Scaffold(
      modifier = modifier.fillMaxSize(),
      containerColor = MaterialTheme.colorScheme.background,
  ) { paddingValues ->
    AppInitEditorialPageLayout(
        modifier = Modifier.appInitAmbientBackground().padding(paddingValues),
        dividerWidth = dividerWidth,
        upperContent = {
          AnimatedVisibility(
              visible = revealed,
              enter =
                  fadeIn(tween(520, easing = EditorialEaseOut)) +
                      slideInVertically(tween(520, easing = EditorialEaseOut)) { it / 10 },
          ) {
            Text(
                text = stringResource(R.string.select_storage_slogan),
                style =
                    MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 26.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                    ),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Start,
            )
          }
        },
        lowerContent = {
          AnimatedVisibility(
              visible = revealed,
              enter =
                  fadeIn(tween(540, delayMillis = 120, easing = EditorialEaseOut)) +
                      slideInVertically(tween(540, delayMillis = 120, easing = EditorialEaseOut)) {
                        it / 10
                      },
          ) {
            Text(
                text = stringResource(R.string.select_storage_select_tip),
                style =
                    MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 17.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
          }
        },
        footerContent = {
          when (val state = uiState.selectState) {
            is UriSelectState.Idle,
            is UriSelectState.Processing,
            -> {
              AnimatedVisibility(
                  visible = revealed,
                  enter = fadeIn(tween(450, delayMillis = 240, easing = EditorialEaseOut)),
              ) {
                AppPrimaryButton(
                    onClick = { folderPickerLauncher.launch(null) },
                    text = stringResource(R.string.btn_choose_storage),
                    loading = state is UriSelectState.Processing,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                )
              }
            }

            is UriSelectState.Success -> {
              Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                    painter = painterResource(R.drawable.icon_check_circle),
                    contentDescription =
                        stringResource(R.string.select_storage_btn_content_success),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text =
                        state.rootDirName.ifBlank {
                          stringResource(R.string.select_storage_all_set)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
              }
            }

            is UriSelectState.Failure -> {
              Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                    text = stringResource(state.error.toStringRes()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                AppOutlinedButton(
                    onClick = { folderPickerLauncher.launch(null) },
                    text = stringResource(R.string.btn_retry),
                    icon = Icons.Rounded.Refresh,
                )
              }
            }
          }
        },
    )
  }
}
