package top.fseasy.imlog.domain.usecase.user

import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.User
import top.fseasy.imlog.domain.model.UserPresetAvatar
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.domain.usecase.avatar.AvatarTarget
import top.fseasy.imlog.domain.usecase.avatar.ReplaceAvatarUseCase

class UpdateUserAvatarUseCase(
    private val repository: UserRepository,
    private val replaceAvatar: ReplaceAvatarUseCase,
) {
  suspend fun updateWithPreset(user: User, preset: AvatarModel.Preset<UserPresetAvatar>): Boolean =
      replaceAvatar.withPreset(user.avatarModel) { repository.updateAvatar(user.id, preset) }

  suspend fun updateWithBytes(user: User, bytes: ByteArray, format: AppImageFormat): Boolean =
      replaceAvatar.withBytes(AvatarTarget.User, user.avatarModel, bytes, format) {
        repository.updateAvatar(user.id, it)
      }
}
