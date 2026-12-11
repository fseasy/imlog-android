package top.fseasy.imlog.domain.usecase

import javax.inject.Inject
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

class WelcomeUseCase
@Inject
constructor(
    private val resourceProvider: ResourceProvider,
    private val topicRepository: TopicRepository,
    private val userRepository: UserRepository,
    private val dbRunner: DbRunner,
) {
  /** No exception will be thrown, all will be covered by the CreateFirstTopicResult */
  suspend fun createFirstTopicWithDefaultValueAndMarkInit(
      userId: UserId,
  ): CreateFirstTopicResult {
    if (!shouldReallyCreateDefaultTopic(userId)) {
      return CreateFirstTopicResult.SkipCreate
    }
    val name = resourceProvider.getString(StringResId.TopicInitialName)
    val description = resourceProvider.getString(StringResId.TopicInitialDescription)
    val avatar: TopicAvatarModel = AvatarModel.Preset.random()
    return runSuspendCatching {
          // 1. create new topic 2. mark first topic created
          dbRunner.writeTransaction {
            topicRepository.syncCreateNewTopic(
                creatorId = userId,
                name = name,
                avatarModel = avatar,
                description = description,
            )
            val markSuccess = userRepository.syncMarkUserInitFirstTopicCreated(userId)
            if (!markSuccess) {
              throw IllegalStateException("mark first-topic-created didn't find any records")
            }
          }
        }
        .fold(
            onSuccess = { CreateFirstTopicResult.Success },
            onFailure = { e ->
              KermitLoggers.usecase.e(e) { "CreateDefaultTopic failed due to db error" }
              CreateFirstTopicResult.Failure(e)
            },
        )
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

  private suspend fun shouldReallyCreateDefaultTopic(userId: UserId): Boolean {
    val topicNum =
        runCatching {
          topicRepository.countAllRelatedTopicsForUser(userId)
        }
            .getOrNull() ?: 0L
    return topicNum == 0L
  }
}
