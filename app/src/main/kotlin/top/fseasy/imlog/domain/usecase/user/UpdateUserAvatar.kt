package top.fseasy.imlog.domain.usecase.user

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.fseasy.imlog.domain.model.UserAvatarModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.domain.usecase.avatar.AvatarStorageUseCase

class UpdateUserAvatarUseCase(
    private val avatarStorageUseCase: AvatarStorageUseCase,
    private val userRepository: UserRepository,
    private val applicationIoScope: CoroutineScope,
) {
  suspend operator fun invoke(
      userId: UserId,
      newAvatar: UserAvatarModel,
      oldAvatar: UserAvatarModel?,
  ) {
    val persisted = avatarStorageUseCase.persistUserAvatar(newAvatar)
    try {
      userRepository.updateAvatar(userId, persisted)
    } catch (e: Throwable) {
      avatarStorageUseCase.deleteQuietlyIfStorageFile(persisted)
      throw e
    }
    applicationIoScope.launch {
      avatarStorageUseCase.deleteQuietlyIfStorageFile(newAvatar) // 清掉临时文件
      if (oldAvatar != null && oldAvatar != persisted) {
        avatarStorageUseCase.deleteQuietlyIfStorageFile(oldAvatar) // 顺手清掉旧头像文件
      }
    }
  }
}
