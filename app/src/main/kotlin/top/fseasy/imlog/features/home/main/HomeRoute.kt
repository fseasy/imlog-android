package top.fseasy.imlog.features.home.main

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.ui.theme.ImlogTheme

@Composable
fun HomeRoute(
    onNavigateToTopic: (TopicId) -> Unit,
    onNavigateToAppSettings: () -> Unit,
    onNavigateToTopicSettings: (TopicId) -> Unit,
    onNavigateToCreateTopic: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }

  HomeContent(
      snackbarHostState = snackbarHostState,
      moreOptionMenuAction =
          MoreOptionMenuAction(
              onCreateTopic = onNavigateToCreateTopic,
              onOpenAppSettings = onNavigateToAppSettings,
          ),
      topicItemListContent = { contentModifier ->
        HomeTopicList(
            onClickTopic = onNavigateToTopic,
            onClickTopicSetting = onNavigateToTopicSettings,
            onClickCreateTopic = onNavigateToCreateTopic,
            onShowSnackbar = { msg ->
              snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            },
            modifier = contentModifier,
        )
      },
      modifier = modifier,
  )
}

@Composable
fun HomeContent(
    snackbarHostState: SnackbarHostState,
    moreOptionMenuAction: MoreOptionMenuAction,
    topicItemListContent: @Composable (modifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
  val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

  Scaffold(
      modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        TopAppBar(
            title = { Logo() },
            actions = { TopBarAction(moreOptionMenuAction) },
            scrollBehavior = scrollBehavior,
        )
      },
  ) { paddingValues ->
    topicItemListContent(Modifier.padding(paddingValues))
  }
}

// --- Preview

@Preview(name = "Home Screen Framework", showBackground = true)
@Composable
fun HomeContentFrameworkPreview() {
  val snackbarHostState = remember { SnackbarHostState() }
  ImlogTheme {
    HomeContent(
        snackbarHostState,
        moreOptionMenuAction =
            MoreOptionMenuAction(
                onCreateTopic = {},
                onOpenAppSettings = {},
            ),
        topicItemListContent = { modifier ->
          Box(modifier = modifier.fillMaxSize().border(1.dp, MaterialTheme.colorScheme.error)) {}
        },
    )
  }
}

@Preview(name = "Home Screen With List", showBackground = true)
@Composable
fun HomeContentListPreview() {
  val snackbarHostState = remember { SnackbarHostState() }

  ImlogTheme {
    HomeContent(
        snackbarHostState,
        moreOptionMenuAction =
            MoreOptionMenuAction(
                onCreateTopic = {},
                onOpenAppSettings = {},
            ),
        topicItemListContent = { modifier ->
          TopicItemListContent(
              topics =
                  listOf(
                      HomeTopicUiModel(
                          id = TopicId.random(),
                          name = "Test Topic1",
                          avatarModel = AvatarModel.Preset.random(),
                          isPinned = true,
                          hasUnread = true,
                          messageUpdatedAt = Clock.System.now(),
                          snippet =
                              HomeTopicSnippet(
                                  header = SnippetHeader.Draft,
                                  body = SnippetBody.VoiceDraft,
                              ),
                      ),
                      HomeTopicUiModel(
                          id = TopicId.random(),
                          name = "Topic2",
                          avatarModel = AvatarModel.Preset.random(),
                          isPinned = false,
                          hasUnread = false,
                          messageUpdatedAt = Clock.System.now() - 2.days,
                          snippet =
                              HomeTopicSnippet(
                                  header = SnippetHeader.None,
                                  body = SnippetBody.PlainText("How about this"),
                              ),
                      ),
                  ),
              onClickTopic = {},
              onTogglePin = { _, _ -> },
              onClickTopicSetting = {},
              modifier = modifier,
          )
        },
    )
  }
}
