package top.fseasy.imlog.domain.usecase.topic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.avatar.AvatarStorageUseCase
import top.fseasy.imlog.domain.usecase.avatar.AvatarTarget

sealed class UpdateTopicAvatarException(cause: Throwable) : Exception(cause) {
  class SaveAvatarFileFailed(cause: Throwable) : UpdateTopicAvatarException(cause)

  class UpdateDatabaseFailed(cause: Throwable) : UpdateTopicAvatarException(cause)
}

class UpdateTopicAvatarUseCase(
    private val topicRepository: TopicRepository,
    private val avatarStorageUseCase: AvatarStorageUseCase,
    private val applicationIoScope: CoroutineScope,
) {
  // REVIEW-IGNORE(R05): V1 换预设或自定义头像期间若话题已删除，无需再提示更新失败。
  // TODO(R11): 两条路径写入零行时都应保留旧头像，只回收确认未被引用的新文件。
  suspend fun updateWithPreset(
      userId: UserId,
      topicId: TopicId,
      preset: AvatarModel.Preset<TopicPresetAvatar>,
  ) {
    val oldAvatar = topicRepository.observeTopicOrNull(topicId).firstOrNull()?.avatarModel
    try {
      topicRepository.updateAvatarModel(
          userId = userId,
          topicId = topicId,
          newAvatarModel = preset,
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      throw UpdateTopicAvatarException.UpdateDatabaseFailed(e)
    }

    if (oldAvatar is AvatarModel.StorageFile) {
      applicationIoScope.launch {
        avatarStorageUseCase.deleteQuietlyIfStorageFile(oldAvatar)
      }
    }
  }

  suspend fun updateWithBytes(
      userId: UserId,
      topicId: TopicId,
      imageBytes: ByteArray,
      outputFormat: AppImageFormat,
  ) {
    val oldAvatar = topicRepository.observeTopicOrNull(topicId).firstOrNull()?.avatarModel

    // 1. 直接写入永久目录
    val newAvatar =
        try {
          avatarStorageUseCase.saveAvatarBytes(
              imageBytes = imageBytes,
              filenamePrefix = "topic_avatar",
              outputFormat = outputFormat,
              target = AvatarTarget.Topic,
          )
        } catch (e: CancellationException) {
          throw e
        } catch (e: StorageException) {
          throw UpdateTopicAvatarException.SaveAvatarFileFailed(e)
        }

    // 2. 更新 DB；若失败，回滚刚写入的新头像文件
    try {
      topicRepository.updateAvatarModel(
          userId = userId,
          topicId = topicId,
          newAvatarModel = newAvatar,
      )
    } catch (e: CancellationException) {
      applicationIoScope.launch { avatarStorageUseCase.deleteQuietlyIfStorageFile(newAvatar) }
      throw e
    } catch (e: Exception) {
      applicationIoScope.launch { avatarStorageUseCase.deleteQuietlyIfStorageFile(newAvatar) }
      throw UpdateTopicAvatarException.UpdateDatabaseFailed(e)
    }

    // TODO(R11): 正常返回也可能影响零行，不能据此认定旧头像可删除。
    if (oldAvatar is AvatarModel.StorageFile && oldAvatar != newAvatar) {
      applicationIoScope.launch {
        avatarStorageUseCase.deleteQuietlyIfStorageFile(oldAvatar)
      }
    }
  }
}
