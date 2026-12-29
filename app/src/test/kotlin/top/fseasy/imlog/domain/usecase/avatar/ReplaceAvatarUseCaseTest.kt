package top.fseasy.imlog.domain.usecase.avatar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.repository.StorageRepository

class ReplaceAvatarUseCaseTest {
  private val paths = StoragePathPolicy()
  private val old = AvatarModel.StorageFile(paths.buildUserAvatarStoragePath("old.webp"))
  private val files = mutableSetOf<AppManagedPathModel>(old.path)
  private var afterWrite: () -> Unit = {}
  private val storage = object : StorageRepository {
    override suspend fun <T : AppManagedPathModel> writeFile(
        filePath: T, content: ByteArray, mimeType: String?,
    ): T {
      files.add(filePath)
      afterWrite()
      return filePath
    }

    override suspend fun deleteFile(filePath: AppManagedPathModel) = files.remove(filePath)

    override suspend fun deleteFiles(filePaths: List<AppManagedPathModel>) {
      files.removeAll(filePaths.toSet())
    }

    override suspend fun setupSharedStorageRoot(pickedRoot: UriStr, subDirSegments: List<String>) = error("unused")
    override suspend fun fileExists(path: AppManagedPathModel) = path in files
    override suspend fun fileSizeOrNull(path: AppManagedPathModel.Internal) = error("unused")
    override suspend fun <T : AppManagedPathModel> mkdirs(dirPath: T) = error("unused")
    override suspend fun fileAppendContent(base: AppManagedPathModel, append: AppManagedPathModel) = error("unused")
    override suspend fun <T : AppManagedPathModel> copyFile(
        srcPath: AppManagedPathModel, targetPath: T, srcMimeType: String?,
    ) = error("unused")
    override suspend fun <T : AppManagedPathModel> copyFromUri(
        srcUriStr: UriStr, targetPath: T, srcMimeType: String?,
    ) = error("unused")
  }
  private val replace = ReplaceAvatarUseCase(AvatarStorageUseCase(paths, storage), storage)

  @Test
  fun zeroRowsPreserveOldAndDiscardNew() = runBlocking {
    assertFalse(replace.withPreset(old) { false })
    assertEquals(setOf(old.path), files.toSet())
    assertFalse(replace.withBytes(AvatarTarget.User, old, byteArrayOf(1), AppImageFormat.Webp) { false })
    assertEquals(setOf(old.path), files.toSet())
  }

  @Test
  fun cancellationDuringWriteDoesNotCommitOrLeak() = runBlocking {
    lateinit var job: Job
    job = launch {
      afterWrite = { job.cancel() }
      replace.withBytes(AvatarTarget.User, old, byteArrayOf(1), AppImageFormat.Webp) {
        error("cancelled before commit")
      }
    }
    job.join()
    assertTrue(job.isCancelled)
    assertEquals(setOf(old.path), files.toSet())
  }

  @Test
  fun cancellationDuringCommitKeepsReferencedFile() = runBlocking {
    lateinit var job: Job
    lateinit var saved: AvatarModel.StorageFile
    job = launch {
      replace.withBytes(AvatarTarget.User, old, byteArrayOf(1), AppImageFormat.Webp) {
        saved = it
        job.cancel()
        kotlinx.coroutines.yield()
        true
      }
    }
    job.join()
    assertTrue(job.isCancelled)
    assertEquals(setOf(saved.path), files.toSet())
  }
}
