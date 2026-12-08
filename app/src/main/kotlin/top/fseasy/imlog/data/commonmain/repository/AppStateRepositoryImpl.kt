package top.fseasy.imlog.data.commonmain.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.util.safeObserveFlowOrNull
import top.fseasy.imlog.domain.model.DbRetryModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.AppStateRepository
import top.fseasy.imlog.sqldelight.SqlDelightDb

class AppStateRepositoryImpl(
    private val database: SqlDelightDb,
    private val dbRunner: SqlDelightRunner,
) : AppStateRepository {
  /** proxy by UserRepo */
  override fun observeCurrentUserIdOrNull(): Flow<UserId?> =
      safeObserveFlowOrNull({ "Observer current user id failed" }) {
        database.appStateQueries
            .getByKey(StateKey.CURRENT_USER_ID.rawKey)
            .asFlow()
            .mapToOneOrNull(dbRunner.readDbDispatcher)
            .map { it?.value_?.let(::UserId) }
            .distinctUntilChanged()
      }

  override suspend fun setCurrentId(userId: UserId) =
      dbRunner.write(DbRetryModel.TransientError) {
        put(StateKey.CURRENT_USER_ID, userId.value)
      }

  /** A blocking version to set current id, typically used in transaction. */
  override fun syncSetCurrentId(userId: UserId) {
    put(StateKey.CURRENT_USER_ID, userId.value)
  }

  override fun syncSetSharedStorageRootUri(uriStr: UriStr) = put(StateKey.SHARED_STORAGE_ROOT_URI, uriStr.value)

  override val sharedStorageRootUriKey
    get() = StateKey.SHARED_STORAGE_ROOT_URI.rawKey

  private fun getString(key: StateKey, default: String = ""): String =
      database.appStateQueries.getByKey(key.rawKey).executeAsOneOrNull()?.value_ ?: default

  private fun getBoolean(key: StateKey, default: Boolean = false): Boolean =
      getString(key).toBooleanStrictOrNull() ?: default

  private fun getInt(key: StateKey, default: Int = 0): Int = getString(key).toIntOrNull() ?: default

  private fun <T> put(key: StateKey, value: T?) {
    if (value == null) {
      database.appStateQueries.removeByKey(key.rawKey)
    } else {
      database.appStateQueries.upsert(key.rawKey, value.toString())
    }
  }
}

private enum class StateKey(val rawKey: String) {
  CURRENT_USER_ID("current_user_id"),
  SHARED_STORAGE_ROOT_URI("shared_storage_root_uri"),
}
