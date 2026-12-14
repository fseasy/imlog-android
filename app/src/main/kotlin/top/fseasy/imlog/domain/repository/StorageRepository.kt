package top.fseasy.imlog.domain.repository

import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.CopiedStorageFile
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MediaDimension
import top.fseasy.imlog.domain.model.message.VideoStreamInfo
import top.fseasy.imlog.domain.port.FileMetadataInspector
import top.fseasy.imlog.domain.port.storage.AppUniformPathUriResolver

/**
 * 设置成功后返回最终的显示名称（列表，因为可能有子目录）.
 *
 * 最终生效根目录的展示名称(创建名字可能和给定名字不同，所以使用返回结果和实际最一致)
 */
data class SetupSharedStorageRootResult(
    val actualSubDirSegments: List<String>,
)

/**
 * 通过查 db index 里的 file metadata 时返回的结果。和 [AttachmentMetadataSnapshot] 相比， 这里不要求 [displayName] 存在。
 */
data class QueriedFileIndexMetadata(
    val displayName: String? = null,
    val fileSize: Long? = null,
    val mimeType: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val duration: Duration? = null,
)

interface StorageRepository {
  /**
   * 校验并设置用户的 SAF 共享存储根目录。 若 [subDirSegments] 非空，会自动在 [pickedRoot] 下创建对应子目录并以其作为最终根目录。
   *
   * @throws StorageException.RootUnavailable 当 [pickedRoot] 非有效 SAF Tree URI 或不可访问时抛出。
   */
  suspend fun setupSharedStorageRoot(
      pickedRoot: UriStr,
      subDirSegments: List<String>,
  ): SetupSharedStorageRootResult

  /**
   * 检查目标**文件或目录**是否存在。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun fileExists(path: AppManagedPathModel): Boolean

  suspend fun fileSizeOrNull(path: AppManagedPathModel.Internal): Long?

  /**
   * 递归创建目录（若已存在则直接复用），并返回实际落盘后的 [AppManagedPathModel]。
   *
   * 之所以要返回实际的路径，是因为 Android SAF 在写/创建文件时，可能在文件名非法、重复等情况下自动改名！
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws StorageException 目录创建或 SAF 路径解析失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun <T : AppManagedPathModel> mkdirs(dirPath: T): T

  /**
   * 将字节数组覆盖写入目标路径（若父目录或文件不存在会自动创建），并返回实际落盘后的 [AppManagedPathModel].
   *
   * 之所以要返回实际的路径，是因为 Android SAF 在写/创建文件时，可能在文件名非法、重复等情况下自动改名！
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @param mimeType 当 [filePath] 包含 Shared 分支时必填；纯 Internal 可为 `null`。
   * @throws IllegalArgumentException 当包含 Shared 分支但 [mimeType] 为 `null` 时抛出。
   * @throws StorageException 当路径解析、创建或写入失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun <T : AppManagedPathModel> writeFile(
      filePath: T,
      content: ByteArray,
      mimeType: String? = null,
  ): T

  /** @throws StorageException */
  suspend fun fileAppendContent(base: AppManagedPathModel, append: AppManagedPathModel)

  /**
   * Rule: Main-thread safe
   *
   * @throws StorageException URI 非法、文件不可读、目标不可写或拷贝 I/O 失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun <T : AppManagedPathModel> copyFile(
      srcPath: AppManagedPathModel,
      targetPath: T,
      srcMimeType: String? = null,
  ): CopiedStorageFile<T>

  /**
   * Rule: Main-thread safe
   *
   * @param srcMimeType 如果 targetPath 是 [AppManagedPathModel.Internal], 则 [srcMimeType]
   *   不必传——无意义；否则，也可以为空，但内部会触发查询
   * @throws StorageException URI 非法、文件不可读、目标不可写或拷贝 I/O 失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun <T : AppManagedPathModel> copyFromUri(
      srcUriStr: UriStr,
      targetPath: T,
      srcMimeType: String? = null,
  ): CopiedStorageFile<T>

  /**
   * 删除单个逻辑路径。
   *
   * Main-thread safe.
   *
   * @return `true` 表示实际删除了至少一份文件；`false` 表示文件原本就不存在。
   * @throws StorageException 当根目录失效、无权限或删除发生 I/O 错误时抛出。
   */
  suspend fun deleteFile(filePath: AppManagedPathModel): Boolean

  /**
   * 尽力删除全部指定路径（不会因单个失败而中断后续删除）。
   *
   * @throws StorageException 若存在任一路径删除失败，在全部尝试完毕后抛出首个异常。
   */
  suspend fun deleteFiles(filePaths: List<AppManagedPathModel>)
}
