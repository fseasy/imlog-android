package top.fseasy.imlog.ui.components.avatar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.PresetAvatar
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserAvatarModel
import top.fseasy.imlog.domain.model.UserPresetAvatar
import top.fseasy.imlog.ui.mapper.toLabelRes

@Composable
fun TopicAvatarPickerBottomSheet(
    currentAvatar: TopicAvatarModel,
    onDismissRequest: () -> Unit,
    onSelectPreset: (AvatarModel.Preset<TopicPresetAvatar>) -> Unit,
    onPickFromGallery: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val presets = remember { AvatarModel.Preset.all<TopicPresetAvatar>() }
  AvatarPickerBottomSheet(
      title = stringResource(R.string.term_select_topic_avatar),
      presets = presets,
      currentAvatar = currentAvatar,
      onDismissRequest = onDismissRequest,
      onSelectPreset = onSelectPreset,
      onPickFromGallery = onPickFromGallery,
      customAvatarContentDescription = stringResource(R.string.term_custom_topic_avatar),
      modifier = modifier,
  )
}

@Composable
fun UserAvatarPickerBottomSheet(
    currentAvatar: UserAvatarModel,
    onDismissRequest: () -> Unit,
    onSelectPreset: (AvatarModel.Preset<UserPresetAvatar>) -> Unit,
    onPickFromGallery: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val presets = remember { AvatarModel.Preset.all<UserPresetAvatar>() }
  AvatarPickerBottomSheet(
      title = stringResource(R.string.me_change_avatar),
      presets = presets,
      currentAvatar = currentAvatar,
      onDismissRequest = onDismissRequest,
      onSelectPreset = onSelectPreset,
      onPickFromGallery = onPickFromGallery,
      modifier = modifier,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> AvatarPickerBottomSheet(
    title: String,
    presets: List<AvatarModel.Preset<T>>,
    currentAvatar: AvatarModel<T>,
    onDismissRequest: () -> Unit,
    onSelectPreset: (AvatarModel.Preset<T>) -> Unit,
    onPickFromGallery: () -> Unit,
    modifier: Modifier = Modifier,
    customAvatarContentDescription: String = stringResource(R.string.term_avatar),
) where T : Enum<T>, T : PresetAvatar {
  ModalBottomSheet(
      onDismissRequest = onDismissRequest,
      modifier = modifier,
  ) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
      Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.padding(bottom = 16.dp),
      )

      FlowRow(
          horizontalArrangement = Arrangement.spacedBy(16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
          modifier = Modifier.padding(vertical = 12.dp),
      ) {
        // 1. 预设头像列表
        val avatarContentDesc = stringResource(R.string.term_avatar)
        presets.forEach { preset ->
          val isSelected = currentAvatar == preset
          AvatarItem(
              isSelected = isSelected,
              onClick = {
                onSelectPreset(preset)
                onDismissRequest()
              },
              enabled = !isSelected,
          ) {
            AvatarImage(
                model = preset,
                modifier = Modifier.fillMaxSize(),
                contentDescription = "$avatarContentDesc: ${stringResource(preset.value.toLabelRes())}",
            )
          }
        }

        // 2. 当前选中的自定义相册头像（如果有）
        if (currentAvatar is AvatarModel.StorageFile) {
          AvatarItem(
              isSelected = true,
              onClick = {},
              enabled = false,
          ) {
            AvatarImage(
                model = currentAvatar,
                modifier = Modifier.fillMaxSize(),
                contentDescription = customAvatarContentDescription,
            )
          }
        }

        // 3. 从相册选择入口
        PickFromGalleryButton(
            onClick = {
              onPickFromGallery()
              onDismissRequest()
            },
        )
      }
    }
  }
}

@Composable
private fun AvatarItem(
    isSelected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
  Box(
      modifier =
          Modifier.size(56.dp)
              .clip(CircleShape)
              .then(
                  if (isSelected) {
                    Modifier.border(
                        width = 3.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                    )
                  } else {
                    Modifier
                  },
              )
              .clickable(enabled = enabled, onClick = onClick),
      contentAlignment = Alignment.Center,
  ) {
    content()
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickFromGalleryButton(
    onClick: () -> Unit,
) {
  Box(
      modifier = Modifier.size(56.dp),
  ) {
    // 圆形主体（裁剪、背景、水波纹点击都在这一层）
    Box(
        modifier =
            Modifier.fillMaxSize()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    shape = CircleShape,
                )
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          painter = painterResource(R.drawable.icon_image),
          contentDescription = stringResource(R.string.term_select_from_photo_library),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(24.dp),
      )
    }

    // 右下角镂空角标（不受上面 CircleShape 裁剪）
    Box(
        modifier =
            Modifier.align(Alignment.BottomEnd)
                .size(20.dp)
                .background(
                    color = BottomSheetDefaults.ContainerColor,
                    shape = CircleShape,
                )
                .padding(2.dp)
                .background(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                ),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          imageVector = Icons.Filled.Add,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.size(12.dp),
      )
    }
  }
}
