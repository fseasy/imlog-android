package top.fseasy.imlog.data.storage.ioutils

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

sealed interface WriteDataResult {
  data object Success : WriteDataResult

  sealed interface Error : WriteDataResult {
    val cause: Throwable

    data class PermissionDenied(override val cause: Throwable) : Error

    data class FileOpenFailed(override val cause: Throwable) : Error

    data class Unexpected(override val cause: Throwable) : Error
  }
}

/** Run in IO thread. No exception thrown. */
suspend fun writeData2Uri(
  context: Context,
  tgtFileUri: Uri,
  content: ByteArray,
  writeMode: FileWriteMode = FileWriteMode.WRITE_TRUNCATE,
): WriteDataResult =
  withContext(Dispatchers.IO) {
    val outputStream =
      try {
        ensureParentDirIfFileScheme(tgtFileUri)
        context.contentResolver.openOutputStream(tgtFileUri, writeMode.value)
      } catch (e: SecurityException) {
        return@withContext WriteDataResult.Error.PermissionDenied(e)
      } catch (e: FileNotFoundException) {
        return@withContext WriteDataResult.Error.FileOpenFailed(e)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        return@withContext WriteDataResult.Error.Unexpected(e)
      }

    if (outputStream == null) {
      return@withContext WriteDataResult.Error.Unexpected(
        IllegalStateException("openOutputStream returned null for URI: $tgtFileUri"),
      )
    }

    try {
      outputStream.use { it.write(content) }
      WriteDataResult.Success
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      WriteDataResult.Error.Unexpected(e)
    }
  }