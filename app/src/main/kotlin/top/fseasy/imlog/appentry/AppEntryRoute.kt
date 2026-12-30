package top.fseasy.imlog.appentry

import AppEntryErrorContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.features.appinit.auth.AuthRoute
import top.fseasy.imlog.features.appinit.migration.MigrationRoute
import top.fseasy.imlog.features.appinit.selectstorage.SharedStorageSelectRoute
import top.fseasy.imlog.features.appinit.welcome.WelcomeRoute
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun AppEntryRoute(
    viewModel: AppEntryViewModel = hiltViewModel(),
    readyContent: @Composable (UserId) -> Unit,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  AppEntryContent(
      uiState = uiState,
      onRetry = viewModel::retry,
      readyContent = readyContent,
  )
}

@Composable
fun AppEntryContent(
    uiState: AppEntryUiState,
    onRetry: () -> Unit,
    readyContent: @Composable (UserId) -> Unit,
) {
  val fastFadeSpec = tween<Float>(durationMillis = 150, easing = LinearEasing)

  AnimatedContent(
      targetState = uiState,
      label = "RootAppTransition",
      // 关键：把 userId 放进 contentKey，确保换号或登出时彻底重建对应的 NavController 与 ViewModelStore
      contentKey = { state ->
        when (state) {
          AppEntryUiState.Loading -> "Loading"
          AppEntryUiState.Unauthenticated -> "Unauthenticated"
          is AppEntryUiState.SelectMediaStorage -> "SelectMediaStorage"
          is AppEntryUiState.Migrating -> "Migrating:${state.userId.value}"
          is AppEntryUiState.Welcome -> "Welcome:${state.userId.value}"
          is AppEntryUiState.Ready -> "Ready:${state.userId.value}"
          is AppEntryUiState.Error -> "Error"
        }
      },
      transitionSpec = {
        // 离开 Ready（登出）时不做退出动画，让 MainNavHost 立刻退出组合触发 onCleared() 收尾录音/草稿
        if (initialState is AppEntryUiState.Ready && targetState !is AppEntryUiState.Ready) {
          EnterTransition.None togetherWith ExitTransition.None
        } else {
          fadeIn(fastFadeSpec) togetherWith fadeOut(fastFadeSpec)
        }
      },
  ) { state ->
    when (state) {
      AppEntryUiState.Loading -> {
        AppLoadingContent()
      }

      AppEntryUiState.Unauthenticated -> {
        AuthRoute()
      }

      is AppEntryUiState.SelectMediaStorage -> {
        // 保存存储目录后会更新 UserRepository，observeUserAppInitDataOrNull 会自动推进到下一步
        SharedStorageSelectRoute()
      }

      is AppEntryUiState.Migrating -> {
        MigrationRoute(userId = state.userId)
      }

      is AppEntryUiState.Welcome -> {
        // 标记 welcomeShown 后会自动推进到 Ready
        WelcomeRoute(userId = state.userId)
      }

      is AppEntryUiState.Ready -> {
        readyContent(state.userId)
      }

      is AppEntryUiState.Error -> {
        val resources = LocalResources.current
        AppEntryErrorContent(
            errorText = state.error.toMessage(resources),
            stackTrace = (state.error as? AppEntryError.LoadStateError)?.stackTrace,
            onRetry = onRetry,
        )
      }
    }
  }
}

/**
 * Only show when retry-loading-internal, splash will be controlled by splashScreen in MainActivity
 */
@Composable
private fun AppLoadingContent() {
  var showIndicator by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(300.milliseconds)
    showIndicator = true
  }

  Box(
      modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
      contentAlignment = Alignment.Center,
  ) {
    if (showIndicator) {
      CircularProgressIndicator()
    }
  }
}
