package top.fseasy.imlog.features.appinit.auth

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.fseasy.imlog.R
import top.fseasy.imlog.features.appinit.appInitAmbientBackground
import top.fseasy.imlog.ui.components.AppOutlinedButton
import top.fseasy.imlog.ui.components.avatar.UserAvatarImage

@Composable
fun AuthRoute(
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = hiltViewModel(key = "auth_gate"),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  AuthContent(
      uiState = uiState,
      onRetryPrepare = viewModel::retryPrepare,
      onEnterClick = viewModel::enterAsReturningUser,
      onDismissError = viewModel::dismissReturningError,
      modifier = modifier,
  )
}

@Composable
private fun AuthContent(
    uiState: AuthUiState,
    onRetryPrepare: () -> Unit,
    onEnterClick: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }
  val latestOnDismiss by rememberUpdatedState(onDismissError)

  val returningError = (uiState as? AuthUiState.ReturningUser)?.error
  val returningErrorMessage = returningError?.let { stringResource(it.toStringRes()) }

  LaunchedEffect(returningError) {
    if (returningErrorMessage != null) {
      snackbarHostState.showSnackbar(returningErrorMessage)
      latestOnDismiss()
    }
  }

  Scaffold(
      modifier = modifier.fillMaxSize(),
      containerColor = MaterialTheme.colorScheme.background,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
  ) { paddingValues ->
    Box(
        modifier = Modifier.fillMaxSize().appInitAmbientBackground().padding(paddingValues),
        contentAlignment = Alignment.Center,
    ) {
      when (uiState) {
        AuthUiState.SilentPreparing -> {
          Spacer(modifier = Modifier.fillMaxSize())
        }

        is AuthUiState.PrepareFailed -> {
          Column(
              modifier = Modifier.padding(32.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
                text = stringResource(uiState.error.toStringRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            AppOutlinedButton(
                onClick = onRetryPrepare,
                text = stringResource(R.string.btn_retry),
                icon = Icons.Rounded.Refresh,
            )
          }
        }

        is AuthUiState.ReturningUser -> {
          SingleUserCardContent(
              state = uiState,
              onEnterClick = onEnterClick,
          )
        }
      }
    }
  }
}

@Composable
private fun SingleUserCardContent(
    state: AuthUiState.ReturningUser,
    onEnterClick: () -> Unit,
) {
  Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
        text = stringResource(R.string.signinup_signup_welcome),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        letterSpacing = 0.8.sp,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = state.user.username,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )

    Spacer(modifier = Modifier.height(36.dp))

    Surface(
        onClick = onEnterClick,
        enabled = !state.isEntering,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(
          modifier = Modifier.padding(horizontal = 44.dp, vertical = 32.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
            modifier = Modifier.size(80.dp),
            contentAlignment = Alignment.Center,
        ) {
          Crossfade(
              targetState = state.isEntering,
              animationSpec = tween(240),
              label = "ReturningAvatarCrossfade",
          ) { entering ->
            if (entering) {
              CircularProgressIndicator(
                  modifier = Modifier.size(30.dp),
                  strokeWidth = 2.5.dp,
                  color = MaterialTheme.colorScheme.primary,
              )
            } else {
              UserAvatarImage(
                  model = state.user.avatarModel,
                  modifier = Modifier.size(80.dp).clip(CircleShape),
              )
            }
          }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.signinup_signup_select_account),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
