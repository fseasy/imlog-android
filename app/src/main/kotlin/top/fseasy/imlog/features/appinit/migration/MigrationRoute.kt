package top.fseasy.imlog.features.appinit.migration

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.port.storage.StorageDataMigrationRunner
import top.fseasy.imlog.domain.port.storage.DataMigrationState
import top.fseasy.imlog.domain.port.storage.DataMigrationStep
import top.fseasy.imlog.ui.components.AppOutlinedButton
import javax.inject.Inject

@HiltViewModel
class MigrationViewModel
@Inject
constructor(
  private val migrationRepository: StorageDataMigrationRunner,
) : ViewModel() {

  private val current = MutableStateFlow<DataMigrationState>(DataMigrationState.Idle)
  val state = current.asStateFlow()
  private var owner: UserId? = null
  private var observation: Job? = null

  fun start(userId: UserId) {
    if (owner == userId && observation?.isActive == true) return
    observation?.cancel()
    owner = userId
    current.value = DataMigrationState.Idle
    observation = viewModelScope.launch {
      migrationRepository.startIfNeeded(userId).collect { current.value = it }
    }
  }
}

@Composable
fun MigrationRoute(
    userId: UserId,
    viewModel: MigrationViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()

  BackHandler(enabled = true) {}

  LaunchedEffect(userId) {
    viewModel.start(userId)
  }

  Box(
      modifier = Modifier.fillMaxSize().padding(24.dp),
      contentAlignment = Alignment.Center,
  ) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
          text = stringResource(R.string.migration_screen_title),
          style = MaterialTheme.typography.headlineSmall,
      )

      when (val current = state) {
        DataMigrationState.Idle,
        DataMigrationState.Completed -> {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        is DataMigrationState.Running -> {
          if (current.totalItems > 0) {
            val progress = (current.completedItems.toFloat() / current.totalItems).coerceIn(0f, 1f)
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text(
                text =
                    "${stepText(current.step)} (${current.completedItems}/${current.totalItems})",
                style = MaterialTheme.typography.bodyMedium,
            )
          } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(text = stepText(current.step), style = MaterialTheme.typography.bodyMedium)
          }
          Spacer(modifier = Modifier.height(4.dp))
          Text(
              text = stringResource(R.string.migration_keep_app_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        is DataMigrationState.Failed -> {
          Text(
              text = current.message ?: stringResource(R.string.migration_failed_hint),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
          )
          AppOutlinedButton(
              onClick = { viewModel.start(userId) },
              text = stringResource(R.string.btn_retry),
              icon = Icons.Rounded.Refresh,
          )
        }
      }
    }
  }
}

@Composable
private fun stepText(step: DataMigrationStep): String =
    when (step) {
      DataMigrationStep.CheckingEnvironment -> stringResource(R.string.migration_step_checking)
      DataMigrationStep.PreparingTargetRoot ->
          stringResource(R.string.migration_step_preparing_root)
      DataMigrationStep.MigratingThumbnails -> stringResource(R.string.migration_step_thumbnails)
      DataMigrationStep.MigratingMessageMedia -> stringResource(R.string.migration_step_media)
      DataMigrationStep.CleaningUp -> stringResource(R.string.migration_step_cleaning)
    }
