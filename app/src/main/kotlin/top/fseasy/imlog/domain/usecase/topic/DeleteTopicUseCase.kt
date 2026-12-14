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

    // 2. 先执行数据库删除（若抛异常则文件完好无损）
    topicRepository.deleteTopic(userId = userId, topicId = topicId)

    // 3. 数据库删除成功后，后台异步清理持久头像文件
    if (oldAvatar is AvatarModel.StorageFile) {
      applicationIoScope.launch {
        avatarStorageUseCase.deleteQuietlyIfStorageFile(oldAvatar)
      }
    }
  }
}
