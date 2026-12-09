package top.fseasy.imlog.data.repository.saf

import android.net.Uri
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.StorageException

sealed interface FindUriResult {
  data class Success(val uri: Uri) : FindUriResult

  data object NotFound : FindUriResult

  sealed interface Error : FindUriResult {
    val cause: Throwable

    data class PermissionDenied(override val cause: SecurityException) : Error

    data class Unexpected(override val cause: Throwable) : Error
  }
}

sealed interface EnsureUriResult {
  /**
   * Success 携带实际落盘路径各段 [actualRelativeSegments] 与叶子真实文件名 [actualDisplayName]， 防止 SAF 因重名 (1)、FAT
   * 非法字符替换或 MIME 扩展名修正导致 DB 与磁盘名不一致。
   *
   * 设置默认值 emptyList() 以兼容仅构造 EnsureUriResult.Success(uri) 的旧测试代码。
   */
  data class Success(
      val uri: Uri,
      val actualRelativeSegments: List<String> = emptyList(),
  ) : EnsureUriResult {
    val actualDisplayName: String
      get() = actualRelativeSegments.lastOrNull().orEmpty()
  }

  sealed interface Error : EnsureUriResult {
    val cause: Throwable

    data class PermissionDenied(override val cause: SecurityException) : Error

    data class Unexpected(override val cause: Throwable) : Error
  }
}

// 1. 共用 Unexpected cause -> StorageException（供 EnsureUriResult 与 ResolveUriError 共用）
internal fun Throwable.toSafUnexpectedStorageException(
    defaultMessage: String = "Unexpected storage error",
): StorageException =
    when (this) {
      is IllegalArgumentException,
      is PathResolveException,
      is FileAlreadyExistsException ->
          StorageException.InvalidPath(message ?: "Invalid storage path", this)
      else -> StorageException.IoFailed(message ?: defaultMessage, this)
    }

// 2. EnsureUriResult.Error -> StorageException（给 setupSharedStorageRoot 用）
internal fun EnsureUriResult.Error.toStorageException(
    permissionMessage: String = "Storage permission denied",
    ioMessage: String = "Ensure SAF URI failed",
): StorageException =
    when (this) {
      is EnsureUriResult.Error.PermissionDenied ->
          StorageException.PermissionDenied(cause.message ?: permissionMessage, cause)
      is EnsureUriResult.Error.Unexpected ->
          cause.toSafUnexpectedStorageException(cause.message ?: ioMessage)
    }
