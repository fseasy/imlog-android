package top.fseasy.imlog.ui.mapper

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.PresetAvatar
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserPresetAvatar

@DrawableRes
fun PresetAvatar.toDrawableRes(): Int =
    when (this) {
      UserPresetAvatar.Rabbit -> R.drawable.avatar_user_rabbit
      UserPresetAvatar.Panda -> R.drawable.avatar_user_panda
      UserPresetAvatar.Fox -> R.drawable.avatar_user_fox
      TopicPresetAvatar.Leaf -> R.drawable.avatar_topic_leaf
      TopicPresetAvatar.Flower -> R.drawable.avatar_topic_flower
      TopicPresetAvatar.Raindrop -> R.drawable.avatar_topic_raindrop
    }

@StringRes
fun PresetAvatar.toLabelRes(): Int =
    when (this) {
      UserPresetAvatar.Rabbit -> R.string.avatar_preset_rabbit
      UserPresetAvatar.Panda -> R.string.avatar_preset_panda
      UserPresetAvatar.Fox -> R.string.avatar_preset_fox
      TopicPresetAvatar.Leaf -> R.string.avatar_preset_leaf
      TopicPresetAvatar.Flower -> R.string.avatar_preset_flower
      TopicPresetAvatar.Raindrop -> R.string.avatar_preset_raindrop
    }
