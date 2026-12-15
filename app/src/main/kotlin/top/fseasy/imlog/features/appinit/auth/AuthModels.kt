package top.fseasy.imlog.features.appinit.auth

import androidx.compose.runtime.Immutable
import top.fseasy.imlog.domain.model.User

enum class AuthError {
  LoadUserFailed,
  CreateUserFailed,
  SignInFailed,
}

sealed interface AuthUiState {
  /** 检查或 0 用户静默建号中：保持纯粹背景，约 15ms 后自动进入 Welcome */
  data object SilentPreparing : AuthUiState

  /** 0 用户自动建号/读取失败：展示语义化错误和重试按钮 */
  @Immutable data class PrepareFailed(val error: AuthError) : AuthUiState

  /** 1 用户重进（例如主动退出登录后）：居中头像卡片轻触进入 */
  @Immutable
  data class ReturningUser(
      val user: User,
      val isEntering: Boolean = false,
      val error: AuthError? = null,
  ) : AuthUiState
}
