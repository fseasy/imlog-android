package top.fseasy.imlog.domain.usecase.avatar

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.withProvisionalFiles

/** 即时更换头像。只有数据库接受新头像后，旧文件才可回收。 */
class ReplaceAvatarUseCase(
    private val avatars: AvatarStorageUseCase,
    private val storage: StorageRepository,
) {
  suspend fun withPreset(
      oldAvatar: AvatarModel<*>?,
      persist: suspend () -> Boolean,
  ): Boolean {
    currentCoroutineContext().ensureActive()
    return withContext(NonCancellable) {
      persist().also { updated ->
        if (updated && oldAvatar != null) avatars.deleteQuietlyIfStorageFile(oldAvatar)
      }
    }
  }

  suspend fun withBytes(
      target: AvatarTarget,
      oldAvatar: AvatarModel<*>?,
      bytes: ByteArray,
      format: AppImageFormat,
      persist: suspend (AvatarModel.StorageFile) -> Boolean,
  ): Boolean = storage.withProvisionalFiles {
    currentCoroutineContext().ensureActive()
    // 写完文件后即使调用方取消，也要先把实际路径交给清理作用域。
    val avatar = withContext(NonCancellable) {
      avatars.saveAvatarBytes(bytes, target, format).also { track(it.path) }
    }
    val updated = commitWithDb(avatar.path) { persist(avatar) }
    if (updated && oldAvatar != null && oldAvatar != avatar) {
      withContext(NonCancellable) { avatars.deleteQuietlyIfStorageFile(oldAvatar) }
    }
    updated
  }
}
