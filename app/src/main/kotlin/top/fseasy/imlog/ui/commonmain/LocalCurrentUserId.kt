package top.fseasy.imlog.ui.commonmain

import androidx.compose.runtime.staticCompositionLocalOf
import top.fseasy.imlog.domain.model.UserId

val LocalCurrentUserId =
  staticCompositionLocalOf<UserId> {
    error("LocalCurrentUserId is not provided. Must be used inside MainNavHost.")
  }