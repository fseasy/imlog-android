package top.fseasy.imlog.data.commonmain.storage

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.repository.StorageRepository

/**
 * 作用域级别的临时文件清理器（配合 ViewModel.addCloseable 使用）。
 *
 * 注意：每个需要管理临时文件的 ViewModel 必须持有独立实例，切勿注册为全局单例。
 */
class TempFileCleaner(
    private val storageRepository: StorageRepository,
    private val applicationIoScope: CoroutineScope,
    private val logger: Logger = KermitLoggers.storage,
) : AutoCloseable {

  private val trackedFiles = MutableStateFlow<Set<AppManagedPathModel.Internal>>(emptySet())

  fun track(path: AppManagedPathModel.Internal) {
    trackedFiles.update { it + path }
  }

  /** 当文件已被外部 UseCase 消费并删除（例如创建 Topic 成功）时，仅移除追踪即可 */
  fun untrack(path: AppManagedPathModel.Internal) {
    trackedFiles.update { it - path }
  }

  /** 取消追踪并立即异步删除（例如用户选了新图，替换掉旧的临时图） */
  fun delete(path: AppManagedPathModel.Internal) {
    trackedFiles.update { it - path }
    applicationIoScope.launch {
      runSuspendCatching { storageRepository.deleteFile(path) }
          .onFailure { e ->
            logger.w(e) { "Failed to delete temp file: $path" }
          }
    }
  }

  override fun close() {
    val leftovers = trackedFiles.getAndUpdate { emptySet() }
    if (leftovers.isEmpty()) return
    applicationIoScope.launch {
      runSuspendCatching { storageRepository.deleteFiles(leftovers.toList()) }
          .onFailure { e -> logger.w(e) { "Failed to cleanup leftover temp files: $leftovers" } }
    }
  }
}
