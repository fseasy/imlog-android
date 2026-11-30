package top.fseasy.imlog.domain.repository

import top.fseasy.imlog.data.commonmain.model.AbsolutePathModel
import top.fseasy.imlog.domain.model.message.AudioMetadata
import top.fseasy.imlog.domain.model.FileCopyResult
import top.fseasy.imlog.domain.model.FileDeleteResult
import top.fseasy.imlog.domain.model.message.GenericFileMetadata
import top.fseasy.imlog.domain.model.message.ImageMetadata
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.VideoMetadata

data class SavedMedia(
    val filename: String,
    val originalFilename: String,
    val fileSize: Long,
    val thumbnailFilename: String?,
    val mimeType: String,
    val duration: Long?, // for video, audio
    val width: Int?,
    val height: Int?,
)

sealed interface MediaSaveResult {
  /** Full/relative path/uri will be dynamically calculated */
  data class Success(val savedMedia: SavedMedia) : MediaSaveResult

  sealed interface Failure : MediaSaveResult {
    val cause: Throwable

    data class TgtInvalid(override val cause: Throwable) : Failure

    data class SrcInvalid(override val cause: Throwable) : Failure

    data class Unexpected(override val cause: Throwable) : Failure
  }
}

/**
 * StorageRepository: 1. thumbnail root dir 2. manage media-storage-root-uri 3. save message media
 * file NOTE: in the api, we use `String` instead of Uri to follow the clean rule.
 */
interface StorageRepository {

  /**
   * StorageRepo will hold the shared storage root uri for each user. save uri to user preference
   * and update flag field in app-init-data table.
   *
   * @param uriStr if null, will reset the init-data.
   */
  suspend fun setSharedStorageRootUriAndUpdateInitData(
      userId: UserId,
      uriStr: UriStr?,
  ): Result<Unit>

  suspend fun getSharedStorageRootUri(userId: UserId): UriStr?

  /** Run in IO. No exception will be thrown. (all will be swallowed and return default) */
  suspend fun getDisplayNameOrDefault(uriStr: UriStr, defaultName: String): String

  /**
   * Transform @StoragePathModel to absolute path models (DuralWrite will get 2 models!) without
   * creating non-existed uri or files. if this is a StoragePathModel.DuralWrite, will return a list
   * ordering in `[UriStrModel, FileModel]`
   *
   * io parts run in IO.
   *
   * @throws top.fseasy.imlog.domain.PathResolveException
   */
  suspend fun resolvePathOrThrow(
      storagePath: StoragePathModel,
  ): List<AbsolutePathModel>

  /**
   * Transform @StoragePathModel.InternalOnly to absolute path model without creating non-existed
   * file. The input and return is more explicit compared to the version of param=StoragePathModel
   * one.
   *
   * Pure CPU working without io.
   *
   * @throws top.fseasy.imlog.domain.PathResolveException
   */
  fun resolveInternalPathOrThrow(
      internalStoragePath: StoragePathModel.Internal,
  ): AbsolutePathModel.AppPathModel

  /**
   * Transform @StoragePathModel.SharedStorageOnly to absolute path model without creating
   * non-existed uri. The input and return is more explicit compared to the version of
   * param=StoragePathModel one.
   *
   * io parts run in IO.
   *
   * @throws top.fseasy.imlog.domain.PathResolveException
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun resolveSharedPathOrThrow(
      sharedStoragePath: StoragePathModel.Shared,
  ): AbsolutePathModel.UriStrModel

  /**
   * Run in IO thread in io parts. It's effective both for file & directory
   *
   * TODO: currently we only impl the Internal api. for Shared, we need another overload function.
   *   DON't impl a function that accept the direct StoragePathModel, as it has `Dual` subtype.
   */
  suspend fun fileExists(path: StoragePathModel.Internal): Boolean

  /**
   * Run in IO thread in io parts.
   *
   * NO Exception!
   *
   * @return size in bytes if it's a regular file. Else return null. Generally, it occurs only if
   *   path not exists. NOTE: for Directory, it returns the dirs-file size, not the accumulated size
   *   of files it contains.
   */
  suspend fun fileSizeOrNull(path: StoragePathModel.Internal): Long?

