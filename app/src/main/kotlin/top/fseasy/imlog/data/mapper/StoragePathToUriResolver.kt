package top.fseasy.imlog.data.mapper

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.repository.SharedStorageUserRootStore
import top.fseasy.imlog.data.util.io.EnsureUriResult
import top.fseasy.imlog.data.util.io.FindUriResult
import top.fseasy.imlog.data.util.io.SafTreePathUtil
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.SharedStorageRootSource
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.path.createDirectories

/** Resolve Uri Error 的密封类 */
internal sealed interface ResolveUriError {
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
internal sealed interface ResolveUriResult<out T> {
  data class Success<out T>(val data: T) : ResolveUriResult<T>

  data class Error(val error: ResolveUriError) : ResolveUriResult<Nothing>
}

internal data class PreparedUri<out T : AppManagedPathModel>(
    val uri: Uri,
    val actualPath: T,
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
 * 不论是 Shared 还是 Internal，在 Android 上，都可以用 [android.net.Uri] 来统一表示，且大部分 api 都支持自动解析。
 *
 * 职责仅限于路径映射与目标节点准备（查找、建目录、建 SAF 文档），不执行具体文件内容读写。 Supports `SAF content://`, `MediaStore
 * content://`, and internal `file://` URIs.
 */
@Singleton
internal class StoragePathToUriResolver
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val sharedStorageUserRootStore: SharedStorageUserRootStore,
) {
  /**
   * 解析已经存在的源 [Uri]（仅查找，不会创建不存在的文件或目录）。 若 [path] 为 [AppManagedPathModel.Dual]，优先尝试读取
   * Internal（本地访问更快且权限稳定）， 仅当 Internal 解析失败时才回退尝试 Shared。
   *
   * Main-thread safe: 内部所有磁盘与 SAF 查询均已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常，所有失败均封装在
   * [ResolveUriResult.Error] 中返回。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveExisting(path: AppManagedPathModel): ResolveUriResult<Uri> =
      when (path) {
        is AppManagedPathModel.Internal -> resolveExistingInternal(path)
        is AppManagedPathModel.Shared -> resolveExistingShared(path)

        }

  /**
   * 快速解析可读的源 [Uri]，失败时静默返回 `null`（适用于 Metadata / Duration 等允许缺失的读取场景）。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun resolveExistingOrNull(path: AppManagedPathModel): Uri? =
      when (val res = resolveExisting(path)) {
        is ResolveUriResult.Success -> res.data
        is ResolveUriResult.Error -> null
      }

  /**
   * 递归创建目录（若已存在则直接复用），并返回 [PreparedUri]（包含目录 [Uri] 与同类型实际路径 [T]）。
   * - [AppManagedPathModel.Internal]：`uri` 为内部目录 `file://` URI。
   * - [AppManagedPathModel.Shared]：`uri` 为 SAF 目录 `content://` URI，`actualPath` 反映 SAF 实际目录名。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常，失败均封装在 [ResolveUriResult.Error] 中返回。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun <T : AppManagedPathModel> ensureDirectory(
      dirPath: T,
  ): ResolveUriResult<PreparedUri<T>> =
      withContext(Dispatchers.IO) {
        val prepared: PreparedUri<AppManagedPathModel> =
            when (dirPath) {
              is AppManagedPathModel.Internal -> {
                when (val res = ensureInternalDirectory(dirPath)) {
                  is ResolveUriResult.Success -> PreparedUri(res.data, dirPath)
                  is ResolveUriResult.Error -> return@withContext res
                }
              }

              is AppManagedPathModel.Shared -> {
                when (val res = ensureSharedDirectory(dirPath)) {
                  is ResolveUriResult.Success -> res.data
                  is ResolveUriResult.Error -> return@withContext res
                }
              }
            }

        @Suppress("UNCHECKED_CAST") ResolveUriResult.Success(prepared as PreparedUri<T>)
      }

  /**
   * 为 [AppManagedPathModel.Internal] 准备可写入的文件 `file://` [Uri]，会提前创建父目录（不创建空白文件本身）。 若目标本身是目录而非文件，请使用
   * [ensureDirectory]。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常，解析与目录创建失败均封装在 [ResolveUriResult.Error]
   * 中返回。
   *
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun prepareInternalFileForWrite(
      path: AppManagedPathModel.Internal,
  ): ResolveUriResult<Uri> =
      withContext(Dispatchers.IO) {
        try {
          val file = path.toFile(context)
          file.parentFile?.toPath()?.createDirectories()
          ResolveUriResult.Success(file.toUri())
        } catch (e: SecurityException) {
          ResolveUriResult.Error(ResolveUriError.PermissionDenied(e))
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          // 包含 FileAlreadyExistsException（父目录位置被同名文件占用）或 IOException
          ResolveUriResult.Error(ResolveUriError.Unexpected(e))
        }
      }

  /**
   * 为 [AppManagedPathModel.Shared] 准备可写入的文件 [Uri] 与实际落盘路径 [PreparedUri.actualPath]。
   * - 确保 SAF 父目录与目标文件节点存在；
   * - 若触发 Provider 自动改名或大小写匹配，实际路径段将反映在 [PreparedUri.actualPath] 中。
   *
   * 因为创建 SAF 文件必须要 [mimeType]， 所以没有将其和 Internal 合并为一个接口！
   *
   * Main-thread safe: 内部所有磁盘与 SAF 操作均已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常，失败均封装在
   * [ResolveUriResult.Error] 中返回。
   *
   * @param mimeType 创建 SAF 文档时使用的 MIME 类型。
   * @throws CancellationException 协程被取消时原样抛出。
   */
  suspend fun prepareSharedFileForWrite(
      path: AppManagedPathModel.Shared,
      mimeType: String,
  ): ResolveUriResult<PreparedUri<AppManagedPathModel.Shared>> {
    val rootUri =
        resolveSharedStorageRootUri().getOrElse { e ->
          return ResolveUriResult.Error(ResolveUriError.RootUnavailable(e))
        }

    return SafTreePathUtil.ensureSAFFileUri(
            context = context,
            rootTreeUri = rootUri,
            relativePathSegments = path.fullRelativePath,
            fileMimeType = mimeType,
        )
        .toPreparedResult(path)
  }

  private suspend fun ensureInternalDirectory(
      path: AppManagedPathModel.Internal,
  ): ResolveUriResult<Uri> =
      withContext(Dispatchers.IO) {
        try {
          val dir = path.toFile(context)
          dir.toPath().createDirectories()
          ResolveUriResult.Success(dir.toUri())
        } catch (e: SecurityException) {
          ResolveUriResult.Error(ResolveUriError.PermissionDenied(e))
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          ResolveUriResult.Error(ResolveUriError.Unexpected(e))
        }
      }

  private suspend fun ensureSharedDirectory(
      path: AppManagedPathModel.Shared,
  ): ResolveUriResult<PreparedUri<AppManagedPathModel.Shared>> {
    val rootUri =
        resolveSharedStorageRootUri(path.root).getOrElse { e ->
          return ResolveUriResult.Error(ResolveUriError.RootUnavailable(e))
        }

    if (path.root is SharedStorageRootSource.Direct) {
      return ResolveUriResult.Success(PreparedUri(rootUri, path))
    }

    return SafTreePathUtil.ensureSAFDirectoryUri(
            context = context,
            rootTreeUri = rootUri,
            relativePathSegments = path.fullRelativePath,
        )
        .toPreparedResult(path)
  }

  private suspend fun resolveExistingInternal(
      path: AppManagedPathModel.Internal,
  ): ResolveUriResult<Uri> =
      withContext(Dispatchers.IO) {
        val file = path.toFile(context)
        if (file.exists()) {
          ResolveUriResult.Success(file.toUri())
        } else {
          ResolveUriResult.Error(
              ResolveUriError.NotFound(
                  FileNotFoundException("Internal file not found: $file"),
              ),
          )
        }
      }

  private suspend fun resolveExistingShared(
      path: AppManagedPathModel.Shared,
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

  private suspend fun resolveSharedStorageRootUri(): Result<Uri> =

          try {
            sharedStorageUserRootStore.getRootUri(root.userId)?.let {
              Result.success(it)
            } ?: Result.failure(IllegalStateException("User root uri is null for ${root.userId}"))
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Result.failure(e)
          }

  private fun EnsureUriResult.toPreparedResult(
      originalPath: AppManagedPathModel.Shared,
  ): ResolveUriResult<PreparedUri<AppManagedPathModel.Shared>> =
      when (this) {
        is EnsureUriResult.Success -> {
          val actualPath =
              if (actualRelativeSegments.isNotEmpty()) {
                originalPath.copy(fullRelativePath = actualRelativeSegments)
              } else {
                originalPath
              }
          ResolveUriResult.Success(PreparedUri(uri, actualPath))
        }
        is EnsureUriResult.Error.PermissionDenied ->
            ResolveUriResult.Error(ResolveUriError.PermissionDenied(cause))
        is EnsureUriResult.Error.Unexpected ->
            ResolveUriResult.Error(ResolveUriError.Unexpected(cause))
      }
}
