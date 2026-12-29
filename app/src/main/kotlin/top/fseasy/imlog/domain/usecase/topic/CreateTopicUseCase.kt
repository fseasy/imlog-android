package top.fseasy.imlog.domain.usecase.topic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.avatar.AvatarStorageUseCase

sealed class CreateTopicException(cause: Throwable) : Exception(cause) {
  class PersistAvatarFailed(cause: Throwable) : CreateTopicException(cause)

  class SaveTopicFailed(cause: Throwable) : CreateTopicException(cause)
}

class CreateTopicUseCase(
    private val avatarStorageUseCase: AvatarStorageUseCase,
    private val topicRepository: TopicRepository,
) {
  suspend operator fun invoke(
      userId: UserId,
      name: String,
      description: String?,
      avatar: TopicAvatarModel,
  ): TopicId = withContext(NonCancellable) {
    // 点击创建即确认。头像落盘、创建事务和文件清理一起完成，不随页面退出中断。
    val persistedAvatar =
        try {
          avatarStorageUseCase.persistTopicAvatar(avatar)
        } catch (e: StorageException) {
          throw CreateTopicException.PersistAvatarFailed(e)
        }

    val topicId =
        try {
          topicRepository.createNewTopic(
              creatorId = userId,
              name = name,
              avatarModel = persistedAvatar,
              description = description,
          )
        } catch (e: CancellationException) {
          // 取消本身不能证明数据库已回滚。
          throw e
        } catch (e: Exception) {
          avatarStorageUseCase.deleteQuietlyIfStorageFile(persistedAvatar)
          throw CreateTopicException.SaveTopicFailed(e)
        }

    avatarStorageUseCase.deleteQuietlyIfStorageFile(avatar)
    topicId
  }
}
