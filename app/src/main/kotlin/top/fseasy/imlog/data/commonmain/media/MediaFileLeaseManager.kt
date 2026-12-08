package top.fseasy.imlog.data.commonmain.media

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.fseasy.imlog.domain.model.AppManagedPathModel

/** 平台文件基础操作（由各端 Storage 实现提供） */
interface StagingFileOperator {
  /**
   * Rule: main-thread safe
   *
   * @throws CancellationException
   */
  suspend fun exists(path: AppManagedPathModel): Boolean

  /**
   * Rule: main-thread safe
   *
   * @throws CancellationException
   */
  suspend fun delete(path: AppManagedPathModel): Boolean
}

/** 租约句柄：谁申请谁释放，重复调用 release() 安全无副作用 */
interface MediaFileLease {
  val path: AppManagedPathModel

  suspend fun release()
}

/**
 * 放在 data 层，作为 App 全局 @Singleton，由播放器和后台清理任务共享。
 *
 * Android 侧，由 di 注入 singleton, 这里不需要（也不能）注解。
 */
class MediaFileLeaseManager(
    private val fileOperator: StagingFileOperator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  private val mutex = Mutex()
  private val activeCounts = mutableMapOf<AppManagedPathModel, Int>()
  private val pendingDeletes = mutableSetOf<AppManagedPathModel>()

  /**
   * 播放器打开 internal 文件前调用：
   * - 文件还在：加租约并返回句柄，保证后续播放期间不会被后台删除
   * - 文件已被删：返回 null（说明后台刚刚转完并删掉了它，调用方重查 DB 的 sharedPath 即可）
   */
  suspend fun acquireIfExists(path: AppManagedPathModel): MediaFileLease? = mutex.withLock {
    val exists = withContext(ioDispatcher) { fileOperator.exists(path) }
    if (!exists) return@withLock null

    activeCounts[path] = (activeCounts[path] ?: 0) + 1
    LeaseImpl(path)
  }

  /**
   * 后台任务写完 shared storage 后，调用此方法清理 internal 文件：
   * - 无人使用：立即删除
   * - 正在播放：记入待删集合，等最后一个播放器 release() 时自动删除
   */
  suspend fun requestDelete(path: AppManagedPathModel) {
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

  private suspend fun safeDelete(path: AppManagedPathModel) {
    withContext(ioDispatcher) {
      try {
        fileOperator.delete(path)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // 即使极端 IO 异常删除失败，也会由下次启动的 OrphanSweep 兜底清理
      }
    }
  }

  private inner class LeaseImpl(
    override val path: AppManagedPathModel,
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
