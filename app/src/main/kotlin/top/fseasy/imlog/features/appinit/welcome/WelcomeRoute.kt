package top.fseasy.imlog.features.appinit.welcome

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.features.appinit.EditorialEaseOut
import top.fseasy.imlog.features.appinit.appInitAmbientBackground

@Composable
fun WelcomeRoute(
    userId: UserId,
    modifier: Modifier = Modifier,
    viewModel: WelcomeViewModel =
        hiltViewModel(
            key = "welcome_${userId.value}",
            creationCallback = { factory: WelcomeViewModel.Factory ->
              factory.create(userId.value)
            },
        ),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  WelcomePagerContent(
      uiState = uiState,
      onStartClick = viewModel::startApp,
      onRetryTopicClick = viewModel::retryTopicInit,
      modifier = modifier,
  )
}

@Composable
private fun WelcomePagerContent(
    uiState: WelcomeUiState,
    onStartClick: () -> Unit,
    onRetryTopicClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val pagerState = rememberPagerState(pageCount = { 2 })
  val coroutineScope = rememberCoroutineScope()

  Scaffold(
      modifier = modifier.fillMaxSize(),
      containerColor = MaterialTheme.colorScheme.background,
  ) { paddingValues ->
    Box(
        modifier = Modifier.fillMaxSize().appInitAmbientBackground().padding(paddingValues),
    ) {
      Column(
          modifier = Modifier.fillMaxSize(),
          horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        TwoPageIndicator(
            currentPage = pagerState.currentPage,
            modifier = Modifier.padding(top = 32.dp),
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
          when (page) {
            0 ->
                WelcomeFirstPage(
                    onNextPageClick = {
                      coroutineScope.launch {
                        pagerState.animateScrollToPage(
                            page = 1,
                            animationSpec = tween(420, easing = EditorialEaseOut),
                        )
                      }
                    },
                )
            1 ->
                WelcomeSecondPage(
                    uiState = uiState,
                    onStartClick = onStartClick,
                    onRetryTopicClick = onRetryTopicClick,
                )
          }
        }
      }
    }
  }
}

@Composable
private fun TwoPageIndicator(
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
  Row(
      modifier = modifier,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    repeat(2) { index ->
      val isActive = index == currentPage
      val width by
          animateDpAsState(
              targetValue = if (isActive) 20.dp else 6.dp,
              animationSpec = tween(280, easing = EditorialEaseOut),
              label = "WelcomePageDotWidth",
          )
      Box(
          modifier =
              Modifier.height(4.dp)
                  .width(width)
                  .clip(CircleShape)
                  .background(
                      if (isActive) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.outlineVariant,
                  ),
      )
    }
  }
}
