package top.fseasy.imlog.data.commonmain.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.util.ObserveResult
import top.fseasy.imlog.data.commonmain.util.safeObserveFlow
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
        syncSetCurrentId(userId)
      }

  /** A blocking version to set current id, typically used in transaction. */
  override fun syncSetCurrentId(userId: UserId) {
    putStringOrDelete(StateKey.CURRENT_USER_ID, userId.value)
  }

  override fun observeHasSetSharedStorageRoot(): Flow<ObserveResult<Boolean>> =
      safeObserveFlow({ "observe hasSetSharedStorageRoot failed" }) {
        database.appStateQueries
            .hasKeySet(StateKey.SHARED_STORAGE_ROOT_URI.rawKey)
            .asFlow()
            .mapToOne(dbRunner.readDbDispatcher)
            .distinctUntilChanged()
      }

  override fun syncSetSharedStorageRootUri(uriStr: UriStr?) =
      putStringOrDelete(StateKey.SHARED_STORAGE_ROOT_URI, uriStr?.value)

  override fun syncGetSharedStorageRootUri(): UriStr? =
      getString(StateKey.SHARED_STORAGE_ROOT_URI)?.let(::UriStr)

  override val sharedStorageRootUriKey
    get() = StateKey.SHARED_STORAGE_ROOT_URI.rawKey

  private fun getString(key: StateKey): String? =
      database.appStateQueries.getByKey(key.rawKey).executeAsOneOrNull()?.value_

  //  private fun getBoolean(key: StateKey): Boolean? = getString(key)?.toBooleanStrictOrNull()
  //
  //  private fun getInt(key: StateKey): Int? = getString(key)?.toIntOrNull()

  /** if value is null, remove the key */
  private fun putStringOrDelete(key: StateKey, value: String?) {
    if (value == null) {
      database.appStateQueries.removeByKey(key.rawKey)
    } else {
      database.appStateQueries.upsert(key.rawKey, value)
    }
  }
}

private enum class StateKey(val rawKey: String) {
  CURRENT_USER_ID("current_user_id"),
  SHARED_STORAGE_ROOT_URI("shared_storage_root_uri"),
}
