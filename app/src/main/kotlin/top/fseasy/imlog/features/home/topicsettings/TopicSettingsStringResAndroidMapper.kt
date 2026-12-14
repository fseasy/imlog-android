package top.fseasy.imlog.features.home.topicsettings

import android.content.res.Resources
import top.fseasy.imlog.R

fun TopicSettingsLoadError.toMessage(resources: Resources): String =
    when (this) {
      TopicSettingsLoadError.TopicNotFound ->
          resources.getString(R.string.topic_settings_error_load_data_failure)
    }

fun TopicSettingsActionError.toMessage(resources: Resources): String =
    when (this) {
      TopicSettingsActionError.UpdateNameFailed ->
          resources.getString(R.string.error_unknown) // TODO: 可换专用文案
      TopicSettingsActionError.UpdatePreferenceFailed -> resources.getString(R.string.error_unknown)
      TopicSettingsActionError.DeleteTopicFailed -> resources.getString(R.string.error_unknown)
    }
