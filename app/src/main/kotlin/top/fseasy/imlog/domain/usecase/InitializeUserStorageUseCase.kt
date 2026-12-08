package top.fseasy.imlog.domain.usecase

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import top.fseasy.imlog.domain.model.SharedStorageRootSource
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.ResourceProvider
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.StringConstantId
import top.fseasy.imlog.domain.repository.StringResId
import top.fseasy.imlog.domain.usecase.pathpolicy.StoragePathPolicy

private data class ConfigStorageRootResult(
    val selectedDirName: String,
    val createdSubDirName: String?,
)

data class InitializeStorageResult(
    val rootDirName: String,
    val markerFilename: String,
)

class InitializeUserStorageUseCase
@Inject
constructor(
    private val resourceProvider: ResourceProvider,
    private val storagePathPolicy: StoragePathPolicy,
    private val storageRepository: StorageRepository,
) {

  suspend operator fun invoke(
      userId: UserId,
      selectedUriStr: UriStr,
  ) = runCatching {
    val determinedResult = configureSharedStorageRoot(selectedUriStr).getOrThrow()
    storageRepository.setSharedStorageRootUriAndUpdateInitData(
        userId,
        determinedResult.rootUriString,
    )
    InitializeStorageResult(
        rootDirName = determinedResult.dirName,
        markerFilename = createSharedStorageRootMarkerFile(userId).getOrThrow(),
    )
  }

  /**
   * After user select the storage uri, we should then determine use it directly or create a
   * subdirectory with default root name.
   */
  private suspend fun configureSharedStorageRoot(
      userId: UserId,
      userSelectedUriStr: UriStr,
  ) = runCatching {
    val selectedPath = AppManagedPathModel.Shared.fromDirect(userSelectedUriStr)
    val selectedDirName = storageRepository.queryDisplayName(selectedPath)

    val subDirs =
        if (selectedDirName.isNullOrBlank() || needsCreateSubDirForRoot(selectedDirName)) {
          listOf(defaultSharedStorageRootDirName)
        } else {
          emptyList()
        }

    val finalDirName =
        storageRepository.setSharedStorageRoot(
            userId,
            SharedStorageRootSource.Direct(userSelectedUriStr),
            subDirs,
        )
    ConfigStorageRootResult(finalDirName.orEmpty())
  }

  /**
   * Create a file to mark the root of the shared-storage
   *
   * @return Result<String> for marker file name
   */
  private suspend fun createSharedStorageRootMarkerFile(userId: UserId) = runCatching {
    val currentDate = LocalDate.now()
    val formattedDate = currentDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
    val content =
        """
            ROOT DIR FOR USER ${userId.value}
            Created by app ${resourceProvider.getString(StringResId.AppName)}
            On $formattedDate
        """
            .trimIndent()
    val markerPath = storagePathPolicy.buildSharedStorageRootMarkerFilePath(userId)
    storageRepository.writeFile(
      AppManagedPathModel.Shared(
            markerPath.fullRelativePath,
            root = SharedStorageRootSource.LookupByUser(userId),
        ),
      content = content.toByteArray(),
      mimeType = "plain/text",
    )
    markerPath.fullRelativePath.last()
  }

  /** 如果选择的目录名不包括 appStaticName, 就创建一个子目录来放 */
  private fun needsCreateSubDirForRoot(selectedDirName: String): Boolean {
    val appStaticName = resourceProvider.getConstString(StringConstantId.AppStaticName)
    return !selectedDirName.contains(appStaticName, ignoreCase = true)
  }

  private val defaultSharedStorageRootDirName =
      "${resourceProvider.getConstString(StringConstantId.AppStaticName)}-storage"
}
