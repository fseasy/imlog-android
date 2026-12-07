package top.fseasy.imlog.data.mapper

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.path.createDirectories
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.repository.SharedStorageUserRootStore
import top.fseasy.imlog.data.util.io.EnsureUriResult
import top.fseasy.imlog.data.util.io.FindUriResult
import top.fseasy.imlog.data.util.io.SafTreePathUtil
import top.fseasy.imlog.data.util.io.resolve
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.InternalStorageRootSource
import top.fseasy.imlog.domain.model.SharedStorageRootSource
import top.fseasy.imlog.domain.model.StoragePathModel

/** Resolve Uri Error 的密封类 */
sealed interface ResolveUriError {
  val cause: Throwable

  /** SAF 根目录未配置、已失效或 Direct URI 非法 */
  data class RootUnavailable(override val cause: Throwable) : ResolveUriError

  /** 根目录可访问，但目标文件/路径不存在 */
  data class NotFound(override val cause: Throwable) : ResolveUriError

  /** 权限不足（SecurityException） */
  data class PermissionDenied(override val cause: Throwable) : ResolveUriError

  /** 路径非法、类型冲突或其他未预期错误 */
  data class Unexpected(override val cause: Throwable) : ResolveUriError
}

/** resolve 返回的通用结果。 */
sealed interface ResolveUriResult<out T> {
  data class Success<out T>(val data: T) : ResolveUriResult<T>

  data class Error(val error: ResolveUriError) : ResolveUriResult<Nothing>
}

data class PreparedUri(
    val uri: Uri,
    val actualPath: StoragePathModel,
)

/**
 * 将 [ResolveUriResult] 解包为成功值；若为 [ResolveUriResult.Error]，则转换为对应的 [StorageException] 抛出。
 *
 * Main-thread safe: 纯内存转换，无 I/O 操作。
 *
 * @throws StorageException 当解析失败时按错误语义抛出对应子类。
 */
@Throws(StorageException::class)
internal fun <T> ResolveUriResult<T>.getOrThrow(): T =
    when (this) {
      is ResolveUriResult.Success -> data
      is ResolveUriResult.Error -> throw error.toStorageException()
    }

internal fun ResolveUriError.toStorageException(): StorageException =
    when (this) {
      is ResolveUriError.RootUnavailable ->
          StorageException.RootUnavailable(cause.message ?: "Storage root is unavailable", cause)
      is ResolveUriError.NotFound ->
          StorageException.NotFound(cause.message ?: "Target file not found", cause)
      is ResolveUriError.PermissionDenied ->
          StorageException.PermissionDenied(cause.message ?: "Storage permission denied", cause)
      is ResolveUriError.Unexpected ->
          when (cause) {
            is IllegalArgumentException,
            is PathResolveException,
            is FileAlreadyExistsException ->
                StorageException.InvalidPath(cause.message ?: "Invalid storage path", cause)
            is IOException ->
                StorageException.IoFailed(cause.message ?: "Storage I/O failed", cause)
            else -> StorageException.IoFailed(cause.message ?: "Unexpected storage error", cause)
          }
    }

/**
 * Android 平台专属路径解析器：`[StoragePathModel] -> [android.net.Uri]`
 *
 * 根据使用目的的不同，又分为了以 read/write 为目的的解析。
 *
 * Supports `SAF content://`, `MediaStore content://`, and internal `file:// URIs`.
 *
 * Android 内部共有，直接 Inject 为 Singleton
 */
