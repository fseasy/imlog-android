package top.fseasy.imlog.domain.usecase.appinit

import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.port.LocalizedTimeFormatter
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.port.StringResId
import top.fseasy.imlog.domain.port.storage.SharedMediaIndexingGuard
import top.fseasy.imlog.domain.repository.StorageRepository
import kotlin.time.Clock

/**
 * 幂等地确保已挂载的共享存储根目录内部基础设施就绪：
 * 1. 创建/保留根目录 Marker 文件 (`${AppStaticName}.txt`)
 * 2. 创建 `user/` 目录并应用平台媒体索引排除策略（Android 下为 `user/.nomedia`）
 *
 * 同时被正常初始化流程（InitializeSharedStorageRootUseCase）与历史数据迁移复用。
 */
class PrepareSharedStorageLayoutUseCase(
    private val resourceProvider: ResourceProvider,
    private val storagePathPolicy: StoragePathPolicy,
    private val storageRepository: StorageRepository,
    private val localizedTimeFormatter: LocalizedTimeFormatter,
    private val sharedMediaIndexingGuard: SharedMediaIndexingGuard,
) {

  /** 注意：调用这个之前，shared storage root 必须已经被设置完成！因为它依赖了 storageRepository */
  suspend operator fun invoke(): PrepareSharedStorageLayoutResult {
    ensureMediaIndexingGuard().onFailure { e ->
      KermitLoggers.storage.w(e) {
        "Failed to apply media indexing guard on user root dir. Just skip"
      }
    }

    val markerFilename =
        ensureRootMarkerFile()
            .onFailure { e ->
              KermitLoggers.storage.w(e) { "Failed to ensure root marker file. Just skip" }
            }
            .getOrNull()

    return PrepareSharedStorageLayoutResult(markerFilename = markerFilename)
  }

  private suspend fun ensureMediaIndexingGuard(): Result<Unit> {
    val dir = storagePathPolicy.buildMediaIndexingGuardDir()
    return sharedMediaIndexingGuard.ensureMediaIndexingExcluded(dir)
  }

  private suspend fun ensureRootMarkerFile(): Result<String> = runSuspendCatching {
    val markerPath = storagePathPolicy.buildSharedStorageRootMarkerFilePath()
    if (storageRepository.fileExists(markerPath)) {
      return@runSuspendCatching markerPath.fullRelativePath.last()
    }

    val formattedDate = localizedTimeFormatter.formatMediumDate(Clock.System.now())
    val content =
        """
        Root Directory Marker
        Created by app ${resourceProvider.getString(StringResId.AppName)}
        On $formattedDate
        """
            .trimIndent()

    val actualPath =
        storageRepository.writeFile(
            AppManagedPathModel.Shared(markerPath.fullRelativePath),
            content = content.encodeToByteArray(),
            mimeType = "text/plain",
        )
    actualPath.fullRelativePath.last()
  }
}

data class PrepareSharedStorageLayoutResult(
    val markerFilename: String?,
)
