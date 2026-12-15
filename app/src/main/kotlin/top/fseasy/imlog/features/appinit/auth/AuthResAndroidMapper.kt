package top.fseasy.imlog.features.appinit.auth

import androidx.annotation.StringRes
import top.fseasy.imlog.R

@StringRes
internal fun AuthError.toStringRes(): Int =
  when (this) {
    AuthError.LoadUserFailed -> R.string.auth_error_load_user_failed
    AuthError.CreateUserFailed -> R.string.auth_error_create_user_failed
    AuthError.SignInFailed -> R.string.auth_error_sign_in_failed
  }