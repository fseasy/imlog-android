package top.fseasy.imlog.appentry

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.features.appinit.auth.AuthRoute
import top.fseasy.imlog.features.appinit.migration.MigrationRoute
import top.fseasy.imlog.features.appinit.selectstorage.SharedStorageSelectRoute
import top.fseasy.imlog.features.appinit.welcome.WelcomeRoute
import top.fseasy.imlog.ui.components.AppOutlinedButton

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
        // 放一个带重试按钮的错误占位页，点击调用 onRetry
        val resources = LocalResources.current
        AppEntryErrorContent(error = state.error.toMessage(resources), onRetry = onRetry)
      }
    }
  }
}

@Composable
private fun AppEntryErrorContent(error: String, onRetry: () -> Unit) {
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(error)
      AppOutlinedButton(
          onRetry,
          text = stringResource(R.string.btn_retry),
          icon = Icons.Rounded.Refresh,
      )
    }
  }
}

@Composable
private fun AppLoadingContent() {
  Box(
      modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
      contentAlignment = Alignment.Center,
  ) {
    Image(
        painter = painterResource(R.drawable.ic_launcher_foreground),
        contentDescription = null,
        modifier = Modifier.size(dimensionResource(R.dimen.launch_logo_size)),
    )
  }
}
