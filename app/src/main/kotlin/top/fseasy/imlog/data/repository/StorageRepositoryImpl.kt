package top.fseasy.imlog.data.repository

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.mapper.ResolveUriError
import top.fseasy.imlog.data.mapper.ResolveUriResult
import top.fseasy.imlog.data.mapper.StoragePathToUriResolver
import top.fseasy.imlog.data.mapper.getOrThrow
import top.fseasy.imlog.data.mapper.toStorageException
import top.fseasy.imlog.data.mapper.toUriOrNull
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.data.media.metaresolver.FileMetadataResolver
import top.fseasy.imlog.data.media.metaresolver.MimeTypeUtils
import top.fseasy.imlog.data.util.MediaDurationUtils
import top.fseasy.imlog.data.util.io.DeleteFileResult
import top.fseasy.imlog.data.util.io.FileCopyResult
import top.fseasy.imlog.data.util.io.FileWriteMode
import top.fseasy.imlog.data.util.io.SafTreePathUtil
import top.fseasy.imlog.data.util.io.WriteDataResult
import top.fseasy.imlog.data.util.io.copyOnUri
import top.fseasy.imlog.data.util.io.deleteUri
import top.fseasy.imlog.data.util.io.writeData2Uri
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.CopiedStorageFile
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AudioMetadata
import top.fseasy.imlog.domain.model.message.GenericFileMetadata
import top.fseasy.imlog.domain.model.message.ImageMetadata
import top.fseasy.imlog.domain.model.message.VideoMetadata
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.sqldelight.SqlDelightDb

