package top.fseasy.imlog

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dagger.hilt.android.AndroidEntryPoint
import top.fseasy.imlog.appentry.AppEntryRoute
import top.fseasy.imlog.appentry.AppEntryUiState
import top.fseasy.imlog.appentry.AppEntryViewModel
import top.fseasy.imlog.features.share.ShareRoute
import top.fseasy.imlog.features.share.readShare
import top.fseasy.imlog.navigation.MainNavHost
import top.fseasy.imlog.ui.commonmain.ExternalFileActions
import top.fseasy.imlog.ui.commonmain.LocalExternalFileActions
import top.fseasy.imlog.ui.commonmain.util.ImTimeFormatter
import top.fseasy.imlog.ui.commonmain.util.LocalImTimeFormatter
import top.fseasy.imlog.ui.theme.ImlogTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
  @Inject lateinit var externalFileActions: ExternalFileActions
  @Inject lateinit var timeFormatter: ImTimeFormatter
  private val appEntryViewModel: AppEntryViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    val splashScreen = installSplashScreen()
    super.onCreate(savedInstanceState)
    splashScreen.setKeepOnScreenCondition {
      appEntryViewModel.uiState.value is AppEntryUiState.Loading
    }

    enableEdgeToEdge(
        navigationBarStyle =
            SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
    )
    window.isNavigationBarContrastEnforced = false

    val sharing = intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE
    setContent {
      ImlogTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
        ) {
          CompositionLocalProvider(
              LocalExternalFileActions provides externalFileActions,
              LocalImTimeFormatter provides timeFormatter,
          ) {
            var sharedTopic by rememberSaveable { mutableStateOf<String?>(null) }
            val pendingShare = sharing && sharedTopic == null
            val share = if (pendingShare) remember { readShare(intent) } else null
            if (pendingShare && share == null) {
              LaunchedEffect(Unit) {
                Toast.makeText(this@MainActivity, R.string.share_invalid, Toast.LENGTH_LONG).show()
                finish()
              }
            } else {
              AppEntryRoute(appEntryViewModel) { userId ->
                if (share == null) {
                  MainNavHost(userId, sharedTopic)
                } else {
                  ShareRoute(userId, share, ::finish, onOpenTopic = { sharedTopic = it.value })
                }
              }
            }
          }
        }
      }
    }
  }
}
