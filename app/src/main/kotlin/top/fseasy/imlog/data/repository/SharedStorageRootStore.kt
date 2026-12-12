package top.fseasy.imlog.data.repository

import android.net.Uri
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.fseasy.imlog.data.mapper.toSupportedUriOrNull
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.repository.AppStateRepository
import top.fseasy.imlog.domain.repository.DbRunner

/**
 * App 级 SAF 共享存储根目录 URI 的内存缓存与数据库持久化中心。 线程安全，供
 * [top.fseasy.imlog.data.storage.AndroidManagedPathUriResolver] 与 [top.fseasy.imlog.data.storage.AndroidStorageRepository] 等共享。
 */
@Singleton
internal class SharedStorageRootStore
@Inject
constructor(
    private val appStateRepository: AppStateRepository,
    private val dbRunner: DbRunner,
) {

  private val mutex = Mutex()
  private var cacheState: CacheState = CacheState.Uninitialized

  /**
   * 获取当前 App 的 SAF 根目录 [Uri]；优先读内存缓存，未命中则查询数据库并回填缓存。
   *
   * Main-thread safe: 内部数据库查询已由 [dbRunner] 调度至后台线程。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   * @throws top.fseasy.imlog.domain.StorageException.RootUnavailable when uriStr exists while
   *   invalid
   */
  suspend fun get(): Uri? = mutex.withLock {
    when (val current = cacheState) {
      is CacheState.Loaded -> current.uri
      is CacheState.Uninitialized -> {
        val uriStr = dbRunner.read {
          appStateRepository.syncGetSharedStorageRootUri()
        }
        val uri = uriStr?.toSupportedUriOrNull()
        if (uri == null && uriStr != null) {
          throw StorageException.RootUnavailable("Stored RootUri is invalid: $uriStr")
        }
        cacheState = CacheState.Loaded(uri)
        uri
      }
    }
  }

  /**
   * 持久化 [uriStr] 到数据库并同步更新内存缓存（传入 `null` 表示清除授权）。
   *
   * 外部需要先验证 [uriStr] 是合法的 SAF Tree URI 且目录可访问，再传入解析好的 [verifiedUri]。
   *
   * Main-thread safe: 数据库事务由 [dbRunner] 调度至后台线程。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun save(
      uriStr: UriStr?,
      verifiedUri: Uri?,
  ) {
    mutex.withLock {
      dbRunner.writeTransaction {
        appStateRepository.syncSetSharedStorageRootUri(uriStr)
      }
      cacheState = CacheState.Loaded(verifiedUri)
    }
  }
}

private sealed interface CacheState {
  data object Uninitialized : CacheState

  data class Loaded(val uri: Uri?) : CacheState
}
