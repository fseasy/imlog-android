package top.fseasy.imlog.data.commonmain.storage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel

/** 平台文件基础操作（由各端 Storage 实现提供）- 注意，这里只需要处理 [AppManagedPathModel.Internal], 因为这有它才会有租约问题 */
interface StagingFileOperator {
  /**
   * Rule: main-thread safe
   *
   * @throws CancellationException
   */
  suspend fun exists(path: AppManagedPathModel.Internal): Boolean

  /**
   * Rule: main-thread safe
   *
   * @throws CancellationException
   */
  suspend fun delete(path: AppManagedPathModel.Internal): Boolean
}

/** 租约句柄：谁申请谁释放，重复调用 release() 安全无副作用 */
interface MediaFileLease {
  val path: AppManagedPathModel.Internal

  suspend fun release()
}

/**
 * 放在 data 层，作为 App 全局 @Singleton，由播放器和后台清理任务共享。
 *
 * Android 侧，由 di 注入 singleton, 这里不需要（也不能）注解。
 *
 * 注意：注入的必须得是 single 才行，不然没有用的！
 */
class FileLeaseManager(
    private val fileOperator: StagingFileOperator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  private val mutex = Mutex()
  private val activeCounts = mutableMapOf<AppManagedPathModel.Internal, Int>()
  private val pendingDeletes = mutableSetOf<AppManagedPathModel.Internal>()

  /**
   * 播放器打开 internal 文件前调用：
   * - 文件还在：加租约并返回句柄，保证后续播放期间不会被后台删除
   * - 文件已被删：返回 null（说明后台刚刚转完并删掉了它，调用方重查 DB 的 sharedPath 即可）
   */
  suspend fun acquireIfExists(path: AppManagedPathModel.Internal): MediaFileLease? =
      mutex.withLock {
        val exists = withContext(ioDispatcher) { fileOperator.exists(path) }
        if (!exists) return@withLock null

        activeCounts[path] = (activeCounts[path] ?: 0) + 1
        LeaseImpl(path)
      }

  /**
   * 后台任务写完 shared storage 后，调用此方法清理 internal 文件：
   * - 无人使用：立即删除
   * - 正在播放：记入待删集合，等最后一个播放器 release() 时自动删除
   *
   * No any exception thrown.
   */
  suspend fun requestDelete(path: AppManagedPathModel.Internal) {
    withContext(NonCancellable) {
      mutex.withLock {
        val count = activeCounts[path] ?: 0
        if (count <= 0) {
          pendingDeletes.remove(path)
          safeDelete(path)
        } else {
          pendingDeletes.add(path)
        }
      }
    }
  }

  /** @throws CancellationException */
  private suspend fun safeDelete(path: AppManagedPathModel.Internal) {
    withContext(ioDispatcher) {
      runSuspendCatching { fileOperator.delete(path) }
          .onFailure { e ->
            KermitLoggers.storage.i(e) { "FileLeaseManager delete leased path: $path failed" }
            // 即使极端 IO 异常删除失败，也会由下次启动的 OrphanSweep 兜底清理
            // 这里不再抛任何错误
          }
    }
  }

  private inner class LeaseImpl(
      override val path: AppManagedPathModel.Internal,
  ) : MediaFileLease {
    private var released = false

    override suspend fun release() {
      withContext(NonCancellable) {
        mutex.withLock {
          if (released) return@withLock
          released = true

          val next = (activeCounts[path] ?: 0) - 1
          if (next <= 0) {
            activeCounts.remove(path)
            if (pendingDeletes.remove(path)) {
              safeDelete(path)
            }
          } else {
            activeCounts[path] = next
          }
        }
      }
    }
  }
}