@Singleton
class StorageRepositoryImpl
@Inject
constructor(
    private val database: SqlDelightDb,
    @param:ApplicationContext private val context: Context,
    private val dbRunner: SqlDelightRunner,
    private val uriRootStore: SharedStorageUserRootStore,
    private val resolver: StoragePathToUriResolver,
) : StorageRepository {

  private val rootUriMutex = Mutex()
  private val storageUriCache = mutableMapOf<UserId, Uri?>()

  /**
   * 获取用户当前授权的 SAF 根目录 URI 字符串；未配置或查询异常时返回 `null`。
   *
   * Main-thread safe: 内部已切至 IO 线程查询数据库。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getSharedStorageRootUri(userId: UserId): UriStr? = runSuspendCatching {
    uriRootStore.getRootUri(userId)?.toUriStr()
  }
      .onFailure { e -> Timber.w(e, "get SharedStorageRootUri failed for uid=$userId") }
      .getOrNull()

  /**
   * 校验并保存用户选择的 SAF 根目录 URI（传入 `null` 表示清除授权），并同步更新初始化状态。
   *
   * Main-thread safe: SAF 校验与数据库事务均在后台线程执行。
   *
   * @param uriStr 传 null 表示清空
   * @throws StorageException.RootUnavailable 当 [uriStr] 格式非法或目录不可访问时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun setSharedStorageRootUriAndUpdateInitData(
      userId: UserId,
      uriStr: UriStr?,
  ) {
    val uri =
        if (uriStr != null) {
          val parsed =
              uriStr.toUriOrNull()
                  ?: throw StorageException.RootUnavailable("Invalid root URI: $uriStr")
          val isExists = SafTreePathUtil.exists(context, parsed, null)
          if (!isExists) {
            throw StorageException.RootUnavailable(
                "Root URI doesn't exist or inaccessible: $uriStr",
            )
          }
          parsed
        } else {
          null
        }
    uriRootStore.saveRootUriAndUpdateInitData(userId, uriStr = uriStr, verifiedUri = uri)
  }

  /**
   * 解析 URI 的显示名称，解析失败或 URI 无效时返回 [defaultName]。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getDisplayNameOrDefault(uriStr: UriStr, defaultName: String): String =
      withContext(Dispatchers.IO) {
        uriStr.toUriOrNull()?.let {
          FileMetadataResolver.getDisplayNameOrDefault(context, it, defaultName)
        } ?: defaultName
      }

  /**
   * 获取音频元数据；文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getAudioMetadataOrNull(path: StoragePathModel): AudioMetadata? =
      withContext(Dispatchers.IO) {
        resolver.resolveForReadOrNull(path)?.let {
          FileMetadataResolver.resolveAudio(context, it)
        }
      }

  /**
   * 获取图片元数据；文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getImageMetadataOrNull(path: StoragePathModel): ImageMetadata? =
      withContext(Dispatchers.IO) {
        resolver.resolveForReadOrNull(path)?.let {
          FileMetadataResolver.resolveImage(context, it)
        }
      }

  /**
   * 获取视频元数据；文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getVideoMetadataOrNull(path: StoragePathModel): VideoMetadata? =
      withContext(Dispatchers.IO) {
        resolver.resolveForReadOrNull(path)?.let {
          FileMetadataResolver.resolveVideo(context, it)
        }
      }

  /**
   * 获取通用文件元数据；文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getGenericFileMetadataOrNull(path: StoragePathModel): GenericFileMetadata? =
      withContext(Dispatchers.IO) {
        resolver.resolveForReadOrNull(path)?.let {
          FileMetadataResolver.resolveGenericFile(context, it)
        }
      }

  /**
   * 获取文件 MIME 类型；文件不存在或无法识别时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getMimetypeOrNull(path: StoragePathModel): String? =
      withContext(Dispatchers.IO) {
        resolver.resolveForReadOrNull(path)?.let {
          MimeTypeUtils.getMimeTypeOrNull(context, it)
        }
      }

  /**
   * 获取音视频时长；[StoragePathModel.Dual] 优先读取 Internal，不可用时回退到 Shared。 文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getMediaDurationOrNull(path: StoragePathModel): Duration? =
      withContext(Dispatchers.IO) {
        when (path) {
          is StoragePathModel.Internal -> getInternalMediaDurationOrNull(path)
          is StoragePathModel.Shared ->
              resolver.resolveForReadOrNull(path)?.let {
                MediaDurationUtils.getDurationOrNull(context, uri = it)
              }
          is StoragePathModel.Dual ->
              getInternalMediaDurationOrNull(path.toInternal())
                  ?: resolver.resolveForReadOrNull(path.toShared())?.let {
                    MediaDurationUtils.getDurationOrNull(context, uri = it)
                  }
        }
      }

  private fun getInternalMediaDurationOrNull(path: StoragePathModel.Internal): Duration? =
      resolver
          .resolveInternalFile(path)
          .onFailure { e -> Timber.w(e, "Failed to resolve internal path for duration: $path") }
          .getOrNull()
          ?.let { file ->
            try {
              MediaDurationUtils.getDurationOrNull(file)
            } catch (e: CancellationException) {
              throw e
            } catch (e: Exception) {
              Timber.w(e, "Failed to get media duration: $file")
              null
            }
          }

  /**
   * 递归创建目录（若已存在则直接复用），并返回实际落盘后的 [StoragePathModel]。 若为 [StoragePathModel.Dual]，先确保 Shared（同步 SAF
   * 实际目录名），再创建对应的 Internal 目录。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws StorageException 目录创建或 SAF 路径解析失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun mkdirs(filePath: StoragePathModel): StoragePathModel =
      withContext(Dispatchers.IO) {
        when (filePath) {
          is StoragePathModel.Internal,
          is StoragePathModel.Shared -> resolver.ensureDirectory(filePath).getOrThrow().actualPath

          is StoragePathModel.Dual -> {
            val sharedActual = resolver.ensureDirectory(filePath.toShared()).getOrThrow().actualPath
            val alignedInternal =
                filePath.toInternal().copy(fullRelativePath = sharedActual.fullRelativePath)
            resolver.ensureDirectory(alignedInternal).getOrThrow()
            filePath.copy(fullRelativePath = sharedActual.fullRelativePath)
          }
        }
      }

  /**
   * 检查目标文件或目录是否存在。 若为 [StoragePathModel.Dual]，需 Internal 与 Shared 两端均存在才返回 `true`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun fileExists(path: StoragePathModel): Boolean =
      withContext(Dispatchers.IO) {
        when (path) {
          is StoragePathModel.Internal ->
              resolver
                  .resolveInternalFile(path)
                  .map { it.exists() }
                  .onFailure { e -> Timber.w(e, "check internal path $path exists failed") }
                  .getOrDefault(false)
          is StoragePathModel.Shared -> resolver.resolveForReadOrNull(path) != null
          is StoragePathModel.Dual -> fileExists(path.toInternal()) && fileExists(path.toShared())
        }
      }

  /**
   * 获取内部文件字节大小；文件不存在或读取失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun fileSizeOrNull(path: StoragePathModel.Internal): Long? =
      withContext(Dispatchers.IO) {
        try {
          val file = resolver.resolveInternalFile(path).getOrThrow()
          java.nio.file.Files.size(file.toPath())
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.w(e, "Failed to get file size of path: $path")
          null
        }
      }

  /**
   * 将 [append] 文件的内容追加到已存在的 [base] 文件末尾。 若 [base] 为 [StoragePathModel.Dual]，两端都会执行追加，任一端失败均会抛出
   * [StorageException]。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws StorageException 当源文件或目标文件不存在、无权限或追加写入失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun fileAppendContent(
      base: StoragePathModel,
      append: StoragePathModel,
  ) {
    withContext(Dispatchers.IO) {
      val appendUri = resolver.resolveForRead(append).getOrThrow()

      suspend fun appendToSingleTarget(target: StoragePathModel) {
        val baseUri = resolver.resolveForRead(target).getOrThrow()
        copyOnUri(
                context = context,
                srcFileUri = appendUri,
                tgtFileUri = baseUri,
                writeMode = FileWriteMode.WRITE_APPEND,
            )
            .getOrThrowStorageException()
      }

      when (base) {
        is StoragePathModel.Internal,
        is StoragePathModel.Shared -> appendToSingleTarget(base)
        is StoragePathModel.Dual -> {
          appendToSingleTarget(base.toInternal())
          appendToSingleTarget(base.toShared())
        }
      }
    }
  }

  /**
   * 将字节数组覆盖写入目标路径（若父目录或文件不存在会自动创建），并返回实际落盘后的 [StoragePathModel]。 若为 [StoragePathModel.Dual]，先写
   * Shared 拿到实际文件名，再写入对齐路径的 Internal。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @param mimeType 当 [filePath] 包含 Shared 分支时必填；纯 Internal 可为 `null`。
   * @throws IllegalArgumentException 当包含 Shared 分支但 [mimeType] 为 `null` 时抛出。
   * @throws StorageException 当路径解析、创建或写入失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun writeFile(
      filePath: StoragePathModel,
      content: ByteArray,
      mimeType: String?,
  ): StoragePathModel =
      withContext(Dispatchers.IO) {
        when (filePath) {
          is StoragePathModel.Internal -> {
            writeToSingleTarget(filePath, content, mimeType ?: "application/octet-stream")
          }

          is StoragePathModel.Shared -> {
            val effectiveMimeType =
                requireNotNull(mimeType) { "Must set mimeType for SharedStorageOnly path" }
            writeToSingleTarget(filePath, content, effectiveMimeType)
          }

          is StoragePathModel.Dual -> {
            val effectiveMimeType =
                requireNotNull(mimeType) { "Must set mimeType for DualWrite path" }
            val sharedActual = writeToSingleTarget(filePath.toShared(), content, effectiveMimeType)
            val alignedInternal =
                filePath.toInternal().copy(fullRelativePath = sharedActual.fullRelativePath)
            writeToSingleTarget(alignedInternal, content, effectiveMimeType)
            filePath.copy(fullRelativePath = sharedActual.fullRelativePath)
          }
        }
      }

  private suspend fun writeToSingleTarget(
      filePath: StoragePathModel,
      content: ByteArray,
      mimeType: String,
  ): StoragePathModel {
    val prepared = resolver.prepareFileForWrite(filePath, mimeType).getOrThrow()
    when (val r = writeData2Uri(context, tgtFileUri = prepared.uri, content = content)) {
      is WriteDataResult.Success -> Unit
      is WriteDataResult.Error.PermissionDenied ->
          throw StorageException.PermissionDenied(
              r.cause.message ?: "Write permission denied",
              r.cause,
          )
      is WriteDataResult.Error.FileOpenFailed,
      is WriteDataResult.Error.Unexpected ->
          throw StorageException.IoFailed(r.cause.message ?: "Write file failed", r.cause)
    }
    return prepared.actualPath
  }

  /**
   * 从逻辑源路径拷贝文件到目标路径（覆盖写入），返回拷贝字节数与实际落盘路径 [CopiedStorageFile]。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws StorageException 源/目标解析失败或拷贝 I/O 失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun copyFile(
      srcPath: StoragePathModel,
      targetPath: StoragePathModel,
      srcMimeType: String?,
  ): CopiedStorageFile =
      withContext(Dispatchers.IO) {
        val srcUri = resolver.resolveForRead(srcPath).getOrThrow()
        copyFromUriInternal(srcUri, targetPath, srcMimeType)
      }

  /**
   * 从系统 URI 字符串（如系统选择器返回的 `content://...`）拷贝文件到目标路径。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws StorageException URI 非法、文件不可读、目标不可写或拷贝 I/O 失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun copyFromUri(
      srcUriStr: UriStr,
      targetPath: StoragePathModel,
      srcMimeType: String?,
  ): CopiedStorageFile =
      withContext(Dispatchers.IO) {
        val srcUri =
            srcUriStr.toUriOrNull()
                ?: throw StorageException.InvalidPath("Invalid source UriStr: $srcUriStr")
        copyFromUriInternal(srcUri, targetPath, srcMimeType)
      }

  private suspend fun copyFromUriInternal(
      srcUri: Uri,
      targetPath: StoragePathModel,
      srcMimeType: String?,
  ): CopiedStorageFile {
    val effectiveMimeType by lazy {
      srcMimeType ?: MimeTypeUtils.getMimeType(context, srcUri)
    }

    return when (targetPath) {
      is StoragePathModel.Internal,
      is StoragePathModel.Shared -> copyToSingleTarget(srcUri, targetPath, effectiveMimeType)

      is StoragePathModel.Dual -> {
        // 先写 Internal，再从 Internal 同步到 Shared，避免一次性流或慢速 SAF 流读取两次
        val internalRes = copyToSingleTarget(srcUri, targetPath.toInternal(), effectiveMimeType)
        val internalUri = resolver.resolveForRead(internalRes.actualPath).getOrThrow()
        val sharedRes = copyToSingleTarget(internalUri, targetPath.toShared(), effectiveMimeType)

        CopiedStorageFile(
            bytesCopied = sharedRes.bytesCopied,
            actualPath = targetPath.copy(fullRelativePath = sharedRes.actualPath.fullRelativePath),
        )
      }
    }
  }

  private suspend fun copyToSingleTarget(
      srcUri: Uri,
      targetPath: StoragePathModel,
      mimeType: String,
  ): CopiedStorageFile {
    val prepared = resolver.prepareFileForWrite(targetPath, mimeType).getOrThrow()
    val bytesCopied = copyOnUri(context, srcUri, prepared.uri).getOrThrowStorageException()
    return CopiedStorageFile(
        bytesCopied = bytesCopied,
        actualPath = prepared.actualPath,
    )
  }

  /**
   * 删除指定逻辑路径对应的文件或目录。 若文件原本不存在，视为正常幂等状态并返回 `false`（不会抛出异常）。 若为
   * [StoragePathModel.Dual]，两端都会尝试删除，互不阻塞；任意一端发生真实错误时会抛出 [StorageException]。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @return `true` 表示至少删除了一个真实存在的文件；`false` 表示目标原本就不存在。
   * @throws StorageException 当根目录不可用、无权限或删除出现 I/O 错误时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun deleteFile(filePath: StoragePathModel): Boolean =
      withContext(Dispatchers.IO) {
        when (filePath) {
          is StoragePathModel.Internal -> deleteInternal(filePath)
          is StoragePathModel.Shared -> deleteShared(filePath)
          is StoragePathModel.Dual -> {
            // 两端都尝试删除，即使一端出错也尽量清理另一端
            var internalDeleted = false
            var firstError: StorageException? = null
            try {
              internalDeleted = deleteInternal(filePath.toInternal())
            } catch (e: StorageException) {
              firstError = e
            }

            val sharedDeleted =
                try {
                  deleteShared(filePath.toShared())
                } catch (e: StorageException) {
                  if (firstError == null) firstError = e else firstError.addSuppressed(e)
                  false
                }

            firstError?.let { throw it }
            internalDeleted || sharedDeleted
          }
        }
      }

  /**
   * 批量尽力删除多个逻辑路径（不会因单个失败而跳过其余路径）。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws StorageException 若有任何路径删除失败，在全部尝试完毕后抛出首个 [StorageException]。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun deleteFiles(filePaths: List<StoragePathModel>) {
    withContext(Dispatchers.IO) {
      var firstError: StorageException? = null
      for (path in filePaths) {
        try {
          deleteFile(path)
        } catch (e: StorageException) {
          if (firstError == null) firstError = e else firstError.addSuppressed(e)
        }
      }
      firstError?.let { throw it }
    }
  }

  private suspend fun deleteInternal(path: StoragePathModel.Internal): Boolean {
    val file =
        resolver.resolveInternalFile(path).getOrElse { e ->
          throw StorageException.InvalidPath(e.message ?: "Invalid internal path: $path", e)
        }
    return mapDeleteResultOrThrow(deleteUri(context, file.toUri()), path)
  }

  private suspend fun deleteShared(path: StoragePathModel.Shared): Boolean =
      when (val res = resolver.resolveForRead(path)) {
        is ResolveUriResult.Success -> mapDeleteResultOrThrow(deleteUri(context, res.data), path)
        is ResolveUriResult.Error -> {
          when (res.error) {
            is ResolveUriError.NotFound -> false
            is ResolveUriError.RootUnavailable,
            is ResolveUriError.PermissionDenied,
            is ResolveUriError.Unexpected -> throw res.error.toStorageException()
          }
        }
      }

  private fun mapDeleteResultOrThrow(result: DeleteFileResult, path: StoragePathModel): Boolean =
      when (result) {
        is DeleteFileResult.Success -> true
        is DeleteFileResult.FileNotExist -> false
        is DeleteFileResult.Error ->
            when (val cause = result.cause) {
              is SecurityException ->
                  throw StorageException.PermissionDenied("Delete permission denied: $path", cause)
              else -> throw StorageException.IoFailed("Delete file failed: $path", cause)
            }
      }
}

private fun FileCopyResult.getOrThrowStorageException(): Long =
    when (this) {
      is FileCopyResult.Success -> bytesCopied
      is FileCopyResult.Error.SrcPermissionDenied,
      is FileCopyResult.Error.TgtPermissionDenied ->
          throw StorageException.PermissionDenied(cause.message ?: "Copy permission denied", cause)
      is FileCopyResult.Error.SrcNotFound,
      is FileCopyResult.Error.TgtNotFound ->
          throw StorageException.NotFound(cause.message ?: "Copy target or source not found", cause)
      is FileCopyResult.Error.SrcOpenUnexpected,
      is FileCopyResult.Error.TgtOpenUnexpected,
      is FileCopyResult.Error.CopyIOError,
      is FileCopyResult.Error.CopyUnexpected ->
          throw StorageException.IoFailed(cause.message ?: "File copy I/O failed", cause)
    }
