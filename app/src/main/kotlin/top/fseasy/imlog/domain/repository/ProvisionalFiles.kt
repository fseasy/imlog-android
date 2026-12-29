package top.fseasy.imlog.domain.repository

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel

/**
 * 定义个即将提交的文件的暂存 scope: 如果最终成功，文件提交（路径写入 db）；否则删掉这个文件
 *
 * 通过这个定义，避免在 coroutine 里不断的判断是否协程存活，以及在中间步骤失败时删除临时文件。
 *
 * 与 [top.fseasy.imlog.data.commonmain.storage.TempFileCleaner] 原理类似，但 ProvisionalFileScope 是在
 * domain 域使用
 */
class ProvisionalFileScope internal constructor() {
  private val trackedFiles = MutableStateFlow<Set<AppManagedPathModel>>(emptySet())

  fun <T : AppManagedPathModel> track(path: T): T {
    trackedFiles.update { it + path }
    return path
  }

  /** 原子提交：先检查协程未取消，再在 NonCancellable 下写 DB； 仅当 persist() 返回 true 时解除追踪（保留文件），其余情况退出作用域时自动删除。 */
  suspend fun commitWithDb(
      path: AppManagedPathModel,
      persist: suspend () -> Boolean,
  ): Boolean {
    currentCoroutineContext().ensureActive()
    return withContext(NonCancellable) {
      val committed = persist()
      if (committed) {
        trackedFiles.update { it - path }
      }
      committed
    }
  }

  /** Commit all files in this scope in one transaction. A thrown exception keeps them tracked. */
  suspend fun <T> commitBatchWithDb(persist: suspend () -> T): T {
    currentCoroutineContext().ensureActive()
    return withContext(NonCancellable) {
      persist().also { trackedFiles.value = emptySet() }
    }
  }

  /** 提出所有未提交的文件 */
  internal fun drainUncommitted(): List<AppManagedPathModel> =
      trackedFiles.getAndUpdate { emptySet() }.toList()
}

/** ProvisionalFileScope 与 StorageRepository 配合，方便直接删除未 commited 的文件 */
suspend fun <R> StorageRepository.withProvisionalFiles(
    block: suspend ProvisionalFileScope.() -> R,
): R {
  val scope = ProvisionalFileScope()
  try {
    return scope.block()
  } finally {
    val leftovers = scope.drainUncommitted()
    if (leftovers.isNotEmpty()) {
      withContext(NonCancellable) {
        runSuspendCatching { deleteFiles(leftovers) }
            .onFailure { e ->
              KermitLoggers.storage.w(e) { "Failed to cleanup uncommitted files: $leftovers" }
            }
      }
    }
  }
}
