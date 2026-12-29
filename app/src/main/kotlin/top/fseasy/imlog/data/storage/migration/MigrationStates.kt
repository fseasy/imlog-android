package top.fseasy.imlog.data.storage.migration

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.port.storage.DataMigrationState
import top.fseasy.imlog.domain.port.storage.DataMigrationStep
import top.fseasy.imlog.domain.port.task.BackgroundTaskState

internal fun migrationStates(
    isCurrent: suspend () -> Boolean,
    schedule: () -> Flow<BackgroundTaskState>,
): Flow<DataMigrationState> = flow<DataMigrationState> {
  if (isCurrent()) {
    emit(DataMigrationState.Completed)
    return@flow
  }
  schedule().collect { task ->
    val checking = DataMigrationStep.CheckingEnvironment
    emit(when (task) {
      BackgroundTaskState.Enqueued, BackgroundTaskState.Blocked -> DataMigrationState.Running(checking)
      is BackgroundTaskState.Running -> DataMigrationState.Running(
          DataMigrationStep.entries.find { it.name == task.step } ?: checking,
          task.completed, task.total)
      is BackgroundTaskState.Failed -> DataMigrationState.Failed(null)
      BackgroundTaskState.Cancelled, BackgroundTaskState.NotFound, BackgroundTaskState.Succeeded ->
          if (isCurrent()) DataMigrationState.Completed else DataMigrationState.Failed(null)
    })
  }
}.catch { error ->
  if (error is CancellationException || error !is Exception) throw error
  KermitLoggers.storage.e(error) { "Failed to schedule or observe migration" }
  emit(DataMigrationState.Failed(null))
}