  /**
   * Run in IO thread in io parts.
   *
   * NO catchable Exception! some system level exception will be raised.
   *
   * @return size in bytes if it's a regular file. Else return null. Generally, it occurs only if
   *   path not exists. NOTE: for Directory, it returns the dirs-file size, not the accumulated size
   *   of files it contains.
   */
  suspend fun fileAppendContent(base: StoragePathModel, append: StoragePathModel): Boolean

  /**
   * Run in IO thread in io parts.
   *
   * @param mimeType: set it properly when filePathModel includes Uri.
   * @return sharedStorageUri if filePathModel includes Uri, else null.
   * @throws Exception
   */
  suspend fun writeFile(
      filePath: StoragePathModel,
      content: ByteArray,
      mimeType: String?,
  ): UriStr?

  /**
   * Run in IO threads for io parts.
   *
   * @return created dir UriStr if filePath contains Uri, else null.
   * @throws Exception
   */
  suspend fun mkdirs(filePath: StoragePathModel): UriStr?

  /**
   * Run in IO.
   *
   * No exception thrown.
   *
   * @param srcMimeType - it null, will resolve it internal for Uri type target. For condition where
   *   targetPath is InternalOnly, leave it to null as it's not needed
   *
   * TODO: optimize for condition input is a File. currently just transform it to Uri. it's
   *   suboptimal in efficiency and tolerance(permission is restricted in FileProvider)
   */
  suspend fun copyFile(
      srcPath: StoragePathModel,
      targetPath: StoragePathModel,
      srcMimeType: String? = null,
  ): FileCopyResult

  /**
   * Run in IO.
   *
   * No exception thrown.
   *
   * @param srcMimeType - it null, will resolve it internal for Uri type target. For condition where
   *   targetPath is InternalOnly, leave it to null as it's not needed
   *
   * TODO: optimize for condition input is a File. currently just transform it to Uri. it's
   *   suboptimal in efficiency and tolerance(permission is restricted in FileProvider)
   */
  suspend fun copyFile(
      srcAbsolutePath: AbsolutePathModel,
      targetPath: StoragePathModel,
      srcMimeType: String? = null,
  ): FileCopyResult

  /**
   * Run in IO thread in io parts. Swallow all the exceptions except CancellationException
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun deleteFile(
      filePath: StoragePathModel,
  ): FileDeleteResult

  /**
   * Run in IO thread in io parts. Swallow all the exceptions except CancellationException
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun deleteFiles(
    filePaths: List<StoragePathModel>,
  ): Boolean

  /**
   * No exception will be thrown. If path is invalid, return null. else return metadata that might
   * be inaccurate in edge condition where data is corrupted.
   *
   * Run in IO threads.
   */
  suspend fun getAudioMetadataOrNull(path: StoragePathModel): AudioMetadata?

  /**
   * No exception will be thrown. If uri invalid, return null. else return metadata that might be
   * inaccurate in edge condition where data is corrupted.
   *
   * Run in IO threads.
   */
  suspend fun getImageMetadataOrNull(path: StoragePathModel): ImageMetadata?

  /**
   * No exception will be thrown. If uri invalid, return null. else return metadata that might be
   * inaccurate in edge condition where data is corrupted.
   *
   * Run in IO threads.
   */
  suspend fun getVideoMetadataOrNull(path: StoragePathModel): VideoMetadata?

  /**
   * No exception will be thrown. If uri invalid, return null. else return metadata
   *
   * Run in IO threads.
   */
  suspend fun getGenericFileMetadataOrNull(path: StoragePathModel): GenericFileMetadata?

  /**
   * No exception will be thrown. If uri invalid, return null. else return mimetype
   *
   * Run in IO threads.
   */
  suspend fun getMimetypeOrNull(path: StoragePathModel): String?

  suspend fun getMediaDurationOrNull(path: StoragePathModel): kotlin.time.Duration?
}
