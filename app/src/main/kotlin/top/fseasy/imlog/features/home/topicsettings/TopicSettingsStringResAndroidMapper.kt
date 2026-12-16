package top.fseasy.imlog.features.home.topicsettings

import android.content.res.Resources
import com.attafitamim.krop.core.crop.CropError
import top.fseasy.imlog.R

fun TopicSettingsLoadError.toMessage(resources: Resources): String =
    when (this) {
      TopicSettingsLoadError.TopicNotFound ->
          resources.getString(R.string.topic_settings_error_load_data_failure)
    }

fun TopicSettingsActionError.toMessage(resources: Resources): String =
    when (this) {
      TopicSettingsActionError.UpdateNameFailed ->
          resources.getString(R.string.topic_settings_error_update_name)
      TopicSettingsActionError.UpdateDescriptionFailed ->
          resources.getString(R.string.topic_settings_error_update_description)
      TopicSettingsActionError.UpdatePreferenceFailed ->
          resources.getString(R.string.topic_settings_error_update_preference)
      TopicSettingsActionError.DeleteTopicFailed ->
          resources.getString(R.string.topic_settings_error_delete_topic)
      is TopicSettingsActionError.CropAvatarFailed ->
          when (error) {
            CropError.LoadingError ->
                resources.getString(R.string.topic_settings_error_crop_avatar_loading_data)
            CropError.SavingError ->
                resources.getString(R.string.topic_settings_error_crop_avatar_save)
          }
      // all share the save error.
      TopicSettingsActionError.EncodeAvatarFailed ->
          resources.getString(R.string.topic_settings_error_crop_avatar_save)
      TopicSettingsActionError.SaveAvatarFileFailed ->
          resources.getString(R.string.topic_settings_error_crop_avatar_save)
      TopicSettingsActionError.UpdateAvatarDbFailed ->
          resources.getString(R.string.topic_settings_error_crop_avatar_save)
    }
