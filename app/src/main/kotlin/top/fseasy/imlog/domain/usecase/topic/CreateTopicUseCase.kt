package top.fseasy.imlog.domain.usecase.topic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.AvatarModel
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
    private val applicationIoScope: CoroutineScope,
) {
  suspend operator fun invoke(
      userId: UserId,
      name: String,
      description: String?,
      avatar: TopicAvatarModel,
  ): TopicId {
    // 1. 先持久化头像
    val persistedAvatar =
        try {
          avatarStorageUseCase.persistTopicAvatar(avatar)
        } catch (e: CancellationException) {
          throw e
        } catch (e: StorageException) {
          throw CreateTopicException.PersistAvatarFailed(e)
        }

    // 2. 写入数据库；若失败，回滚刚拷贝的永久头像（保留原临时文件以支持重试！）
    val topicId =
        try {
          topicRepository.createNewTopic(
              creatorId = userId,
              name = name,
              avatarModel = persistedAvatar,
              description = description,
          )
        } catch (e: CancellationException) {
          // already canceled, don't directly run.
          applicationIoScope.launch {
            avatarStorageUseCase.deleteQuietlyIfStorageFile(persistedAvatar)
          }
          throw e
        } catch (e: Exception) {
          applicationIoScope.launch {
            avatarStorageUseCase.deleteQuietlyIfStorageFile(persistedAvatar)
          }
          throw CreateTopicException.SaveTopicFailed(e)
        }

    // 3. 数据库确认成功后，再异步清理原**临时文件**
    if (avatar is AvatarModel.StorageFile) {
      applicationIoScope.launch {
        avatarStorageUseCase.deleteQuietlyIfStorageFile(avatar)
      }
    }

    return topicId
  }
}
