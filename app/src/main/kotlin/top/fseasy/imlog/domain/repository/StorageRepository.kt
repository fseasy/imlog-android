package top.fseasy.imlog.domain.repository

import kotlin.time.Duration
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.CopiedStorageFile
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AudioMetadata
import top.fseasy.imlog.domain.model.message.GenericFileMetadata
import top.fseasy.imlog.domain.model.message.ImageMetadata
import top.fseasy.imlog.domain.model.message.VideoMetadata

interface StorageRepository {
  suspend fun getSharedStorageRootUri(userId: UserId): UriStr?

  /** @throws StorageException.RootUnavailable 当选择的根目录不可访问时抛出 */
  suspend fun setSharedStorageRootUriAndUpdateInitData(userId: UserId, uriStr: UriStr?)

  suspend fun getDisplayNameOrDefault(uriStr: UriStr, defaultName: String): String

  suspend fun getAudioMetadataOrNull(path: StoragePathModel): AudioMetadata?

  suspend fun getImageMetadataOrNull(path: StoragePathModel): ImageMetadata?

  suspend fun getVideoMetadataOrNull(path: StoragePathModel): VideoMetadata?

  suspend fun getGenericFileMetadataOrNull(path: StoragePathModel): GenericFileMetadata?

  suspend fun getMimetypeOrNull(path: StoragePathModel): String?

  suspend fun getMediaDurationOrNull(path: StoragePathModel): Duration?

  suspend fun fileExists(path: StoragePathModel): Boolean

  suspend fun fileSizeOrNull(path: StoragePathModel.Internal): Long?

  /** @throws StorageException */
  suspend fun mkdirs(filePath: StoragePathModel): StoragePathModel

  /** @throws StorageException */
  suspend fun writeFile(
      filePath: StoragePathModel,
      content: ByteArray,
      mimeType: String? = null,
  ): StoragePathModel

  /** @throws StorageException */
  suspend fun fileAppendContent(base: StoragePathModel, append: StoragePathModel)

  /** @throws StorageException */
  suspend fun copyFile(
      srcPath: StoragePathModel,
      targetPath: StoragePathModel,
      srcMimeType: String? = null,
  ): CopiedStorageFile

  /** @throws StorageException */
  suspend fun copyFromUri(
      srcUriStr: UriStr,
      targetPath: StoragePathModel,
      srcMimeType: String? = null,
  ): CopiedStorageFile

  /**
   * 删除单个逻辑路径。
   *
   * @return `true` 表示实际删除了至少一份文件；`false` 表示文件原本就不存在。
   * @throws StorageException 当根目录失效、无权限或删除发生 I/O 错误时抛出。
   */
  suspend fun deleteFile(filePath: StoragePathModel): Boolean

  /**
   * 尽力删除全部指定路径（不会因单个失败而中断后续删除）。
   *
   * @throws StorageException 若存在任一路径删除失败，在全部尝试完毕后抛出首个异常。
   */
  suspend fun deleteFiles(filePaths: List<StoragePathModel>)
}
