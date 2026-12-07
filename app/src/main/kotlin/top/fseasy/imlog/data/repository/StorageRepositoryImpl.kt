package top.fseasy.imlog.data.repository

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.fileSize
import kotlin.io.path.writeBytes
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.model.AbsolutePathModel
import top.fseasy.imlog.data.mapper.pathmodel.ensureDirectoryUriOrThrow
import top.fseasy.imlog.data.mapper.pathmodel.ensureFileUriOrThrow
import top.fseasy.imlog.data.mapper.pathmodel.exists
import top.fseasy.imlog.data.mapper.pathmodel.findUriOrThrow
import top.fseasy.imlog.data.mapper.pathmodel.toAbsolutePathOrThrow
import top.fseasy.imlog.data.mapper.pathmodel.toAbsolutePaths
import top.fseasy.imlog.data.mapper.pathmodel.toJavaIoFile
import top.fseasy.imlog.data.mapper.pathmodel.toNioPathOrThrow
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.data.mapper.toUri
import top.fseasy.imlog.data.mapper.toUriOrNull
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.data.model.syncAppendContent
import top.fseasy.imlog.data.util.FileWriteMode
import top.fseasy.imlog.data.util.MediaDurationUtils
import top.fseasy.imlog.data.util.MetadataResolveUtils
import top.fseasy.imlog.data.util.MimeTypeUtils
import top.fseasy.imlog.data.util.UriPathUtil
import top.fseasy.imlog.data.util.WriteDataResult
import top.fseasy.imlog.data.util.copyBetweenUri
import top.fseasy.imlog.data.util.copyUriToFile
import top.fseasy.imlog.data.util.syncDeleteFile as syncDeleteJavaFile
import top.fseasy.imlog.data.util.writeData2Uri
import top.fseasy.imlog.domain.FileIoException
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.model.FileCopyResult
import top.fseasy.imlog.domain.model.FileDeleteResult
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AudioMetadata
import top.fseasy.imlog.domain.model.message.GenericFileMetadata
import top.fseasy.imlog.domain.model.message.ImageMetadata
import top.fseasy.imlog.domain.model.message.VideoMetadata
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.sqldelight.SqlDelightDb

/**
 * TODO: it depends on the context to resolve the path or access path. Maybe it have to be platform
 *   dependent?
 *   Leaves it to future when KMP migration.
 */
