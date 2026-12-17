package top.fseasy.imlog.domain.usecase.appinit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.port.FileMetadataInspector
import top.fseasy.imlog.domain.port.LocalizedTimeFormatter
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.port.StringConstantId
import top.fseasy.imlog.domain.port.StringResId
import top.fseasy.imlog.domain.repository.StorageRepository
import kotlin.time.Clock

class InitializeSharedStorageRootUseCase(
    private val resourceProvider: ResourceProvider,
    private val storagePathPolicy: StoragePathPolicy,
    private val storageRepository: StorageRepository,
    private val metadataInspector: FileMetadataInspector,
    private val localizedTimeFormatter: LocalizedTimeFormatter,
) {

  /** @throws top.fseasy.imlog.domain.StorageException when setup shared storage root */
  suspend operator fun invoke(
      selectedUriStr: UriStr,
  ): InitializeStorageResult {
    val setupResult = setupSharedStorageRoot(selectedUriStr).getOrThrow()
    val markerFilename =
        createSharedStorageRootMarkerFile()
            .onFailure { e -> Timber.w(e, "Failed to create marker file. Just Skip") }
            .getOrNull()
    return InitializeStorageResult(
        setupResult,
        markerFilename = markerFilename,
    )
  }

  /**
   * After user select the storage uri, we should then determine use it directly or create a
   * subdirectory with default root name.
   */
  private suspend fun setupSharedStorageRoot(
      pickedUriStr: UriStr,
  ) = runSuspendCatching {
    withContext(Dispatchers.IO) {
      val pickedDirName = metadataInspector.queryDisplayName(pickedUriStr)

      val subDirs =
          if (pickedDirName.isNullOrBlank() || needsCreateSubDirForRoot(pickedDirName)) {
            listOf(defaultSharedStorageRootDirName)
          } else {
            emptyList()
          }

      val repoSetupResult =
          storageRepository.setupSharedStorageRoot(
              pickedUriStr,
              subDirs,
          )
      SetupStorageRootUseCaseResult(
          pickedDirDisplayName = pickedDirName,
          createdSubDirNames = repoSetupResult.actualSubDirSegments,
      )
    }
  }

  /**
   * Create a file to mark the root of the shared-storage
   *
   * @return Result<String> for marker file name
   */
  private suspend fun createSharedStorageRootMarkerFile() = runSuspendCatching {
    val formattedDate = localizedTimeFormatter.formatMediumDate(Clock.System.now())
    val content =
        """
            Root Directory Marker
            Created by app ${resourceProvider.getString(StringResId.AppName)}
            On $formattedDate
        """
            .trimIndent()
    val markerPath = storagePathPolicy.buildSharedStorageRootMarkerFilePath()
    val actualPath =
        storageRepository.writeFile(
            AppManagedPathModel.Shared(
                markerPath.fullRelativePath,
            ),
            content = content.toByteArray(),
            mimeType = "plain/text",
        )
    actualPath.fullRelativePath.last()
  }

  /** 如果选择的目录名不包括 appStaticName, 就创建一个子目录来放 */
  private fun needsCreateSubDirForRoot(selectedDirName: String): Boolean {
    val appStaticName = resourceProvider.getConstString(StringConstantId.AppStaticName)
    return !selectedDirName.contains(appStaticName, ignoreCase = true)
  }

  private val defaultSharedStorageRootDirName =
      "${resourceProvider.getConstString(StringConstantId.AppStaticName)}-storage"
}

/**
 * @param pickedDirDisplayName 为空时表示没查到名字
 * @param createdSubDirNames 为 emptyList 时表示未创建目录
 */
data class SetupStorageRootUseCaseResult(
    val pickedDirDisplayName: String?,
    val createdSubDirNames: List<String>,
)

data class InitializeStorageResult(
    val rootSetupResult: SetupStorageRootUseCaseResult,
    val markerFilename: String?,
)
