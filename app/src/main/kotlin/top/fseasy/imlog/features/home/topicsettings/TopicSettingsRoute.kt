package top.fseasy.imlog.features.home.topicsettings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.features.home.getArchiveListItemResource
import top.fseasy.imlog.features.home.getPinListItemResource
import top.fseasy.imlog.ui.commonmain.LocalCurrentUserId
import top.fseasy.imlog.ui.components.AppInternalErrorContent
import top.fseasy.imlog.ui.components.EditableAvatar
import top.fseasy.imlog.ui.components.avatar.AvatarGalleryCropperHost
import top.fseasy.imlog.ui.components.avatar.TopicAvatarPickerBottomSheet
import top.fseasy.imlog.ui.components.avatar.topicAvatarContentDescription
import top.fseasy.imlog.ui.theme.ImlogTheme
import top.fseasy.imlog.ui.util.ObserveAsEvents

@Composable
fun TopicSettingsRoute(
    topicId: TopicId,
    onBack: () -> Unit,
    afterDeleteNavigate: () -> Unit,
    userId: UserId = LocalCurrentUserId.current,
    viewModel: TopicSettingsViewModel =
        hiltViewModel(
            creationCallback = { factory: TopicSettingsViewModel.Factory ->
              factory.create(userIdRaw = userId.value, topicIdRaw = topicId.value)
            },
        ),
) {
  val uiState by viewModel.uiStateFlow.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val resources = LocalResources.current

  ObserveAsEvents(viewModel.uiEvent, viewModel) { event ->
    when (event) {
      TopicSettingsUiEvent.NavigateAfterDelete -> afterDeleteNavigate()
      is TopicSettingsUiEvent.ShowError -> {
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
    // 不论什么态，Scaffold 都是应该渲染出来的！
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        topBar = {
          TopAppBar(
              title = { Text(stringResource(R.string.topic_settings_title)) },
              navigationIcon = {
                val backEnabled = (uiState as? TopicSettingsUiState.Success)?.isDeleting != true
                IconButton(onClick = onBack, enabled = backEnabled) {
                  Icon(
                      imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                      contentDescription = stringResource(R.string.term_back),
                  )
                }
              },
          )
        },
    ) { innerPadding ->
      when (val state = uiState) {
        TopicSettingsUiState.Loading ->
            TopicSettingsLoadingSkeleton(modifier = Modifier.padding(innerPadding))
        is TopicSettingsUiState.Error ->
            AppInternalErrorContent(
                errorMessage = state.error.toMessage(resources),
                modifier = Modifier.padding(innerPadding),
            )
        is TopicSettingsUiState.Success ->
            TopicSettingsBody( // 原 TopicSettingsContent 里的内容区，不用再套 Scaffold
                uiState = state,
                snackbarHostState = snackbarHostState,
                onBack = onBack,
                onTogglePin = viewModel::togglePin,
                onToggleArchive = viewModel::toggleArchive,
                onDeleteTopic = viewModel::deleteTopic,
                onUpdateTopicName = viewModel::updateTopicName,
                onUpdateTopicDescription = viewModel::updateTopicDescription,
                onSelectPresetAvatar = viewModel::selectPresetAvatar,
                onPickAvatarFromGallery = launchGalleryPicker,
                modifier = Modifier.padding(innerPadding),
            )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TopicSettingsBody(
    uiState: TopicSettingsUiState.Success,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onDeleteTopic: () -> Unit,
    onUpdateTopicName: (String) -> Unit,
    onUpdateTopicDescription: (String) -> Unit,
    onSelectPresetAvatar: (AvatarModel.Preset<TopicPresetAvatar>) -> Unit,
    onPickAvatarFromGallery: () -> Unit,
    modifier: Modifier = Modifier,
) {
  var showAvatarPickerSheet by rememberSaveable { mutableStateOf(false) }
  var showEditNameDialog by rememberSaveable { mutableStateOf(false) }
  var showEditDescDialog by rememberSaveable { mutableStateOf(false) }
  var showDeleteDialog by rememberSaveable { mutableStateOf(false) }

  val topic = uiState.topic
  val interactiveEnabled = !uiState.isDeleting

  Column(
      modifier =
          Modifier.fillMaxSize()
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // 1. 顶部主题概览卡片（头像 + 名称 + 简介）
    TopicProfileHeader(
        topic = topic,
        isUpdatingAvatar = uiState.isUpdatingAvatar,
        enabled = interactiveEnabled && !uiState.isUpdatingAvatar,
        onAvatarClick = { showAvatarPickerSheet = true },
    )

    // 2. 基础信息编辑组
    SettingsGroupCard {
      ListItem(
          supportingContent = { Text(topic.name) },
          leadingContent = { Icon(Icons.Outlined.Edit, contentDescription = null) },
          colors = ListItemDefaults.colors(containerColor = Color.Transparent),
          modifier =
              Modifier.fillMaxWidth().clickable(enabled = interactiveEnabled) {
                showEditNameDialog = true
              },
      ) {
        Text(stringResource(R.string.topic_settings_edit_name))
      }
      HorizontalDivider(
          modifier = Modifier.padding(horizontal = 16.dp),
          color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
      )
      ListItem(
          supportingContent = {
            Text(
                text = topic.description?.takeIf { it.isNotBlank() } ?: "—",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
          },
          leadingContent = {
            Icon(Icons.Outlined.Info, contentDescription = null)
          },
          colors = ListItemDefaults.colors(containerColor = Color.Transparent),
          modifier =
              Modifier.fillMaxWidth().clickable(enabled = interactiveEnabled) {
                showEditDescDialog = true
              },
      ) {
        // TODO: 在 strings.xml 新增 topic_settings_edit_description
        Text(stringResource(R.string.create_topic_label_topic_desc))
      }
    }

    // 3. 偏好设置组（置顶 / 归档）
    SettingsGroupCard {
      TopicPinSetting(
          isPinned = topic.isPinned,
          enabled = interactiveEnabled,
          onTogglePin = onTogglePin,
      )
      HorizontalDivider(
          modifier = Modifier.padding(horizontal = 16.dp),
          color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
      )
      TopicArchiveSetting(
          isArchived = topic.isArchived,
          enabled = interactiveEnabled,
          onToggleArchive = onToggleArchive,
      )
    }

    // 4. 危险操作组
    SettingsGroupCard {
      ListItem(
          leadingContent = {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
          },
          colors = ListItemDefaults.colors(containerColor = Color.Transparent),
          modifier =
              Modifier.fillMaxWidth().clickable(enabled = interactiveEnabled) {
                showDeleteDialog = true
              },
      ) {
        Text(
            text = stringResource(R.string.topic_settings_delete_topic),
            color = MaterialTheme.colorScheme.error,
        )
      }
    }
  }

  if (showAvatarPickerSheet) {
    TopicAvatarPickerBottomSheet(
        currentAvatar = topic.avatarModel,
        onDismissRequest = { showAvatarPickerSheet = false },
        onSelectPreset = onSelectPresetAvatar,
        onPickFromGallery = onPickAvatarFromGallery,
    )
  }

  if (showEditDescDialog) {
    EditTopicDescriptionDialog(
        initialDescription = topic.description.orEmpty(),
        onDismiss = { showEditDescDialog = false },
        onConfirm = { newDesc ->
          onUpdateTopicDescription(newDesc)
          showEditDescDialog = false
        },
    )
  }

  if (showEditNameDialog) {
    EditTopicNameDialog(
        initialName = topic.name,
        onDismiss = { showEditNameDialog = false },
        onConfirm = { newName ->
          onUpdateTopicName(newName)
          showEditNameDialog = false
        },
    )
  }

  if (showDeleteDialog) {
    DeleteTopicDialog(
        onDismiss = { showDeleteDialog = false },
        onConfirm = {
          showDeleteDialog = false
          onDeleteTopic()
        },
    )
  }
}

@Composable
private fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
      modifier = modifier.fillMaxWidth(),
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 1.dp,
  ) {
    Column(content = content)
  }
}

@Composable
private fun TopicPinSetting(
    isPinned: Boolean,
    enabled: Boolean,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val res = remember(isPinned) { getPinListItemResource(isPinned) }

  ListItem(
      supportingContent = { Text(stringResource(res.supportingStringRes)) },
      leadingContent = { Icon(painterResource(res.iconRes), contentDescription = null) },
      trailingContent = {
        Switch(checked = isPinned, onCheckedChange = null, enabled = enabled)
      },
      colors = ListItemDefaults.colors(containerColor = Color.Transparent),
      modifier =
          modifier
              .fillMaxWidth()
              .toggleable(
                  value = isPinned,
                  enabled = enabled,
                  role = Role.Switch,
                  onValueChange = { onTogglePin() },
              ),
  ) {
    Text(stringResource(R.string.topic_settings_pin_topic))
  }
}

@Composable
private fun TopicArchiveSetting(
    isArchived: Boolean,
    enabled: Boolean,
    onToggleArchive: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val res = remember(isArchived) { getArchiveListItemResource(isArchived) }

  ListItem(
      supportingContent = { Text(stringResource(res.supportingStringRes)) },
      leadingContent = { Icon(painterResource(res.iconRes), contentDescription = null) },
      trailingContent = {
        Switch(checked = isArchived, onCheckedChange = null, enabled = enabled)
      },
      colors = ListItemDefaults.colors(containerColor = Color.Transparent),
      modifier =
          modifier
              .fillMaxWidth()
              .toggleable(
                  value = isArchived,
                  enabled = enabled,
                  role = Role.Switch,
                  onValueChange = { onToggleArchive() },
              ),
  ) {
    Text(stringResource(R.string.topic_settings_archive_topic))
  }
}

@Composable
private fun TopicProfileHeader(
    topic: SettingsTopicUiModel,
    isUpdatingAvatar: Boolean,
    enabled: Boolean,
    onAvatarClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  Column(
      modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    EditableAvatar(
        avatar = topic.avatarModel,
        isLoading = isUpdatingAvatar,
        enabled = enabled,
        onClick = onAvatarClick,
        avatarSize = 84.dp,
        contentDescription =
            topicAvatarContentDescription(avatar = topic.avatarModel, topicName = topic.name),
        editActionLabel = stringResource(R.string.action_change_topic_avatar),
        badgeRingColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    )

    Spacer(modifier = Modifier.height(12.dp))

    Text(
        text = topic.name,
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
    )

    val desc = topic.description?.takeIf { it.isNotBlank() }
    if (desc != null) {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
          text = desc,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(horizontal = 24.dp),
      )
    }
  }
}

@Composable
private fun EditTopicDescriptionDialog(
    initialDescription: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
  var editedDesc by rememberSaveable(initialDescription) { mutableStateOf(initialDescription) }
  val canSave = editedDesc.trim() != initialDescription.trim()

  AlertDialog(
      onDismissRequest = onDismiss,
      title = { Text(stringResource(R.string.create_topic_label_topic_desc)) },
      text = {
        OutlinedTextField(
            value = editedDesc,
            onValueChange = { editedDesc = it },
            label = { Text(stringResource(R.string.create_topic_label_topic_desc)) },
            minLines = 2,
            maxLines = 5,
        )
      },
      confirmButton = {
        TextButton(onClick = { onConfirm(editedDesc) }, enabled = canSave) {
          Text(stringResource(R.string.btn_save))
        }
      },
      dismissButton = {
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.btn_cancel))
        }
      },
  )
}

