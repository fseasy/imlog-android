package top.fseasy.imlog.data.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.div
import top.fseasy.imlog.domain.port.storage.SharedMediaIndexingGuard
import top.fseasy.imlog.domain.repository.StorageRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidSharedMediaIndexingGuard
@Inject
constructor(
    val storageRepository: StorageRepository,
) : SharedMediaIndexingGuard {
  override suspend fun ensureMediaIndexingExcluded(
      dir: AppManagedPathModel.Shared,
  ): Result<Unit> = runSuspendCatching {
    withContext(Dispatchers.IO) {
      val noMediaFilePath = dir / ".nomedia"
      storageRepository.writeFile(
          noMediaFilePath,
          content = byteArrayOf(), // EMPTY FILE
          mimeType = "", // 必须传空串，防止 SAF 自动拼 .bin / .txt
      )
    }
  }
}
