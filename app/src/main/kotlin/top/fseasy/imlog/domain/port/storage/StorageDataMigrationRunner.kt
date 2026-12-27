package top.fseasy.imlog.domain.port.storage

import kotlinx.coroutines.flow.Flow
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
  fun startIfNeeded(userId: UserId): Flow<DataMigrationState>
}
