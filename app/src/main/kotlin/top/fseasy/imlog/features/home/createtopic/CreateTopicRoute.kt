package top.fseasy.imlog.features.home.createtopic

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.attafitamim.krop.core.crop.ImageCropper
import com.attafitamim.krop.core.crop.crop
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.ui.commonmain.components.AvatarCropperDialogHost
import top.fseasy.imlog.ui.util.ObserveAsEvents

@Composable
fun CreateTopicRoute(
    userId: UserId,
    onNavigateBack: () -> Unit,
    onNavigateToNewTopic: (TopicId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CreateTopicViewModel =
        hiltViewModel(
            creationCallback = { factory: CreateTopicViewModel.Factory ->
              factory.create(userId.value)
            },
        ),
) {
  val snackbarHostState = remember { SnackbarHostState() }
  val uiState by viewModel.uiStateFlow.collectAsStateWithLifecycle()
  val resources = LocalResources.current

  ObserveAsEvents(viewModel.uiEvent, viewModel) { event ->
    when (event) {
      is CreateTopicUiEvent.NavigateToTopicUi -> onNavigateToNewTopic(event.topicId)
      is CreateTopicUiEvent.ShowError -> {
        snackbarHostState.showSnackbar(
            message = event.error.toMessage(resources),
            duration = SnackbarDuration.Short,
        )
      }
    }
  }

  CreateTopicContent(
      uiState = uiState,
      activeCropper = viewModel.imageCropper,
      snackbarHostState = snackbarHostState,
      onDismiss = onNavigateBack,
      onCreate = viewModel::createTopic,
      onSelectPresetAvatar = viewModel::selectPresetAvatar,
      onPickImageForCrop = { uri, appContext ->
        viewModel.selectAndCropAvatar {
          viewModel.imageCropper.crop(uri = uri, context = appContext)
        }
      },
      modifier = modifier,
  )
}

@Composable
fun CreateTopicContent(
    uiState: CreateTopicUiState,
    activeCropper: ImageCropper?,
    snackbarHostState: SnackbarHostState,
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String?) -> Unit,
    onSelectPresetAvatar: (AvatarModel.Preset<TopicPresetAvatar>) -> Unit,
    onPickImageForCrop: (uri: Uri, appContext: Context) -> Unit,
    modifier: Modifier = Modifier,
) {
  val appContext = LocalContext.current.applicationContext

  var topicName by rememberSaveable { mutableStateOf("") }
  var topicDescription by rememberSaveable { mutableStateOf("") }
  var showBottomSheet by rememberSaveable { mutableStateOf(false) }

  /** NOTE: 后续做 KMP，可以使用 FileKit + com.attafitamim.krop:extensions-filekit 来替换 PickVisualMedia */
  val photoPickerLauncher =
      rememberLauncherForActivityResult(contract = ActivityResultContracts.PickVisualMedia()) { uri
        ->
        if (uri != null) {
          onPickImageForCrop(uri, appContext)
        }
      }

  Scaffold(
      modifier = modifier,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.create_topic_title)) },
            navigationIcon = {
              IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.btn_back),
                )
              }
            },
        )
      },
  ) { innerPadding ->
    Column(
        modifier =
            Modifier.fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 24.dp),
    ) {
      Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
          verticalAlignment = Alignment.Top,
      ) {
        TopicAvatarBadgeView(
            avatar = uiState.avatar,
            isLoading = uiState.isStagingAvatar,
            onClick = { showBottomSheet = true },
            modifier = Modifier.padding(top = 8.dp),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          OutlinedTextField(
              value = topicName,
              onValueChange = { topicName = it },
              label = { Text(stringResource(R.string.create_topic_label_topic_name)) },
              singleLine = true,
              enabled = !uiState.isCreatingTopic,
              modifier = Modifier.fillMaxWidth(),
          )

          OutlinedTextField(
              value = topicDescription,
              onValueChange = { topicDescription = it },
              label = { Text(stringResource(R.string.create_topic_label_topic_desc)) },
              minLines = 2,
              maxLines = 4,
              enabled = !uiState.isCreatingTopic,
              modifier = Modifier.fillMaxWidth(),
          )
        }
      }

      Spacer(modifier = Modifier.weight(1f))

      Button(
          onClick = { onCreate(topicName, topicDescription) },
          enabled = topicName.isNotBlank() && !uiState.isStagingAvatar && !uiState.isCreatingTopic,
          modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
      ) {
        if (uiState.isCreatingTopic) {
          CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
          )
        } else {
          Text(stringResource(R.string.term_create))
        }
      }
    }

    if (showBottomSheet) {
      TopicAvatarPickerBottomSheet(
          currentAvatar = uiState.avatar,
          onDismissRequest = { showBottomSheet = false },
          onSelectPreset = onSelectPresetAvatar,
          onPickFromGallery = {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
          },
      )
    }

    if (activeCropper != null) {
      AvatarCropperDialogHost(imageCropper = activeCropper)
    }
  }
}
