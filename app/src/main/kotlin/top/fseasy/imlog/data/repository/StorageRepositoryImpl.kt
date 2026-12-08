package top.fseasy.imlog.data.repository

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.file.Files
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.mapper.ResolveUriError
import top.fseasy.imlog.data.mapper.ResolveUriResult
import top.fseasy.imlog.data.mapper.StoragePathToUriResolver
import top.fseasy.imlog.data.mapper.getOrThrow
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.data.mapper.toStorageException
import top.fseasy.imlog.data.mapper.toSupportedUriOrNull
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.data.media.metaresolver.FileMetadataResolver
import top.fseasy.imlog.data.media.metaresolver.MediaDurationUtils
import top.fseasy.imlog.data.media.metaresolver.MimeTypeUtils
import top.fseasy.imlog.data.util.io.DeleteFileResult
import top.fseasy.imlog.data.util.io.EnsureUriResult
import top.fseasy.imlog.data.util.io.FileCopyResult
import top.fseasy.imlog.data.util.io.FileWriteMode
import top.fseasy.imlog.data.util.io.FindUriResult
import top.fseasy.imlog.data.util.io.SafTreePathUtil
import top.fseasy.imlog.data.util.io.WriteDataResult
import top.fseasy.imlog.data.util.io.copyOnUri
import top.fseasy.imlog.data.util.io.deleteUri
import top.fseasy.imlog.data.util.io.writeData2Uri
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.CopiedStorageFile
import top.fseasy.imlog.domain.model.SharedStorageRootSource
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AudioMetadata
import top.fseasy.imlog.domain.model.message.FileIndexMetadata
import top.fseasy.imlog.domain.model.message.GenericFileMetadata
import top.fseasy.imlog.domain.model.message.ImageMetadata
import top.fseasy.imlog.domain.model.message.VideoMetadata
import top.fseasy.imlog.domain.repository.StorageRepository

