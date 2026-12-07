package top.fseasy.imlog.data.repository

import android.net.Uri
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.mapper.toUriOrNull
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.sqldelight.SqlDelightDb

/** SAF 共享存储根目录 URI 的内存缓存与数据库持久化中心。 线程安全，供 [AndroidUriResolver] 与 [StorageRepositoryImpl] 共享。 */
@Singleton
class SharedStorageUserRootStore
@Inject
constructor(
    private val database: SqlDelightDb,
    private val dbRunner: SqlDelightRunner,
) {
  private val mutex = Mutex()
  private val cache = mutableMapOf<UserId, Uri?>()

  /**
   * 获取指定 [userId] 的 SAF 根目录 [Uri]；优先读内存缓存，未命中则查询数据库并回填缓存。
   *
   * Main-thread safe: 内部数据库查询已由 [dbRunner] 调度至后台线程。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun getRootUri(userId: UserId): Uri? = mutex.withLock {
    if (cache.containsKey(userId)) {
      return@withLock cache[userId]
    }
    val uri = dbRunner.read {
      database.userPreferenceQueries
          .getSharedStorageRootUri(userId)
          .executeAsOneOrNull()
          ?.shared_storage_root_uri
          ?.toUriOrNull()
    }
    cache[userId] = uri
    uri
  }

  /**
   * 持久化 [uriStr] 到数据库并同步更新内存缓存（传入 `null` 表示清除授权）。
   *
   * 外部需要先验证 uriStr 是合法的 Uri 且 地址存在
   *
   * Main-thread safe: 数据库事务由 [dbRunner] 调度至后台线程。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun saveRootUriAndUpdateInitData(
      userId: UserId,
      uriStr: UriStr?,
      verifiedUri: Uri?,
  ) {
    mutex.withLock {
      dbRunner.writeTransaction {
        database.userPreferenceQueries.upsertSharedStorageRootUri(
            userId = userId,
            storageRootUri = uriStr,
        )
        database.appInitDataQueries.updateStorageUriSelected(
            isSelected = uriStr != null,
            userId = userId,
        )
      }
      cache[userId] = verifiedUri
    }
  }
}
