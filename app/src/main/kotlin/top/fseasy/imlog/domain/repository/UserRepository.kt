package top.fseasy.imlog.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import top.fseasy.imlog.common.ObserveResult
import top.fseasy.imlog.domain.model.AuthState
import top.fseasy.imlog.domain.model.User
import top.fseasy.imlog.domain.model.UserAvatarModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.UserInitData
import top.fseasy.imlog.domain.model.UserPreference

interface UserRepository {
  /** App Level StateFlow for authState. So that any ViewModel can read it without transforming. */
  val authState: StateFlow<AuthState>

  fun observeCurrentUserIdOrNull(): Flow<UserId?>

  fun observeUserOrNull(): Flow<User?>

  /**
   * @throws Exception when create user failed. parent should process it based on the business
   *   logic.
   */
  suspend fun createAndSetCurrentUser(username: String, avatarModel: UserAvatarModel): UserId

  /**
   * main-thread safe.
   *
   * NOTE: App now only allow single user, but use `Latest` to make code self-contained.
   */
  suspend fun getLatestInitializedUser(): User?

  suspend fun getUserPreference(userId: UserId): UserPreference?

  suspend fun updateAvatar(userId: UserId, avatar: UserAvatarModel): Boolean

  // ---- UserInitData Group
  /**
   * if we have already automatically created the first topic in app initialization
   *
   * @return if null, the user wasn't exist (not in app-init table)
   */
  suspend fun isFirstTopicAutoCreated(userId: UserId): Boolean?

  fun observeUserInitData(userId: UserId): Flow<ObserveResult<UserInitData?>>

  /** Needs to run in withContext(IO) */
  fun syncMarkUserInitFirstTopicCreated(userId: UserId): Boolean

  /** Main-thread safe */
  suspend fun updateDataMigrationVersion(userId: UserId, completedVersion: Int): Boolean

  /**
   * Main-thread safe
   *
   * @return null if no records found for this user!
   */
  suspend fun getDataMigrationVersion(userId: UserId): Int?

  /** Needs to run in withContext(IO) */
  fun syncMarkUserInitWelcomeShown(userId: UserId): Boolean
  // ---- ENd of AppInitData Group
}
