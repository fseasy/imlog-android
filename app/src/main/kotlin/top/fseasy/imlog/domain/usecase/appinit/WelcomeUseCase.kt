package top.fseasy.imlog.domain.usecase.appinit

import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.port.StringResId
import top.fseasy.imlog.domain.repository.DbRunner
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.repository.UserRepository

sealed interface CreateFirstTopicResult {
  data object Success : CreateFirstTopicResult

  data object SkipCreate : CreateFirstTopicResult

  data class Failure(val cause: Throwable) : CreateFirstTopicResult
}

class WelcomeUseCase(
    private val resourceProvider: ResourceProvider,
    private val topicRepository: TopicRepository,
    private val userRepository: UserRepository,
    private val dbRunner: DbRunner,
) {

  /** No exception will be thrown, all will be covered by the CreateFirstTopicResult */
  suspend fun autoCreateFirstTopicAndMark(
      userId: UserId,
  ): CreateFirstTopicResult = runSuspendCatching {
    // 1. 已标记过则直接跳过，零写锁开销
    val firstTopicCreated =
        userRepository.isFirstTopicAutoCreated(userId)
            ?: run {
              KermitLoggers.usecase.e {
                "Query FirstTopicAutoCreated while no records found. Impossible here!"
              }
              throw IllegalStateException(
                  "Call createFirstTopic while no init records for user: $userId",
              )
            }
    if (firstTopicCreated) {
      return@runSuspendCatching CreateFirstTopicResult.SkipCreate
    }

    // 2. 已有 Topic 时仅补齐标记，不重复建表
    val topicNum = topicRepository.countAllRelatedTopicsForUser(userId)
    if (topicNum > 0L) {
      dbRunner.write { syncMarkFirstTopicCreatedOrThrow(userId) }
      return@runSuspendCatching CreateFirstTopicResult.SkipCreate
    }

    // 3. 准备非 DB 资源
    val name = resourceProvider.getString(StringResId.TopicInitialName)
    val description = resourceProvider.getString(StringResId.TopicInitialDescription)
    val avatar: TopicAvatarModel = AvatarModel.Preset.random()

    // 4. 保证「建首个 Topic」与「标记已初始化」同生共死
    dbRunner.writeTransaction {
      topicRepository.syncCreateNewTopic(
          creatorId = userId,
          name = name,
          avatarModel = avatar,
          description = description,
      )
      syncMarkFirstTopicCreatedOrThrow(userId)
    }
    CreateFirstTopicResult.Success
  }
      .getOrElse { e ->
        KermitLoggers.usecase.e(e) { "CreateDefaultTopic failed due to db error" }
        CreateFirstTopicResult.Failure(e)
      }

  /**
   * No exception will be thrown. Use the Result to know if it's success, as well as the exception.
   */
  suspend fun markWelcomeShown(userId: UserId): Result<Unit> = runSuspendCatching {
    dbRunner.write {
      val markSuccess = userRepository.syncMarkUserInitWelcomeShown(userId)
      if (!markSuccess) {
        throw IllegalStateException("mark welcome-shown didn't find any records")
      }
    }
  }
      .onFailure { e ->
        KermitLoggers.usecase.e(e) { "MarkWelcomeShown failed due to db error" }
      }

  private fun syncMarkFirstTopicCreatedOrThrow(userId: UserId) {
    val markSuccess = userRepository.syncMarkUserInitFirstTopicCreated(userId)
    if (!markSuccess) {
      throw IllegalStateException("mark first-topic-created didn't find any records")
    }
  }
}
