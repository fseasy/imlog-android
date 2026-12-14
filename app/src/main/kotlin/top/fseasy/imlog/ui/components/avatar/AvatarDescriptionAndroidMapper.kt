package top.fseasy.imlog.ui.components.avatar

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.PresetAvatar
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.ui.mapper.toLabelRes

@Composable
fun AvatarModel<PresetAvatar>.describeAvatarType(): String =
  when (this) {
    is AvatarModel.Preset -> {
      val presetName = stringResource(value.toLabelRes())
      stringResource(R.string.avatar_type_preset, presetName)
    }
    is AvatarModel.StorageFile -> stringResource(R.string.avatar_type_custom)
  }

@Composable
fun topicAvatarContentDescription(
  avatar: TopicAvatarModel,
  topicName: String? = null,
): String {
  val subject = topicName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.term_new_topic)
  val typeDesc = avatar.describeAvatarType()
  return stringResource(R.string.avatar_content_description, subject, typeDesc)
}