package top.fseasy.imlog.domain.model

sealed interface CopyFileError {
  val cause: Throwable

  data class SrcPermissionDenied(override val cause: Throwable) : CopyFileError

  data class SrcNotFound(override val cause: Throwable) : CopyFileError

  data class SrcOpenUnexpected(override val cause: Throwable) : CopyFileError

  data class TgtPermissionDenied(override val cause: Throwable) : CopyFileError

  data class TgtNotFound(override val cause: Throwable) : CopyFileError

  data class TgtOpenUnexpected(override val cause: Throwable) : CopyFileError

  data class CopyIOError(override val cause: Throwable) : CopyFileError

  data class CopyUnexpected(override val cause: Throwable) : CopyFileError
}

sealed interface CopyStoragePathResult {

  /**
   * Android SAF may change filename based on its own strategy. so return a [resultActualPath] to
   * show the actual path.
   */
  data class Success(
    val bytesCopied: Long,
    val resultActualPath: AppManagedPathModel,
  ) : CopyStoragePathResult

  data class Failure(val error: CopyFileError) : CopyStoragePathResult
}


data class CopiedStorageFile<out T : AppManagedPathModel>(
  val bytesCopied: Long,
  val actualPath: T,
)