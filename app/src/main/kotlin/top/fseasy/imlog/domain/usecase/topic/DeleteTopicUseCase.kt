package top.fseasy.imlog.domain.usecase.topic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.avatar.AvatarStorageUseCase

class DeleteTopicUseCase(
    private val topicRepository: TopicRepository,
    private val avatarStorageUseCase: AvatarStorageUseCase,
    private val applicationIoScope: CoroutineScope,
) {
  suspend operator fun invoke(userId: UserId, topicId: TopicId) {
    // 1. 先查出当前头像（以及未来若要一起清理的话题内媒体文件列表，也在此之前查出）
    val oldAvatar = topicRepository.observeTopicOrNull(topicId).firstOrNull()?.avatarModel

    // REVIEW-IGNORE(R05): V1 单主人场景允许重复删除，话题已不存在时仍可返回首页。
    topicRepository.deleteTopic(userId = userId, topicId = topicId)

    // TODO(R11): 删除零行不能证明旧头像已解除引用，清理前需确认删除结果。
    if (oldAvatar is AvatarModel.StorageFile) {
      applicationIoScope.launch {
        avatarStorageUseCase.deleteQuietlyIfStorageFile(oldAvatar)
      }
    }
  }
}
