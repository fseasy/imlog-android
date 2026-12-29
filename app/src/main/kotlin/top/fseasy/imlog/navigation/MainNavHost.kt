package top.fseasy.imlog.navigation

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.features.MainTabsRoute
import top.fseasy.imlog.features.home.conversation.ConversationRoute
import top.fseasy.imlog.features.home.createtopic.CreateTopicRoute
import top.fseasy.imlog.features.home.topicsettings.TopicSettingsRoute
import top.fseasy.imlog.features.settings.AboutScreen
import top.fseasy.imlog.features.settings.AppSettingsRoute
import top.fseasy.imlog.features.settings.FeedbackScreen
import top.fseasy.imlog.ui.commonmain.LocalCurrentUserId

@Composable
fun MainNavHost(userId: UserId, initialTopicId: String? = null) {
  val navHostController = rememberNavController()

  CompositionLocalProvider(LocalCurrentUserId provides userId) {
    NavHostContent(navHostController)
    var pendingTopic by rememberSaveable { mutableStateOf(initialTopicId) }
    LaunchedEffect(Unit) {
      pendingTopic?.let {
        navHostController.navigate(MainScreen.Conversation(it))
        pendingTopic = null
      }
    }
  }
}

@Composable
private fun NavHostContent(navHostController: NavHostController) {
  val fastFadeSpec = tween<Float>(durationMillis = 150, easing = LinearEasing)

  NavHost(
      navController = navHostController,
      startDestination = MainScreen.MainTabs,
      enterTransition = { fadeIn(animationSpec = fastFadeSpec) },
      exitTransition = { fadeOut(animationSpec = fastFadeSpec) },
      popEnterTransition = { fadeIn(animationSpec = fastFadeSpec) },
      popExitTransition = { fadeOut(animationSpec = fastFadeSpec) },
  ) {
    composable<MainScreen.MainTabs> {
      MainTabsRoute(
          onNavigateToTopic = { topicId ->
            navHostController.navigate(MainScreen.Conversation(topicId.value))
          },
          onNavigateToAppSettings = { navHostController.navigate(MainScreen.AppSettings) },
          onNavigateToTopicSettings = { topicId ->
            navHostController.navigate(MainScreen.TopicSettings(topicId.value))
          },
          onNavigateToCreateTopic = { navHostController.navigate(MainScreen.CreateTopic) },
      )
    }
    composable<MainScreen.Conversation> { backStackEntry ->
      val route = backStackEntry.toRoute<MainScreen.Conversation>()

      ConversationRoute(
          topicId = TopicId(route.topicId),
          onNavigateBack = { navHostController.popBackStack() },
          onSettingsClick = { topicId ->
            navHostController.navigate(MainScreen.TopicSettings(topicId.value))
          },
      )
    }
    composable<MainScreen.TopicSettings> { backStackEntry ->
      val route = backStackEntry.toRoute<MainScreen.TopicSettings>()

      TopicSettingsRoute(
          topicId = TopicId(route.topicId),
          onBack = { navHostController.popBackStack() },
          afterDeleteNavigate = {
            navHostController.popBackStack(MainScreen.MainTabs, inclusive = false)
          },
      )
    }

    composable<MainScreen.CreateTopic> {
      CreateTopicRoute(
          onNavigateBack = { navHostController.popBackStack() },
          onNavigateToNewTopic = { topicId ->
            navHostController.navigate(MainScreen.Conversation(topicId.value)) {
              popUpTo(MainScreen.CreateTopic) { inclusive = true }
            }
          },
      )
    }

    composable<MainScreen.AppSettings> {
      AppSettingsRoute(
          onNavigateBack = { navHostController.popBackStack() },
          onNavigateToAbout = { navHostController.navigate(MainScreen.About) },
          onNavigateToFeedback = { navHostController.navigate(MainScreen.Feedback) },
      )
    }

    composable<MainScreen.Feedback> {
      FeedbackScreen(onBack = { navHostController.popBackStack() })
    }
    composable<MainScreen.About> {
      AboutScreen(onBack = { navHostController.popBackStack() })
    }
  }
}

sealed interface MainScreen {
  @Serializable data object MainTabs : MainScreen

  /**
   * NOTE: it's very error-prone to define custom-types in nav key, as you need to write typeMap in
   * composable<> and SavedStateHandle.toRoute, any missing you'll get a runtime crash...
   *
   * I give up, use the plain data type to avoid it.
   */
  @Serializable data class Conversation(val topicId: String) : MainScreen

  @Serializable data class TopicSettings(val topicId: String) : MainScreen

  @Serializable data object CreateTopic : MainScreen

  @Serializable data object AppSettings : MainScreen

  @Serializable data object Feedback : MainScreen

  @Serializable data object About : MainScreen
}