@Composable
private fun EditTopicNameDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
  var editedName by rememberSaveable(initialName) { mutableStateOf(initialName) }
  val canSave = editedName.isNotBlank() && editedName.trim() != initialName

  AlertDialog(
      onDismissRequest = onDismiss,
      title = { Text(stringResource(R.string.topic_settings_edit_name)) },
      text = {
        OutlinedTextField(
            value = editedName,
            onValueChange = { editedName = it },
            label = { Text(stringResource(R.string.topic_settings_name_input_field_label)) },
            singleLine = true,
        )
      },
      confirmButton = {
        TextButton(onClick = { onConfirm(editedName) }, enabled = canSave) {
          Text(stringResource(R.string.btn_save))
        }
      },
      dismissButton = {
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.btn_cancel))
        }
      },
  )
}

@Composable
fun DeleteTopicDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
  AlertDialog(
      onDismissRequest = onDismiss,
      title = { Text(stringResource(R.string.topic_settings_delete_confirm_title)) },
      text = { Text(stringResource(R.string.topic_settings_delete_confirm_desc)) },
      confirmButton = {
        TextButton(onClick = onConfirm) {
          Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.btn_cancel))
        }
      },
  )
}

@Preview("Topic Setting Content", showBackground = true, showSystemUi = true)
@Composable
fun TopicSettingContentPreview() {
  val uiState =
      TopicSettingsUiState.Success(
          topic =
              SettingsTopicUiModel(
                  id = TopicId.random(),
                  name = "Dummy Topic",
                  avatarModel = AvatarModel.Preset.default(),
                  description = "A place for daily thoughts and quick voice notes.",
                  isPinned = false,
                  isArchived = false,
              ),
      )
  ImlogTheme {
    TopicSettingsBody(
        uiState = uiState,
        snackbarHostState = remember { SnackbarHostState() },
        onBack = {},
        onTogglePin = {},
        onToggleArchive = {},
        onDeleteTopic = {},
        onUpdateTopicName = {},
        onUpdateTopicDescription = {},
        onSelectPresetAvatar = {},
        onPickAvatarFromGallery = {},
    )
  }
}