@Singleton
class StorageRepositoryImpl
@Inject
constructor(
    private val database: SqlDelightDb,
    @param:ApplicationContext private val context: Context,
    private val dbRunner: SqlDelightRunner,
) : StorageRepository {

  private val storageUriCache = mutableMapOf<UserId, Uri?>()

  override suspend fun getSharedStorageRootUri(userId: UserId): UriStr? = runSuspendCatching {
    getSharedStorageRootUriWithCache(userId)?.toUriStr()
  }
      .onFailure { e -> Timber.w(e, "get SharedStorageRootUri for uid=$userId") }
      .getOrNull()

  /**
   * 1. try to get from cache 2. else get from DB (run in IO thread) currently it's a private
   *    function, as related logics are limited here. You can pull it up to interface after changing
   *    the return type, or create a new proxy api to avoid unnecessary type transforming.
   */
  private suspend fun getSharedStorageRootUriWithCache(userId: UserId): Uri? {
    if (storageUriCache.containsKey(userId)) {
      return storageUriCache[userId]
    }
    // lookup db
    val uri = dbRunner.read {
      database.userPreferenceQueries
          .getSharedStorageRootUri(userId)
          .executeAsOneOrNull()
          ?.shared_storage_root_uri
          ?.toUriOrNull()
    }
    storageUriCache[userId] = uri
    return uri
  }

  override suspend fun setSharedStorageRootUriAndUpdateInitData(
      userId: UserId,
      uriStr: UriStr?,
  ): Result<Unit> = runSuspendCatching {
    val uri = uriStr?.toUri()
    if (uri != null) {
      // validate
      val isExists = UriPathUtil.exists(context, uri, null)
      if (!isExists) {
        throw PathResolveException("Uri: $uriStr doesn't exist")
      }
    }
    dbRunner.writeTransaction {
      database.userPreferenceQueries.upsertSharedStorageRootUri(
          userId = userId,
          storageRootUri = uriStr,
      )
      database.appInitDataQueries.updateStorageUriSelected(
          isSelected = uriStr != null,
          userId = userId,
      )
    }
    storageUriCache[userId] = uri
  }

  override suspend fun resolvePathOrThrow(
      storagePath: StoragePathModel,
  ): List<AbsolutePathModel> =
      storagePath.toAbsolutePaths(
          ::getSharedStorageRootUriWithCache,
          context,
      )

  /** @throws PathResolveException */
  override fun resolveInternalPathOrThrow(
      internalStoragePath: StoragePathModel.Internal,
  ): AbsolutePathModel.AppPathModel = internalStoragePath.toAbsolutePathOrThrow(context)

  /**
   * @throws PathResolveException
   * @throws CancellationException
   */
  override suspend fun resolveSharedPathOrThrow(
      sharedStoragePath: StoragePathModel.Shared,
  ): AbsolutePathModel.UriStrModel =
      sharedStoragePath.toAbsolutePathOrThrow(::getSharedStorageRootUriWithCache, context)

  override suspend fun getDisplayNameOrDefault(uriStr: UriStr, defaultName: String): String =
      uriStr.toUriOrNull()?.let {
        MetadataResolveUtils.getDisplayNameOrDefault(context, it, defaultName)
      } ?: defaultName

  override suspend fun getAudioMetadataOrNull(path: StoragePathModel): AudioMetadata? =
      resolvePathToLastOneOrNull(path)?.let {
        MetadataResolveUtils.resolveAudio(it, context = context)
      }

  override suspend fun getImageMetadataOrNull(path: StoragePathModel): ImageMetadata? =
      resolvePathToLastOneOrNull(path)?.let {
        MetadataResolveUtils.resolveImage(it, context = context)
      }

  override suspend fun getVideoMetadataOrNull(path: StoragePathModel): VideoMetadata? =
      resolvePathToLastOneOrNull(path)?.let {
        MetadataResolveUtils.resolveVideo(it, context = context)
      }

  override suspend fun getGenericFileMetadataOrNull(path: StoragePathModel): GenericFileMetadata? =
      resolvePathToLastOneOrNull(path)?.let {
        MetadataResolveUtils.resolveGenericFile(it, context = context)
      }

  override suspend fun getMimetypeOrNull(path: StoragePathModel): String? =
      resolvePathToLastOneOrNull(path)?.let {
        MimeTypeUtils.getMimeTypeOrNull(it, context = context)
      }

  override suspend fun getMediaDurationOrNull(path: StoragePathModel): Duration? =
      withContext(Dispatchers.IO) {
        when (path) {
          is StoragePathModel.Dual -> getMediaDurationOrNull(path.toInternal())
          is StoragePathModel.Internal -> {
            MediaDurationUtils.getDurationOrNull(path.toNioPathOrThrow(context).toFile())
          }
          is StoragePathModel.Shared -> {
            val uri =
                runSuspendCatching {
                  path.findUriOrThrow(::getSharedStorageRootUriWithCache, context = context)
                }
                    .getOrNull() ?: return@withContext null
            MediaDurationUtils.getDurationOrNull(
                context,
                uri = uri,
            )
          }
        }
      }

  /**
   * Run in IO threads for io parts.
   *
   * @return created dir UriStr if filePath contains Uri, else null.
   * @throws Exception
   */
  override suspend fun mkdirs(filePath: StoragePathModel): UriStr? =
      withContext(Dispatchers.IO) {
        fun mkdirsForInternal(p: StoragePathModel.Internal) =
            p.toNioPathOrThrow(context).createDirectories()

        val uri =
            when (filePath) {
              is StoragePathModel.Dual -> {
                mkdirsForInternal(filePath.toInternal())
                filePath
                    .toShared()
                    .ensureDirectoryUriOrThrow(
                        ::getSharedStorageRootUriWithCache,
                        context = context,
                    )
              }

              is StoragePathModel.Shared ->
                  filePath.ensureDirectoryUriOrThrow(
                      ::getSharedStorageRootUriWithCache,
                      context = context,
                  )

              is StoragePathModel.Internal -> {
                mkdirsForInternal(filePath)
                null
              }
            }
        uri?.toUriStr()
      }

  /**
   * Main-thread safe.
   *
   * @throws CancellationException
   */
  override suspend fun fileExists(path: StoragePathModel): Boolean =
      withContext(Dispatchers.IO) {
        when (path) {
          is StoragePathModel.Dual -> fileExists(path.toInternal()) && fileExists(path.toShared())
          is StoragePathModel.Internal -> {
            runCatching { path.toJavaIoFile(context).exists() }
                .onFailure { e -> Timber.w(e, "check internal path $path exists get exception") }
                .getOrDefault(false)
          }
          is StoragePathModel.Shared -> path.exists(::getSharedStorageRootUriWithCache, context)
        }
      }

  override suspend fun fileSizeOrNull(path: StoragePathModel.Internal): Long? {
    val nioPath = path.toNioPathOrThrow(context)
    return withContext(Dispatchers.IO) {
      try {
        nioPath.fileSize()
      } catch (e: IOException) {
        Timber.w(e, "Failed to get file size of path: $nioPath")
        null
      }
    }
  }

  override suspend fun fileAppendContent(
      base: StoragePathModel,
      append: StoragePathModel,
  ): Boolean {
    val baseAbsolutePath = resolvePathToLastOneOrNull(base) ?: return false
    val appendAbsolutePath = resolvePathToLastOneOrNull(append) ?: return false
    return withContext(Dispatchers.IO) {
      baseAbsolutePath.syncAppendContent(context, appendAbsolutePath)
    }
  }

  /**
   * Run in IO thread in io parts.
   *
   * @param mimeType: set it properly when filePathModel includes Uri.
   * @return sharedStorageUri if filePathModel includes Uri, else null.
   * @throws Exception
   */
  override suspend fun writeFile(
      filePath: StoragePathModel,
      content: ByteArray,
      mimeType: String?,
  ): UriStr? =
      when (filePath) {
        is StoragePathModel.Dual -> {
          val effectiveMimeType =
              requireNotNull(mimeType) { "Must Set mimeType for DualWrite path" }
          writeFileForInternalOnly(filePath.toInternal(), content)
          writeFileForSharedStorageOnly(
              filePath.toShared(),
              content,
              effectiveMimeType,
          )
        }

        is StoragePathModel.Shared -> {
          val effectiveMimeType =
              requireNotNull(mimeType) { "Must Set mimeType for SharedStorageOnly path" }
          writeFileForSharedStorageOnly(filePath, content, effectiveMimeType)
        }

        is StoragePathModel.Internal -> {
          writeFileForInternalOnly(filePath, content)
          null
        }
      }

  /**
   * Run in IO thread
   *
   * @throws Exception
   */
  private suspend fun writeFileForInternalOnly(
      filePath: StoragePathModel.Internal,
      content: ByteArray,
  ) {
    val path = filePath.toNioPathOrThrow(context)
    withContext(Dispatchers.IO) {
      path.createParentDirectories().writeBytes(content)
    }
  }

  /**
   * Run in IO in necessary parts.
   *
   * @throws Exception
   */
  private suspend fun writeFileForSharedStorageOnly(
      filePath: StoragePathModel.Shared,
      content: ByteArray,
      mimeType: String,
  ): UriStr {
    val fileUri =
        filePath.ensureFileUriOrThrow(
            ::getSharedStorageRootUriWithCache,
            context = context,
            mimeType = mimeType,
        )
    when (val r = writeData2Uri(context, tgtFileUri = fileUri, content = content)) {
      is WriteDataResult.Error -> throw r.cause
      is WriteDataResult.Success -> Unit
    }
    return fileUri.toUriStr()
  }

  override suspend fun copyFile(
      srcPath: StoragePathModel,
      targetPath: StoragePathModel,
      srcMimeType: String?,
  ): FileCopyResult = runCatching {
    resolvePathOrThrow(srcPath)
  }
      .fold(
          onSuccess = { srcAbsolutePaths ->
            copyFile(
                srcAbsolutePaths.last(), // Use last to prefer getting local file
                targetPath = targetPath,
                srcMimeType = srcMimeType,
            )
          },
          onFailure = { e ->
            FileCopyResult.Error.SrcOpenUnexpected(e)
          },
      )

  /**
   * Run in IO.
   *
   * No exception thrown.
   *
   * @param srcMimeType - it null, will resolve it internal for Uri type target.
   *
   * TODO: optimize for condition input is a File. currently just transform it to Uri. it's
   *   suboptimal in efficiency and tolerance(permission is restricted in FileProvider)
   */
  override suspend fun copyFile(
      srcAbsolutePath: AbsolutePathModel,
      targetPath: StoragePathModel,
      srcMimeType: String?,
  ): FileCopyResult {
    suspend fun getEffectiveMimeType(): String =
        when (srcMimeType) {
          null -> MimeTypeUtils.getMimeType(srcAbsolutePath, context)
          else -> srcMimeType
        }

    val unifiedSrcUri = runCatching {
      srcAbsolutePath.toUri(context)
    }
        .getOrElse {
          return FileCopyResult.Error.SrcOpenUnexpected(
              IllegalArgumentException("Can't Transform $srcAbsolutePath to Uri"),
          )
        }
    return when (targetPath) {
      is StoragePathModel.Shared ->
          copyUriFile2SharedStorage(
              unifiedSrcUri,
              targetPath,
              getEffectiveMimeType(),
          )

      is StoragePathModel.Internal -> copyUriFile2InternalFile(unifiedSrcUri, targetPath)

      is StoragePathModel.Dual -> {
        copyUriFile2SharedStorage(
            unifiedSrcUri,
            targetPath.toShared(),
            getEffectiveMimeType(),
        )
        copyUriFile2InternalFile(unifiedSrcUri, targetPath.toInternal())
      }
    }
  }

  /** Run in IO thread in io parts. No exception will be thrown */
  private suspend fun copyUriFile2SharedStorage(
      srcUri: Uri,
      pathModel: StoragePathModel.Shared,
      srcMimeType: String,
  ): FileCopyResult {
    val tgtUri =
        pathModel.ensureFileUriOrThrow(
            ::getSharedStorageRootUriWithCache,
            context = context,
            mimeType = srcMimeType,
        )
    return copyBetweenUri(
        context,
        srcUri,
        tgtUri,
        writeMode = FileWriteMode.WRITE_TRUNCATE,
    )
  }

  /** Run in IO thread in io parts. No exception will be thrown */
  private suspend fun copyUriFile2InternalFile(
      srcUri: Uri,
      pathModel: StoragePathModel.Internal,
  ): FileCopyResult {
    val tgtFile = pathModel.toNioPathOrThrow(context).toFile()
    return copyUriToFile(context, srcUri, tgtFile)
  }

  /**
   * Run in IO thread for io parts.
   *
   * Swallow all the exceptions except CancellationException
   */
  override suspend fun deleteFile(
      filePath: StoragePathModel,
  ): FileDeleteResult =
      withContext(Dispatchers.IO) {
        val absolutePaths =
            try {
              resolvePathOrThrow(filePath)
            } catch (e: PathResolveException) {
              Timber.d(e, "deleteFile: error on resolve file path: $filePath")
              return@withContext FileDeleteResult.Error(e)
            }
        if (deleteAbsolutePaths(absolutePaths)) {
          FileDeleteResult.Success
        } else FileDeleteResult.Error(FileIoException("Failed to delete all files: $filePath"))
      }

  override suspend fun deleteFiles(
      filePaths: List<StoragePathModel>,
  ): Boolean =
      withContext(Dispatchers.IO) {
        var resolveAllSuccess = true
        val absolutePaths = filePaths.flatMap { p ->
          try {
            resolvePathOrThrow(p)
          } catch (e: PathResolveException) {
            Timber.d(e, "deleteFile: error on resolve file path: $p")
            resolveAllSuccess = false
            emptyList()
          }
        }
        val deleteAllSuccess = deleteAbsolutePaths(absolutePaths)
        deleteAllSuccess && resolveAllSuccess
      }

  /** make it private, future we'll remove the `AbsolutePathModel` interface */
  private suspend fun deleteAbsolutePaths(
      filePaths: List<AbsolutePathModel>,
  ): Boolean {
    suspend fun deleteAbsolutePath(
        filePath: AbsolutePathModel,
    ): FileDeleteResult {
      when (filePath) {
        is AbsolutePathModel.UriStrModel -> {
          val uri =
              filePath.value.toUriOrNull()
                  ?: return FileDeleteResult.Error(
                      IllegalStateException("Invalid uri str: ${filePath.value}"),
                  )
          return UriPathUtil.deleteUri(context, uri)
        }

        is AbsolutePathModel.AppPathModel -> {
          return withContext(Dispatchers.IO) {
            syncDeleteJavaFile(filePath.value.toFile())
          }
        }
      }
    }
    return withContext(Dispatchers.IO) {
      var allSuccess = true
      for (path in filePaths) {
        when (deleteAbsolutePath(path)) {
          is FileDeleteResult.Error -> allSuccess = false
          // File Not found, delete should view it as success
          is FileDeleteResult.FileNotExist -> Unit
          else -> Unit
        }
      }
      allSuccess
    }
  }

  /** A helper function for internal transforming */
  private suspend fun resolvePathToLastOneOrNull(
      storagePath: StoragePathModel,
  ): AbsolutePathModel? = runCatching {
    resolvePathOrThrow(storagePath)
  }
      .getOrNull()
      ?.last()
}
