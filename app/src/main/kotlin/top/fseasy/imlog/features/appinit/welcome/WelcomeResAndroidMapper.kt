package top.fseasy.imlog.features.appinit.welcome

import androidx.annotation.StringRes
import top.fseasy.imlog.R

@StringRes
internal fun WelcomeError.toStringRes(): Int =
    when (this) {
      WelcomeError.CreateFirstTopicFailed -> R.string.welcome_error_create_topic_failed
      WelcomeError.MarkWelcomeShownFailed -> R.string.welcome_error_finish_failed
    }
