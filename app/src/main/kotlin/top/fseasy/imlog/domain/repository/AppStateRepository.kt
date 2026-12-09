package top.fseasy.imlog.domain.repository

import kotlinx.coroutines.flow.Flow
import top.fseasy.imlog.data.commonmain.util.ObserveResult
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId

interface AppStateRepository {
  fun observeCurrentUserIdOrNull(): Flow<UserId?>

  suspend fun setCurrentId(userId: UserId)

  fun syncSetCurrentId(userId: UserId)

  /**
   * No exception
   *
   * @return if emit null => Internal error when observing. If observe success, it'll always be
   *   Boolean.
   */
  fun observeHasSetSharedStorageRoot(): Flow<ObserveResult<Boolean>>

  /** Set null means clear the root uri. */
  fun syncSetSharedStorageRootUri(uriStr: UriStr?)

  fun syncGetSharedStorageRootUri(): UriStr?

  /** Export this as it'll be used in UserRepo */
  val sharedStorageRootUriKey: String
}
