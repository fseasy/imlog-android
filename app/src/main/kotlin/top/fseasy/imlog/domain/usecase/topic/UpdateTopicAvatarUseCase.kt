package top.fseasy.imlog.domain.usecase.topic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.firstOrNull
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.avatar.ReplaceAvatarUseCase
import top.fseasy.imlog.domain.usecase.avatar.AvatarTarget

sealed class UpdateTopicAvatarException(cause: Throwable) : Exception(cause) {
  class SaveAvatarFileFailed(cause: Throwable) : UpdateTopicAvatarException(cause)

  class UpdateDatabaseFailed(cause: Throwable) : UpdateTopicAvatarException(cause)
}

class UpdateTopicAvatarUseCase(
    private val topicRepository: TopicRepository,
    private val replaceAvatar: ReplaceAvatarUseCase,
) {
  // REVIEW-IGNORE(R05): 话题已删除时无需提示更新失败，文件清理由写入结果决定。
  suspend fun updateWithPreset(
      userId: UserId,
      topicId: TopicId,
      preset: AvatarModel.Preset<TopicPresetAvatar>,
  ) {
    val old = topicRepository.observeTopicOrNull(topicId).firstOrNull()?.avatarModel
    replaceAvatar.withPreset(old) { persist(userId, topicId, preset) }
  }

  suspend fun updateWithBytes(
      userId: UserId,
      topicId: TopicId,
      imageBytes: ByteArray,
      outputFormat: AppImageFormat,
  ) {
    val old = topicRepository.observeTopicOrNull(topicId).firstOrNull()?.avatarModel
    try {
      replaceAvatar.withBytes(AvatarTarget.Topic, old, imageBytes, outputFormat) {
        persist(userId, topicId, it)
      }
    } catch (e: StorageException) {
      throw UpdateTopicAvatarException.SaveAvatarFileFailed(e)
    }
  }

  private suspend fun persist(
      userId: UserId,
      topicId: TopicId,
      avatar: AvatarModel<TopicPresetAvatar>,
  ): Boolean = try {
    topicRepository.updateAvatarModel(userId, topicId, avatar)
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    throw UpdateTopicAvatarException.UpdateDatabaseFailed(e)
  }
}
