package top.fseasy.imlog.domain.usecase.avatar

import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.PresetAvatar
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.UserAvatarModel
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.repository.StorageRepository

enum class AvatarTarget {
  User,
  Topic,
}

class AvatarStorageUseCase(
    private val storagePathPolicy: StoragePathPolicy,
    private val storageRepository: StorageRepository,
) {
  /** 阶段 1：把裁剪编码后的图片字节直接写入系统临时缓存目录，供预览使用。 100% 纯 Kotlin commonMain */
  suspend fun stageTempAvatar(
      imageBytes: ByteArray,
      filenamePrefix: String,
      outputFormat: AppImageFormat,
  ): AvatarModel.StorageFile {
    val filename =
        storagePathPolicy.buildTimestampedFilename(
            timestamp = Clock.System.now(),
            originalFilename = "${filenamePrefix}${outputFormat.filenameSuffix}",
        )
    val tempPath = storagePathPolicy.buildSystemTemporaryPath(filename)
    val actualPath =
        storageRepository.writeFile(
            filePath = tempPath,
            content = imageBytes,
        )
    return AvatarModel.StorageFile(actualPath)
  }

  /** 阶段 2：将临时文件落盘到持久头像目录（Preset 原样返回） */
  suspend fun persistUserAvatar(avatar: UserAvatarModel): UserAvatarModel =
      persistAvatar(avatar, AvatarTarget.User)

  /** 阶段 2：将临时文件落盘到持久头像目录（Preset 原样返回）。 */
  suspend fun persistTopicAvatar(avatar: TopicAvatarModel): TopicAvatarModel =
      persistAvatar(avatar, AvatarTarget.Topic)

  /** 跳过临时目录，直接将裁剪后的图片字节写入永久头像目录（适用于设置页即时保存场景）。 */
  suspend fun saveAvatarBytes(
      imageBytes: ByteArray,
      filenamePrefix: String,
      outputFormat: AppImageFormat,
      target: AvatarTarget,
  ): AvatarModel.StorageFile {
    val filename =
        storagePathPolicy.buildTimestampedFilename(
            timestamp = Clock.System.now(),
            originalFilename = "${filenamePrefix}${outputFormat.filenameSuffix}",
        )
    val targetPath =
        when (target) {
          AvatarTarget.User -> storagePathPolicy.buildUserAvatarStoragePath(filename)
          AvatarTarget.Topic -> storagePathPolicy.buildTopicAvatarStoragePath(filename)
        }
    val actualPath = storageRepository.writeFile(filePath = targetPath, content = imageBytes)
    return AvatarModel.StorageFile(actualPath)
  }

  private suspend fun <T : PresetAvatar> persistAvatar(
      avatar: AvatarModel<T>,
      target: AvatarTarget,
  ): AvatarModel<T> {
    return when (avatar) {
      is AvatarModel.Preset -> avatar
      is AvatarModel.StorageFile -> {
        val filename = avatar.path.fullRelativePath.last()
        val targetPath =
            when (target) {
              AvatarTarget.User -> storagePathPolicy.buildUserAvatarStoragePath(filename)
              AvatarTarget.Topic -> storagePathPolicy.buildTopicAvatarStoragePath(filename)
            }
        val copied =
            storageRepository.copyFile(
                srcPath = avatar.path,
                targetPath = targetPath,
            )
        AvatarModel.StorageFile(copied.actualPath)
      }
    }
  }

  /**
   * 尽力删除（清理临时文件或回滚孤儿文件时使用，不向外抛非取消异常）
   *
   * Main-thread safe.
   */
  suspend fun deleteQuietlyIfStorageFile(avatar: AvatarModel<*>) {
    if (avatar !is AvatarModel.StorageFile) return
    try {
      storageRepository.deleteFile(avatar.path)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // 忽略清理失败，等待系统清理 cache 或后续兜底
    }
  }
}
