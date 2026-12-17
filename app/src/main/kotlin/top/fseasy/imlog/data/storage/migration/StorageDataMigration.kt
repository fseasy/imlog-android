package top.fseasy.imlog.data.storage.migration

import android.net.Uri
import top.fseasy.imlog.data.commonmain.migration.StorageDataVersionSpec
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.port.storage.DataMigrationStep

internal interface StorageDataMigration {
  val fromVersion: Int
  val toVersion: Int

  suspend fun migrate(
      ownerUserId: UserId,
      activeRootUri: Uri,
      onProgress: (step: DataMigrationStep, completed: Int, total: Int) -> Unit,
  )
}

internal class StorageDataMigrationRegistry(
    migrations: Iterable<StorageDataMigration>,
) {
  private val byFromVersion: Map<Int, StorageDataMigration> =
      migrations
          .associateBy { it.fromVersion }
          .also { map ->
            // 链条校验直接收在这里，校验逻辑 100% 跨平台纯 Kotlin
            for (version in
                StorageDataVersionSpec.V0_LEGACY until StorageDataVersionSpec.CURRENT_VERSION) {
              val step = map[version]
              require(step != null && step.toVersion == version + 1) {
                "Broken storage data migration chain at version $version -> ${version + 1}"
              }
            }
          }

  operator fun get(fromVersion: Int): StorageDataMigration? = byFromVersion[fromVersion]
}
