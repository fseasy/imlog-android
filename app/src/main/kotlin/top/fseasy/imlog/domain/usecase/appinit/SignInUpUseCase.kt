package top.fseasy.imlog.domain.usecase.appinit

import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.UserAvatarModel
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.port.StringArrayResId
import top.fseasy.imlog.domain.repository.AppStateRepository
import top.fseasy.imlog.domain.repository.UserRepository

class SignInUpUseCase(
    private val resourceProvider: ResourceProvider,
    private val userRepository: UserRepository,
    private val appStateRepository: AppStateRepository,
) {

  /** 单用户语义 - 目前只允许 1 个 user */
  suspend fun getLatestInitializedUser() = userRepository.getLatestInitializedUser()

  suspend fun setCurrentUser(userId: UserId) = appStateRepository.setCurrentId(userId)

  /** 建议 Repository 层返回新创建的 User，避免创建后再查一次库 */
  suspend fun createNewUserBySamplingProfile() {
    val username = sampleUsername()
    val avatar = samplePresetAvatar()
    userRepository.createAndSetCurrentUser(username = username, avatarModel = avatar)
  }

  private fun sampleUsername(): String {
    val adjectives = resourceProvider.getStringArray(StringArrayResId.RandomUsernameAdjectives)
    val nouns = resourceProvider.getStringArray(StringArrayResId.RandomUsernameNouns)
    return "${adjectives.random()}${nouns.random()}"
  }

  private fun samplePresetAvatar(): UserAvatarModel = AvatarModel.Preset.random()
}
