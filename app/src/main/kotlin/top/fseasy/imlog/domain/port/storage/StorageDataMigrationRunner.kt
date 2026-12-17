package top.fseasy.imlog.domain.port.storage

import kotlinx.coroutines.flow.StateFlow
import top.fseasy.imlog.domain.model.UserId

enum class DataMigrationStep {
  CheckingEnvironment,
  PreparingTargetRoot,
  MigratingThumbnails,
  MigratingMessageMedia,
  CleaningUp,
}

sealed interface DataMigrationState {
  data object Idle : DataMigrationState

  data class Running(
      val step: DataMigrationStep,
      val completedItems: Int = 0,
      val totalItems: Int = 0,
  ) : DataMigrationState

  data class Failed(val message: String?) : DataMigrationState

  data object Completed : DataMigrationState
}

interface StorageDataMigrationRunner {
  val state: StateFlow<DataMigrationState>

  suspend fun startIfNeeded(userId: UserId)

  suspend fun retry(userId: UserId)
}
