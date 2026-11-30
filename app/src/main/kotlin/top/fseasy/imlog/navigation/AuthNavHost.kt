package top.fseasy.imlog.navigation

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.serialization.Serializable
import top.fseasy.imlog.features.auth.ui.AuthSelectLocalUserScreen
import top.fseasy.imlog.features.auth.ui.SignInUpCreateLocalUserScreen

@Composable
fun AuthNavHost() {
  val fastFadeSpec = tween<Float>(durationMillis = 150, easing = LinearEasing)

  val navController = rememberNavController()
  NavHost(
      navController = navController,
      startDestination = AuthScreen.SelectUser,
      enterTransition = { fadeIn(animationSpec = fastFadeSpec) },
      exitTransition = { fadeOut(animationSpec = fastFadeSpec) },
      popEnterTransition = { fadeIn(animationSpec = fastFadeSpec) },
      popExitTransition = { fadeOut(animationSpec = fastFadeSpec) },
  ) {
    composable<AuthScreen.CreateUser> {
      SignInUpCreateLocalUserScreen(onAuthSuccessNavigate = {})
    }
    composable<AuthScreen.SelectUser> {
      AuthSelectLocalUserScreen(
          onNavigateToCreateUser = {
            navController.navigate(AuthScreen.CreateUser) {
              popUpTo(AuthScreen.SelectUser) { inclusive = true }
            }
          },
          onAuthSuccessNavigate = {},
      )
    }
  }
}

@Serializable
private sealed interface AuthScreen {
  @Serializable data object CreateUser : AuthScreen

  @Serializable data object SelectUser : AuthScreen
}
