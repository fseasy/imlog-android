package top.fseasy.imlog.appentry

import android.content.res.Resources
import androidx.annotation.StringRes
import top.fseasy.imlog.R

fun AppEntryError.toMessage(resources: Resources): String {
  val res = toResId()
  return resources.getString(res)
}

@StringRes
private fun AppEntryError.toResId() =
    when (this) {
      AppEntryError.UserNotFoundAfterAuth -> R.string.app_entry_error_user_not_found_after_auth
      is AppEntryError.LoadStateError -> R.string.app_entry_error_load_state_failed
    }