@Singleton
class StoragePathToUriResolver
@Inject
constructor(
    private val context: Context,
    private val sharedStorageUserRootStore: SharedStorageUserRootStore,
) {

  /**
   * 解析可读的源 [Uri]（仅查找，不会创建不存在的文件或目录）。 若 [path] 为 [StoragePathModel.Dual]，优先尝试读取
   * Internal（本地访问更快且权限稳定）， 仅当 Internal 解析失败时才回退尝试 Shared。
   *
   * Main-thread safe: 内部所有磁盘与 SAF 查询均已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常，所有失败均封装在
   * [ResolveUriResult.Error] 中返回。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveForRead(path: StoragePathModel): ResolveUriResult<Uri> =
      when (path) {
        is StoragePathModel.Internal -> resolveInternalForRead(path)
        is StoragePathModel.Shared -> resolveSharedForRead(path)
        is StoragePathModel.Dual -> {
          when (val internal = resolveInternalForRead(path.toInternal())) {
            is ResolveUriResult.Success -> internal
            is ResolveUriResult.Error -> resolveSharedForRead(path.toShared())
          }
        }
      }

  /**
   * 快速解析可读的源 [Uri]，失败时静默返回 `null`（适用于 Metadata / Duration 等允许缺失的读取场景）。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveForReadOrNull(path: StoragePathModel): Uri? =
      when (val res = resolveForRead(path)) {
        is ResolveUriResult.Success -> res.data
        is ResolveUriResult.Error -> null
      }

  /**
   * 同步解析 App 内部存储对应的 [File] 对象（不会创建文件或父目录）。
   *
   * **NOT main-thread safe**: 内部调用 [Context] 目录获取 API，在 Android 上可能触发 StrictMode 磁盘读写检测，调用方需确保运行在
   * [Dispatchers.IO] 等后台线程。 不会抛出业务或 I/O 异常，解析失败将封装在 [Result.failure] 中返回。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  fun resolveInternalFile(path: StoragePathModel.Internal): Result<File> =
      try {
        val file = resolveInternalStorageRoot(path.root).resolve(path.fullRelativePath)
        Result.success(file)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }

  /**
   * 为单目标路径准备可写入的文件 [Uri] 与实际落盘路径 [PreparedUri.actualPath]。
   * - 若为 [StoragePathModel.Internal]：仅映射为 `file://` [Uri]，不提前创建文件或父目录。
   * - 若为 [StoragePathModel.Shared]：确保 SAF 父目录与目标文件存在（可能触发 Provider 重命名， 实际路径段将反映在
   *   [PreparedUri.actualPath] 中）。
   *
   * Main-thread safe: 内部所有磁盘与 SAF 操作均已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常，解析与创建失败均封装在
   * [ResolveUriResult.Error] 中返回。
   *
   * @param path 仅支持 [StoragePathModel.Internal] 或 [StoragePathModel.Shared]。
   * @param mimeType 写入 [StoragePathModel.Shared] 时用于创建 SAF 文档的 MIME 类型。
   * @throws IllegalArgumentException 当传入 [StoragePathModel.Dual] 时抛出（Dual 需由调用方拆分支处理）。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun prepareFileForWrite(
      path: StoragePathModel,
      mimeType: String,
  ): ResolveUriResult<PreparedUri> {
    require(path !is StoragePathModel.Dual) {
      "Dual target must be handled per branch in StorageRepositoryImpl"
    }
    return when (path) {
      is StoragePathModel.Internal -> prepareInternalFileForWrite(path)
      is StoragePathModel.Shared -> prepareSharedFileForWrite(path, mimeType)
    }
  }

  /**
   * 确保单目标目录存在，并返回目录 [Uri] 与实际落盘路径 [PreparedUri.actualPath]。
   *
   * Main-thread safe: 内部所有磁盘与 SAF 目录创建操作均已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常，失败均封装在
   * [ResolveUriResult.Error] 中返回。
   *
   * @param path 仅支持 [StoragePathModel.Internal] 或 [StoragePathModel.Shared]。
   * @throws IllegalArgumentException 当传入 [StoragePathModel.Dual] 时抛出（Dual 需由调用方拆分支处理）。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun ensureDirectory(path: StoragePathModel): ResolveUriResult<PreparedUri> {
    require(path !is StoragePathModel.Dual) {
      "Dual target must be handled per branch in StorageRepositoryImpl"
    }
    return when (path) {
      is StoragePathModel.Internal -> ensureInternalDirectory(path)
      is StoragePathModel.Shared -> ensureSharedDirectory(path)
    }
  }

  private suspend fun resolveInternalForRead(
      path: StoragePathModel.Internal,
  ): ResolveUriResult<Uri> =
      withContext(Dispatchers.IO) {
        resolveInternalFile(path)
            .fold(
                onSuccess = { file ->
                  if (file.exists()) {
                    ResolveUriResult.Success(file.toUri())
                  } else {
                    ResolveUriResult.Error(
                        ResolveUriError.NotFound(
                            FileNotFoundException("Internal file not found: $file"),
                        ),
                    )
                  }
                },
                onFailure = { e -> ResolveUriResult.Error(ResolveUriError.Unexpected(e)) },
            )
      }

  private suspend fun resolveSharedForRead(
      path: StoragePathModel.Shared,
  ): ResolveUriResult<Uri> {
    val rootUri =
        resolveSharedStorageRootUri(path.root).getOrElse { e ->
          return ResolveUriResult.Error(ResolveUriError.RootUnavailable(e))
        }

    return when (val res = SafTreePathUtil.findSAFUri(context, rootUri, path.fullRelativePath)) {
      is FindUriResult.Success -> ResolveUriResult.Success(res.uri)
      is FindUriResult.NotFound ->
          ResolveUriResult.Error(
              ResolveUriError.NotFound(
                  FileNotFoundException("SAF file not found: ${path.fullRelativePath}"),
              ),
          )
      is FindUriResult.Error.PermissionDenied ->
          ResolveUriResult.Error(ResolveUriError.PermissionDenied(res.cause))
      is FindUriResult.Error.Unexpected ->
          ResolveUriResult.Error(ResolveUriError.Unexpected(res.cause))
    }
  }

  private suspend fun prepareInternalFileForWrite(
      path: StoragePathModel.Internal,
  ): ResolveUriResult<PreparedUri> =
      withContext(Dispatchers.IO) {
        resolveInternalFile(path)
            .fold(
                onSuccess = { file ->
                  ResolveUriResult.Success(PreparedUri(file.toUri(), path))
                },
                onFailure = { e -> ResolveUriResult.Error(ResolveUriError.Unexpected(e)) },
            )
      }

  private suspend fun prepareSharedFileForWrite(
      path: StoragePathModel.Shared,
      mimeType: String,
  ): ResolveUriResult<PreparedUri> {
    val rootUri =
        resolveSharedStorageRootUri(path.root).getOrElse { e ->
          return ResolveUriResult.Error(ResolveUriError.RootUnavailable(e))
        }

    if (path.root is SharedStorageRootSource.Direct) {
      return ResolveUriResult.Success(PreparedUri(rootUri, path))
    }

    return when (
        val res =
            SafTreePathUtil.ensureSAFFileUri(
                context = context,
                rootTreeUri = rootUri,
                relativePathSegments = path.fullRelativePath,
                fileMimeType = mimeType,
            )
    ) {
      is EnsureUriResult.Success -> {
        val actualPath =
            if (res.actualRelativeSegments.isNotEmpty()) {
              path.copy(fullRelativePath = res.actualRelativeSegments)
            } else {
              path
            }
        ResolveUriResult.Success(PreparedUri(res.uri, actualPath))
      }
      is EnsureUriResult.Error.PermissionDenied ->
          ResolveUriResult.Error(ResolveUriError.PermissionDenied(res.cause))
      is EnsureUriResult.Error.Unexpected ->
          ResolveUriResult.Error(ResolveUriError.Unexpected(res.cause))
    }
  }

  private suspend fun ensureInternalDirectory(
      path: StoragePathModel.Internal,
  ): ResolveUriResult<PreparedUri> =
      withContext(Dispatchers.IO) {
        resolveInternalFile(path)
            .fold(
                onSuccess = { dir ->
                  try {
                    dir.toPath().createDirectories()
                    ResolveUriResult.Success(PreparedUri(dir.toUri(), path))
                  } catch (e: SecurityException) {
                    ResolveUriResult.Error(ResolveUriError.PermissionDenied(e))
                  } catch (e: CancellationException) {
                    throw e
                  } catch (e: Exception) {
                    ResolveUriResult.Error(ResolveUriError.Unexpected(e))
                  }
                },
                onFailure = { e -> ResolveUriResult.Error(ResolveUriError.Unexpected(e)) },
            )
      }

  private suspend fun ensureSharedDirectory(
      path: StoragePathModel.Shared,
  ): ResolveUriResult<PreparedUri> {
    val rootUri =
        resolveSharedStorageRootUri(path.root).getOrElse { e ->
          return ResolveUriResult.Error(ResolveUriError.RootUnavailable(e))
        }

    if (path.root is SharedStorageRootSource.Direct) {
      return ResolveUriResult.Success(PreparedUri(rootUri, path))
    }

    return when (
        val res = SafTreePathUtil.ensureSAFDirectoryUri(context, rootUri, path.fullRelativePath)
    ) {
      is EnsureUriResult.Success -> {
        val actualPath =
            if (res.actualRelativeSegments.isNotEmpty()) {
              path.copy(fullRelativePath = res.actualRelativeSegments)
            } else {
              path
            }
        ResolveUriResult.Success(PreparedUri(res.uri, actualPath))
      }
      is EnsureUriResult.Error.PermissionDenied ->
          ResolveUriResult.Error(ResolveUriError.PermissionDenied(res.cause))
      is EnsureUriResult.Error.Unexpected ->
          ResolveUriResult.Error(ResolveUriError.Unexpected(res.cause))
    }
  }

  private suspend fun resolveSharedStorageRootUri(root: SharedStorageRootSource): Result<Uri> =
      when (root) {
        is SharedStorageRootSource.Direct -> {
          val uri = root.uriStr.toUriOrNull()
          if (uri != null) {
            Result.success(uri)
          } else {
            Result.failure(PathResolveException("Invalid direct uri: ${root.uriStr}"))
          }
        }
        is SharedStorageRootSource.LookupByUser -> {
          try {
            sharedStorageUserRootStore.getRootUri(root.userId)?.let {
              Result.success(it)
            } ?: Result.failure(IllegalStateException("User root uri is null for ${root.userId}"))
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Result.failure(e)
          }
        }
      }

  private fun resolveInternalStorageRoot(root: InternalStorageRootSource): File =
      when (root) {
        InternalStorageRootSource.Persistent -> context.filesDir
        InternalStorageRootSource.Cache -> context.cacheDir
      }
}
