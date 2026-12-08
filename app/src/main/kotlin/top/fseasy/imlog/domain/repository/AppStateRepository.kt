package top.fseasy.imlog.domain.repository

import kotlinx.coroutines.flow.Flow
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId

interface AppStateRepository {
  fun observeCurrentUserIdOrNull(): Flow<UserId?>

  suspend fun setCurrentId(userId: UserId)

  fun syncSetCurrentId(userId: UserId)

  fun syncSetSharedStorageRootUri(uriStr: UriStr)

  /** Export this as it'll be used in UserRepo */
  val sharedStorageRootUriKey: String
}
