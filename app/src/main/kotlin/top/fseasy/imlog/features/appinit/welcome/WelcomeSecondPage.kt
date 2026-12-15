package top.fseasy.imlog.features.appinit.welcome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.R
import top.fseasy.imlog.features.appinit.AppInitEditorialPageLayout
import top.fseasy.imlog.ui.components.AppOutlinedButton
import top.fseasy.imlog.ui.components.AppPrimaryButton

@Composable
internal fun WelcomeSecondPage(
    uiState: WelcomeUiState,
    onStartClick: () -> Unit,
    onRetryTopicClick: () -> Unit,
) {
  AppInitEditorialPageLayout(
      upperContent = {
        val appName = stringResource(R.string.app_name)
        val rawHeadline = stringResource(R.string.welcome_headline, appName)
        val primaryColor = MaterialTheme.colorScheme.primary

        val styledHeadline =
            remember(rawHeadline, appName, primaryColor) {
              buildAnnotatedString {
                append(rawHeadline)
                val appNameIndex = rawHeadline.indexOf(appName)
                if (appNameIndex >= 0) {
                  addStyle(
                      style = SpanStyle(color = primaryColor),
                      start = appNameIndex,
                      end = appNameIndex + appName.length,
                  )
                }
              }
            }

        Text(
            text = styledHeadline,
            style =
                MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 26.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Start,
        )
      },
      lowerContent = {
        Text(
            text = stringResource(R.string.welcome_body),
            style =
                MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Normal,
                ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Start,
        )
      },
      footerContent = {
        val activeError =
            (uiState.topicInitState as? TopicInitState.Failed)?.error ?: uiState.finishError

        if (activeError != null) {
          Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
                text = stringResource(activeError.toStringRes()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            AppOutlinedButton(
                onClick =
                    if (uiState.topicInitState is TopicInitState.Failed) onRetryTopicClick
                    else onStartClick,
                text = stringResource(R.string.btn_retry),
                icon = Icons.Rounded.Refresh,
            )
          }
        } else {
          val isPreparing = uiState.topicInitState is TopicInitState.Preparing
          AppPrimaryButton(
              onClick = onStartClick,
              loading = isPreparing || uiState.isFinishing,
              text = stringResource(R.string.btn_start),
              modifier = Modifier.fillMaxWidth().height(52.dp),
          )
        }
      },
  )
}
