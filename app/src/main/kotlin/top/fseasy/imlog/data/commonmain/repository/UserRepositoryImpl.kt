package top.fseasy.imlog.data.commonmain.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import top.fseasy.imlog.common.ObserveResult
import top.fseasy.imlog.common.safeObserveFlow
import top.fseasy.imlog.common.safeObserveFlowOrNull
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.migration.StorageDataVersionSpec
import top.fseasy.imlog.domain.model.AuthState
import top.fseasy.imlog.domain.model.User
import top.fseasy.imlog.domain.model.UserAvatarModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.UserInitData
import top.fseasy.imlog.domain.model.UserPreference
import top.fseasy.imlog.domain.repository.AppStateRepository
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.sqldelight.SqlDelightDb
import kotlin.time.Clock
import top.fseasy.imlog.sqldelight.GetUserInitData as GetUserInitDataEntity
import top.fseasy.imlog.sqldelight.User_init_data as UserInitDataEntity
import top.fseasy.imlog.sqldelight.User_preference as UserPreferenceEntity
import top.fseasy.imlog.sqldelight.Users as UserEntity

class UserRepositoryImpl(
    private val database: SqlDelightDb,
    private val appStateRepository: AppStateRepository,
    private val dbRunner: SqlDelightRunner,
    applicationIoScope: CoroutineScope,
) : UserRepository {

  /**
   * 这里使用 `applicationIoScope` 而非 DefaultScope, 是因为底层的 [observeCurrentUserIdOrNull] 是跑在 io
   * 上的，这里做一个简单的映射，跑在哪里都行；但如果用 Default，会导致线程的切换，得不偿失。
   *
   * 另外，这里跑在哪个 scope，和监听的下游(viewModel) 在哪个 scope 也没关系—— StateFlow 是线程安全的热状态容器，
   * 我理解，它就是进程里的一个共享内存吧，不涉及到调度，读、写开销和所在的线程无关——都是都锁控制的。
   */
  override val authState: StateFlow<AuthState> =
      observeCurrentUserIdOrNull()
          .map { uid ->
            if (uid == null) AuthState.Unauthenticated else AuthState.Authenticated(userId = uid)
          }
          .distinctUntilChanged()
          .stateIn(
              scope = applicationIoScope,
              started = SharingStarted.Eagerly,
              initialValue = AuthState.Loading,
          )

  override fun observeCurrentUserIdOrNull(): Flow<UserId?> =
      appStateRepository.observeCurrentUserIdOrNull()

  /** no exception will throw */
  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeUserOrNull(): Flow<User?> =
      safeObserveFlowOrNull({ "Observe User Get exception" }) {
        appStateRepository.observeCurrentUserIdOrNull().flatMapLatest { userId ->
          val id = userId ?: return@flatMapLatest flowOf(null)
          database.userQueries
              .getUserById(id)
              .asFlow()
              .mapToOneOrNull(dbRunner.readDbDispatcher)
              .map {
                it?.toDomain()
              }
        }
      }

  override suspend fun isFirstTopicAutoCreated(userId: UserId): Boolean? = dbRunner.read {
    database.userInitDataQueries.getUserFirstTopicCreated(userId = userId).executeAsOneOrNull()
  }

  override fun observeUserInitData(userId: UserId): Flow<ObserveResult<UserInitData?>> =
      safeObserveFlow({ "Failed to observe AppInit data" }) {
        database.userInitDataQueries
            .getUserInitData(userId = userId)
            .asFlow()
            .mapToOneOrNull(dbRunner.readDbDispatcher)
            .map { row -> row?.toDomain() }
            .distinctUntilChanged()
      }

  /** SYNC fun. expected to be used in withContext(IO) */
  override fun syncMarkUserInitFirstTopicCreated(userId: UserId): Boolean {
    val affectedLine = database.userInitDataQueries.markFirstTopicCreated(userId).value
    return affectedLine > 0L
  }

  override suspend fun updateDataMigrationVersion(userId: UserId, completedVersion: Int): Boolean =
      dbRunner.write {
        database.userInitDataQueries
            .updateDataMigrationVersion(
                userId = userId,
                version = completedVersion,
            )
            .value > 0L
      }

  override suspend fun getDataMigrationVersion(userId: UserId): Int? = dbRunner.read {
    database.userInitDataQueries.getDataMigrationVersion(userId).executeAsOneOrNull()
  }

  /** SYNC fun. expected to be used in withContext(IO) */
  override fun syncMarkUserInitWelcomeShown(userId: UserId): Boolean {
    val affectedLine = database.userInitDataQueries.markWelcomeShown(userId).value
    return affectedLine > 0L
  }

  /** @throws android.database.sqlite.SQLiteException */
  override suspend fun getLatestInitializedUser(): User? = dbRunner.read {
    val userEntity = database.userQueries.getLatestInitializedUser().executeAsOneOrNull()
    userEntity?.toDomain()
  }

  override suspend fun createAndSetCurrentUser(
      username: String,
      avatarModel: UserAvatarModel,
  ): UserId = dbRunner.writeTransaction {
    UserId.random().also { uid ->
      database.transaction {
        syncInsertNewUserIntoUserTable(
            userId = uid,
            username = username,
            avatarModel = avatarModel,
        )
        syncInsertNewUserIntoAppInitDataTable(uid)
        appStateRepository.syncSetCurrentId(uid)
      }
    }
  }

  override suspend fun updateAvatar(userId: UserId, avatar: UserAvatarModel): Boolean =
      dbRunner.write {
        database.userQueries
            .updateAvatarModel(
                avatarModel = avatar,
                updatedAt = Clock.System.now(),
                userId = userId,
            )
            .value > 0L
      }

  // === User Preference data
  override suspend fun getUserPreference(userId: UserId): UserPreference? = dbRunner.read {
    database.userPreferenceQueries.getByUserId(userId).executeAsOneOrNull()?.toDomain()
  }

  // === END of User Preference

  private fun UserEntity.toDomain() =
      User(
          id = id,
          username = username,
          avatarModel = avatar_model,
          lastSignInAt = last_signin_at,
          createdAt = created_at,
      )

  private fun UserPreferenceEntity.toDomain(): UserPreference =
      UserPreference(
          userId = user_id,
          themeMode = theme_mode,
      )

  private fun GetUserInitDataEntity.toDomain(): UserInitData {
    return UserInitData(
        userId = user_id,
        firstTopicCreated = first_topic_created,
        needsDataMigration = data_migration_version < StorageDataVersionSpec.CURRENT_VERSION,
        welcomeShown = welcome_shown,
    )
  }

  private fun syncInsertNewUserIntoUserTable(
      userId: UserId,
      username: String,
      avatarModel: UserAvatarModel,
      now: kotlin.time.Instant = Clock.System.now(),
  ) {
    database.userQueries.insertUser(
        UserEntity(
            id = userId,
            username = username,
            avatar_model = avatarModel,
            last_signin_at = now,
            created_at = now,
            attributes_updated_at = now,
        ),
    )
  }

  private fun syncInsertNewUserIntoAppInitDataTable(userId: UserId) {
    database.userInitDataQueries.insert(
        UserInitDataEntity(
            user_id = userId,
            first_topic_created = false,
            welcome_shown = false,
            data_migration_version = StorageDataVersionSpec.CURRENT_VERSION,
            singleton_guard = 1L, // MUST be 1 to guard singleton
        ),
    )
  }
}
