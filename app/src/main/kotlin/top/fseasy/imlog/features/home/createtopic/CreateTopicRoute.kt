package top.fseasy.imlog.features.home.createtopic

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.ui.commonmain.LocalCurrentUserId
import top.fseasy.imlog.ui.components.EditableAvatar
import top.fseasy.imlog.ui.components.avatar.AvatarGalleryCropperHost
import top.fseasy.imlog.ui.components.avatar.TopicAvatarPickerBottomSheet
import top.fseasy.imlog.ui.components.avatar.topicAvatarContentDescription
import top.fseasy.imlog.ui.util.ObserveAsEvents

@Composable
fun CreateTopicRoute(
    onNavigateBack: () -> Unit,
    onNavigateToNewTopic: (TopicId) -> Unit,
    modifier: Modifier = Modifier,
    userId: UserId = LocalCurrentUserId.current,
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

  AvatarGalleryCropperHost(
      imageCropper = viewModel.imageCropper,
      onCropAvatar = viewModel::selectAndCropAvatar,
  ) { launchGalleryPicker ->
    CreateTopicContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onDismiss = onNavigateBack,
        onCreate = viewModel::createTopic,
        onSelectPresetAvatar = viewModel::selectPresetAvatar,
        onPickAvatarFromGallery = launchGalleryPicker,
        modifier = modifier,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateTopicContent(
    uiState: CreateTopicUiState,
    snackbarHostState: SnackbarHostState,
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String?) -> Unit,
    onSelectPresetAvatar: (AvatarModel.Preset<TopicPresetAvatar>) -> Unit,
    onPickAvatarFromGallery: () -> Unit,
    modifier: Modifier = Modifier,
) {
  var topicName by rememberSaveable { mutableStateOf("") }
  var topicDescription by rememberSaveable { mutableStateOf("") }
  var showBottomSheet by rememberSaveable { mutableStateOf(false) }

  val interactiveEnabled = !uiState.isCreatingTopic
  val canSubmit = interactiveEnabled && topicName.isNotBlank() && !uiState.isStagingAvatar
  BackHandler(enabled = uiState.isCreatingTopic) {}

  Scaffold(
      modifier = modifier,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      // 让内容区、FAB、Snackbar 协同避让系统栏与软键盘（不重复叠加导航栏高度）
      contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
      topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.create_topic_title)) },
            navigationIcon = {
              IconButton(onClick = onDismiss, enabled = interactiveEnabled) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.btn_back),
                )
              }
            },
        )
      },
      floatingActionButton = {
        CreateTopicFab(
            canSubmit = canSubmit,
            isLoading = uiState.isCreatingTopic,
            onClick = { onCreate(topicName, topicDescription) },
        )
      },
  ) { innerPadding ->
    Column(
        modifier =
            Modifier.fillMaxSize()
                .padding(innerPadding) // 已包含 ime，这里不需要再写 .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
    ) {
      Spacer(modifier = Modifier.weight(0.4f, fill = true))

      Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 1.dp,
      ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
          EditableAvatar(
              avatar = uiState.avatar,
              isLoading = uiState.isStagingAvatar,
              enabled = interactiveEnabled,
              onClick = { showBottomSheet = true },
              modifier = Modifier.padding(top = 8.dp),
              contentDescription =
                  topicAvatarContentDescription(avatar = uiState.avatar, topicName = topicName),
              editActionLabel = stringResource(R.string.action_select_topic_avatar),
              badgeRingColor = MaterialTheme.colorScheme.surface,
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
                enabled = interactiveEnabled,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = topicDescription,
                onValueChange = { topicDescription = it },
                label = { Text(stringResource(R.string.create_topic_label_topic_desc)) },
                minLines = 2,
                maxLines = 4,
                enabled = interactiveEnabled,
                modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }

      Spacer(modifier = Modifier.weight(0.6f, fill = true))
    }

    if (showBottomSheet) {
      TopicAvatarPickerBottomSheet(
          currentAvatar = uiState.avatar,
          onDismissRequest = { showBottomSheet = false },
          onSelectPreset = onSelectPresetAvatar,
          onPickFromGallery = onPickAvatarFromGallery,
      )
    }
  }
}

@Composable
private fun CreateTopicFab(
    canSubmit: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
) {
  val isHighlighted = canSubmit || isLoading
  val containerColor by
      animateColorAsState(
          targetValue =
              if (isHighlighted) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
              },
          label = "fab_container_color",
      )
  val contentColor by
      animateColorAsState(
          targetValue =
              if (isHighlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
              },
          label = "fab_content_color",
      )
  ExtendedFloatingActionButton(
      onClick = { if (canSubmit) onClick() },
      expanded = !isLoading, // <-- Loading 时自动丝滑收起成圆形小转圈！
      icon = {
        if (isLoading) {
          CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              strokeWidth = 2.5.dp,
              color = contentColor,
          )
        } else {
          Icon(
              imageVector = Icons.Default.Check,
              contentDescription = null, // <-- 已有 text，图标置为 null 避免重复朗读
          )
        }
      },
      text = {
        Text(stringResource(R.string.term_create))
      },
      containerColor = containerColor,
      contentColor = contentColor,
      elevation =
          if (isHighlighted) {
            FloatingActionButtonDefaults.elevation()
          } else {
            FloatingActionButtonDefaults.loweredElevation(defaultElevation = 0.dp)
          },
      modifier = Modifier.semantics { if (!canSubmit) disabled() },
  )
}