@Singleton
class StorageRepositoryImpl
@Inject
internal constructor(
    @param:ApplicationContext private val context: Context,
    private val uriRootStore: SharedStorageUserRootStore,
    private val uriResolver: StoragePathToUriResolver,
    private val metadataResolver: FileMetadataResolver,
) : StorageRepository {

  private data class WriteExecutionResult<out T : AppManagedPathModel, out R>(
      val actualPath: T,
      val result: R,
  )

  override suspend fun setSharedStorageRoot(
      userId: UserId,
      baseRoot: SharedStorageRootSource.Direct,
      subDirSegments: List<String>,
  ): String =
      withContext(Dispatchers.IO) {
        val baseUri =
            baseRoot.uriStr.toSupportedUriOrNull()?.takeIf { DocumentsContract.isTreeUri(it) }
                ?: throw StorageException.RootUnavailable(
                    "Invalid SAF tree URI: ${baseRoot.uriStr}",
                )

        when (val check = SafTreePathUtil.findSAFUri(context, baseUri, emptyList())) {
          is FindUriResult.Success -> Unit
          is FindUriResult.NotFound ->
              throw StorageException.RootUnavailable("Root URI doesn't exist: $baseUri")
          is FindUriResult.Error.PermissionDenied ->
              throw StorageException.PermissionDenied(
                  "Root URI permission denied: $baseUri",
                  check.cause,
              )
          is FindUriResult.Error.Unexpected ->
              throw StorageException.RootUnavailable(
                  "Root URI inaccessible: $baseUri",
                  check.cause,
              )
        }

        val finalUri: Uri
        val fallbackDisplayName: String
        if (subDirSegments.isEmpty()) {
          finalUri = baseUri
          fallbackDisplayName = ""
        } else {
          when (
              val ensured =
                  SafTreePathUtil.ensureSAFDirectoryUri(
                      context = context,
                      rootTreeUri = baseUri,
                      relativePathSegments = subDirSegments,
                  )
          ) {
            is EnsureUriResult.Success -> {
              finalUri = ensured.uri
              fallbackDisplayName =
                  ensured.actualRelativeSegments.lastOrNull() ?: subDirSegments.last()
            }
            is EnsureUriResult.Error.PermissionDenied ->
                throw StorageException.PermissionDenied(
                    ensured.cause.message ?: "Create root subdir permission denied",
                    ensured.cause,
                )
            is EnsureUriResult.Error.Unexpected ->
                when (val cause = ensured.cause) {
                  is IllegalArgumentException ->
                      throw StorageException.InvalidPath(
                          cause.message ?: "Invalid root subdir segments: $subDirSegments",
                          cause,
                      )
                  else ->
                      throw StorageException.IoFailed(
                          cause.message ?: "Create root subdir failed",
                          cause,
                      )
                }
          }
        }

        uriRootStore.saveRootUriAndUpdateInitData(
            userId = userId,
            uriStr = finalUri.toUriStr(),
            verifiedUri = finalUri,
        )
        metadataResolver.getDisplayNameOrDefault(context, finalUri, fallbackDisplayName)
      }

  /**
   * 仅查询文件索引/轻量属性（严格不打开文件内容流，不会触发云端文件下载）。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun queryIndexMetadataOrNull(uriStr: UriStr): FileIndexMetadata? {
    val uri = uriStr.toSupportedUriOrNull() ?: return null
    return metadataResolver.queryIndexOnly(uri)
  }

  /**
   * 解析 URI 的显示名称，解析失败或 URI 无效时返回 null。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun queryDisplayName(uriStr: UriStr): String? =
      withContext(Dispatchers.IO) {
        uriStr.toSupportedUriOrNull()?.let {
          metadataResolver.getDisplayNameOrNull(context, it)
        }
      }

  /**
   * 获取音频元数据；文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getAudioMetadataOrNull(path: AppManagedPathModel): AudioMetadata? =
      withContext(Dispatchers.IO) {
        uriResolver.resolveExistingOrNull(path)?.let {
          metadataResolver.resolveAudio(context, it)
        }
      }

  /**
   * 获取图片元数据；文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getImageMetadataOrNull(path: AppManagedPathModel): ImageMetadata? =
      withContext(Dispatchers.IO) {
        uriResolver.resolveExistingOrNull(path)?.let {
          metadataResolver.resolveImage(context, it)
        }
      }

  /**
   * 获取视频元数据；文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getVideoMetadataOrNull(path: AppManagedPathModel): VideoMetadata? =
      withContext(Dispatchers.IO) {
        uriResolver.resolveExistingOrNull(path)?.let {
          metadataResolver.resolveVideo(context, it)
        }
      }

  /**
   * 获取通用文件元数据；文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getGenericFileMetadataOrNull(path: AppManagedPathModel): GenericFileMetadata? =
      withContext(Dispatchers.IO) {
        uriResolver.resolveExistingOrNull(path)?.let {
          metadataResolver.resolveGenericFile(context, it)
        }
      }

  /**
   * 获取文件 MIME 类型；文件不存在或无法识别时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getMimetypeOrNull(path: AppManagedPathModel): String? =
      withContext(Dispatchers.IO) {
        uriResolver.resolveExistingOrNull(path)?.let {
          MimeTypeUtils.getMimeTypeOrNull(context, it)
        }
      }

  /**
   * 获取音视频时长；[AppManagedPathModel.Dual] 优先读取 Internal，不可用时回退到 Shared。 文件不存在或解析失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun getMediaDurationOrNull(path: AppManagedPathModel): Duration? =
      withContext(Dispatchers.IO) {
        when (path) {
          is AppManagedPathModel.Internal -> getInternalMediaDurationOrNull(path)
          is AppManagedPathModel.Shared ->
              uriResolver.resolveExistingOrNull(path)?.let {
                MediaDurationUtils.getDurationOrNull(context, uri = it)
              }
          is AppManagedPathModel.Dual ->
              getInternalMediaDurationOrNull(path.toInternal())
                  ?: uriResolver.resolveExistingOrNull(path.toShared())?.let {
                    MediaDurationUtils.getDurationOrNull(context, uri = it)
                  }
        }
      }

  private suspend fun getInternalMediaDurationOrNull(path: AppManagedPathModel.Internal): Duration? =
      withContext(Dispatchers.IO) {
        try {
          val file = path.toFile(context)
          MediaDurationUtils.getDurationOrNull(file)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.w(e, "Failed to get media duration for path: $path")
          null
        }
      }

  /**
   * 递归创建目录（若已存在则直接复用），并返回实际落盘后的 [T]。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws StorageException 目录创建或 SAF 路径解析失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun <T : AppManagedPathModel> mkdirs(dirPath: T): T =
      uriResolver.ensureDirectory(dirPath).getOrThrow()

  /**
   * 检查目标文件或目录是否存在。 若为 [AppManagedPathModel.Dual]，需 Internal 与 Shared 两端均存在才返回 `true`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun fileExists(path: AppManagedPathModel): Boolean =
      withContext(Dispatchers.IO) {
        when (path) {
          is AppManagedPathModel.Internal -> {
            runSuspendCatching { path.toFile(context).exists() }
                .onFailure { e -> Timber.w(e, "check internal path $path exists failed") }
                .getOrDefault(false)
          }
          is AppManagedPathModel.Shared -> uriResolver.resolveExistingOrNull(path) != null
          is AppManagedPathModel.Dual -> fileExists(path.toInternal()) && fileExists(path.toShared())
        }
      }

  /**
   * 获取内部文件字节大小；文件不存在或读取失败时返回 `null`。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun fileSizeOrNull(path: AppManagedPathModel.Internal): Long? =
      withContext(Dispatchers.IO) {
        try {
          val file = path.toFile(context)
          Files.size(file.toPath())
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.w(e, "Failed to get file size of path: $path")
          null
        }
      }

  /**
   * 将 [append] 文件的内容追加到已存在的 [base] 文件末尾。 若 [base] 为 [AppManagedPathModel.Dual]，两端都会执行追加，任一端失败均会抛出
   * [StorageException]。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws StorageException 当源文件或目标文件不存在、无权限或追加写入失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun fileAppendContent(
    base: AppManagedPathModel,
    append: AppManagedPathModel,
  ) {
    withContext(Dispatchers.IO) {
      val appendUri = uriResolver.resolveExisting(append).getOrThrow()

      suspend fun appendToSingleTarget(target: AppManagedPathModel) {
        val baseUri = uriResolver.resolveExisting(target).getOrThrow()
        copyOnUri(
                context = context,
                srcFileUri = appendUri,
                tgtFileUri = baseUri,
                writeMode = FileWriteMode.WRITE_APPEND,
            )
            .getOrThrowStorageException()
      }

      when (base) {
        is AppManagedPathModel.Internal,
        is AppManagedPathModel.Shared -> appendToSingleTarget(base)
        is AppManagedPathModel.Dual -> {
          appendToSingleTarget(base.toInternal())
          appendToSingleTarget(base.toShared())
        }
      }
    }
  }

  /**
   * 将字节数组覆盖写入目标路径（若父目录或文件不存在会自动创建），并返回实际落盘后的 [T]。 若为 [AppManagedPathModel.Dual]，先写 Shared
   * 拿到实际文件名，再写入对齐路径的 Internal。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @param mimeType 当 [filePath] 包含 Shared 分支时必填；纯 Internal 可为 `null`。
   * @throws IllegalArgumentException 当包含 Shared 分支但 [mimeType] 为 `null` 时抛出。
   * @throws StorageException 当路径解析、创建或写入失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun <T : AppManagedPathModel> writeFile(
      filePath: T,
      content: ByteArray,
      mimeType: String?,
  ): T =
      executeWrite(
              targetPath = filePath,
              mimeTypeProvider = {
                requireNotNull(mimeType) {
                  "Must set mimeType for SharedStorageOnly or DualWrite path"
                }
              },
          ) { tgtUri, _ ->
            writeBytesToUriOrThrow(tgtUri, content)
          }
          .actualPath

  private suspend fun writeBytesToUriOrThrow(uri: Uri, content: ByteArray) {
    when (val r = writeData2Uri(context, tgtFileUri = uri, content = content)) {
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
  }

  /**
   * 从逻辑源路径拷贝文件到目标路径（覆盖写入），返回拷贝字节数与实际落盘路径 [CopiedStorageFile]。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @throws StorageException 源/目标解析失败或拷贝 I/O 失败时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun <T : AppManagedPathModel> copyFile(
    srcPath: AppManagedPathModel,
    targetPath: T,
    srcMimeType: String?,
  ): CopiedStorageFile<T> =
      withContext(Dispatchers.IO) {
        val srcUri = uriResolver.resolveExisting(srcPath).getOrThrow()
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
  override suspend fun <T : AppManagedPathModel> copyFromUri(
      srcUriStr: UriStr,
      targetPath: T,
      srcMimeType: String?,
  ): CopiedStorageFile<T> =
      withContext(Dispatchers.IO) {
        val srcUri =
            srcUriStr.toSupportedUriOrNull()
                ?: throw StorageException.InvalidPath("Invalid source UriStr: $srcUriStr")
        copyFromUriInternal(srcUri, targetPath, srcMimeType)
      }

  private suspend fun <T : AppManagedPathModel> copyFromUriInternal(
      srcUri: Uri,
      targetPath: T,
      srcMimeType: String?,
  ): CopiedStorageFile<T> {
    val execResult =
        executeWrite(
            targetPath = targetPath,
            mimeTypeProvider = { srcMimeType ?: MimeTypeUtils.getMimeType(context, srcUri) },
        ) { tgtUri, writtenSharedUri ->
          // Dual 且源为 content://（可能来自云端）时，直接复用已落盘的本地 SAF 文件写 Internal，避免拉两次云端流
          val effectiveSrc =
              if (srcUri.scheme != ContentResolver.SCHEME_FILE && writtenSharedUri != null) {
                writtenSharedUri
              } else {
                srcUri
              }
          copyOnUri(context, effectiveSrc, tgtUri).getOrThrowStorageException()
        }

    return CopiedStorageFile(
        bytesCopied = execResult.result,
        actualPath = execResult.actualPath,
    )
  }

  /** 统一收口写入编排：负责处理 Internal / Shared / Dual 的分支逻辑、 Shared-first 对齐策略，以及唯一一处受控的泛型强转。 */
  private suspend fun <T : AppManagedPathModel, R> executeWrite(
      targetPath: T,
      mimeTypeProvider: suspend () -> String,
      block: suspend (tgtUri: Uri, writtenSharedUri: Uri?) -> R,
  ): WriteExecutionResult<T, R> =
      withContext(Dispatchers.IO) {
        val actualPath: AppManagedPathModel
        val blockResult: R

        when (targetPath) {
          is AppManagedPathModel.Internal -> {
            val uri = uriResolver.prepareInternalFileForWrite(targetPath).getOrThrow()
            blockResult = block(uri, null)
            actualPath = targetPath
          }

          is AppManagedPathModel.Shared -> {
            val mimeType = mimeTypeProvider()
            val prepared = uriResolver.prepareSharedFileForWrite(targetPath, mimeType).getOrThrow()
            blockResult = block(prepared.uri, null)
            actualPath = prepared.actualPath
          }

          is AppManagedPathModel.Dual -> {
            val mimeType = mimeTypeProvider()
            val sharedPrepared =
                uriResolver.prepareSharedFileForWrite(targetPath.toShared(), mimeType).getOrThrow()
            block(sharedPrepared.uri, null)

            val alignedInternal =
                targetPath
                    .toInternal()
                    .copy(fullRelativePath = sharedPrepared.actualPath.fullRelativePath)
            val internalUri = uriResolver.prepareInternalFileForWrite(alignedInternal).getOrThrow()
            blockResult = block(internalUri, sharedPrepared.uri)
            actualPath =
                targetPath.copy(fullRelativePath = sharedPrepared.actualPath.fullRelativePath)
          }
        }

        // 因为 Internal/Shared/Dual 均为 final data class 且 when 覆盖了全部分支，此处强转绝对安全
        @Suppress("UNCHECKED_CAST")
        WriteExecutionResult(
            actualPath = actualPath as T,
            result = blockResult,
        )
      }

  /**
   * 删除指定逻辑路径对应的文件或目录。 若文件原本不存在，视为正常幂等状态并返回 `false`（不会抛出异常）。 若为
   * [AppManagedPathModel.Dual]，两端都会尝试删除，互不阻塞；任意一端发生真实错误时会抛出 [StorageException]。
   *
   * Main-thread safe: 已切至 [Dispatchers.IO]。
   *
   * @return `true` 表示至少删除了一个真实存在的文件；`false` 表示目标原本就不存在。
   * @throws StorageException 当根目录不可用、无权限或删除出现 I/O 错误时抛出。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  override suspend fun deleteFile(filePath: AppManagedPathModel): Boolean =
      withContext(Dispatchers.IO) {
        when (filePath) {
          is AppManagedPathModel.Internal -> deleteInternal(filePath)
          is AppManagedPathModel.Shared -> deleteShared(filePath)
          is AppManagedPathModel.Dual -> {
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
  override suspend fun deleteFiles(filePaths: List<AppManagedPathModel>) {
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

  private suspend fun deleteInternal(path: AppManagedPathModel.Internal): Boolean {
    val file =
        try {
          path.toFile(context)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          throw StorageException.InvalidPath(e.message ?: "Invalid internal path: $path", e)
        }
    return mapDeleteResultOrThrow(deleteUri(context, file.toUri()), path)
  }

  private suspend fun deleteShared(path: AppManagedPathModel.Shared): Boolean =
      when (val res = uriResolver.resolveExisting(path)) {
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

  private fun mapDeleteResultOrThrow(result: DeleteFileResult, path: AppManagedPathModel): Boolean =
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
