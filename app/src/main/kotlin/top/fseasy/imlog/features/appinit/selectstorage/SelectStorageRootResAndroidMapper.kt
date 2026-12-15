package top.fseasy.imlog.features.appinit.selectstorage

import androidx.annotation.StringRes
import top.fseasy.imlog.R

@StringRes
internal fun SelectStorageError.toStringRes(): Int =
  when (this) {
    SelectStorageError.PermissionDenied -> R.string.select_storage_error_permission_denied
    SelectStorageError.InitializeFailed -> R.string.select_storage_error_init_failed
  }