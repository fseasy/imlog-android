package top.fseasy.imlog.domain.port.storage

import top.fseasy.imlog.domain.model.AppManagedPathModel

/**
 * 平台级“防止系统相册/媒体库扫描应用私有共享目录”的保护策略。
 * - Android: 在目标共享目录下确保 `.nomedia` 文件存在。
 * - iOS / Desktop: No-op。
 */
interface SharedMediaIndexingGuard {

  /** Main-thread safe. Internal error will be wrap into the Result. */
  suspend fun ensureMediaIndexingExcluded(dir: AppManagedPathModel.Shared): Result<Unit>
}
