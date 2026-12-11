package top.fseasy.imlog.data.storage.ioutils

import android.content.Context
import android.net.Uri
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Copy file from src uri to tgt uri. Supports SAF content://, MediaStore content://, and internal
 * file:// URIs. Run in IO thread. No exception thrown.
 */
suspend fun copyOnUri(
    context: Context,
    srcFileUri: Uri,
    tgtFileUri: Uri,
    writeMode: FileWriteMode = FileWriteMode.WRITE_TRUNCATE,
    bufferSize: Int = DEFAULT_BUFFER_SIZE,
): FileCopyResult =
    withContext(Dispatchers.IO) {
      val contentResolver = context.contentResolver

      // 1. Open source stream
      val inputStream =
          try {
            contentResolver.openInputStream(srcFileUri)
          } catch (e: SecurityException) {
            return@withContext FileCopyResult.Error.SrcPermissionDenied(e)
          } catch (e: FileNotFoundException) {
            return@withContext FileCopyResult.Error.SrcNotFound(e)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            return@withContext FileCopyResult.Error.SrcOpenUnexpected(e)
          }

      if (inputStream == null) {
        return@withContext FileCopyResult.Error.SrcOpenUnexpected(
            IllegalStateException("openInputStream returned null for URI: $srcFileUri"),
        )
      }

      // 2. Open target stream & copy
      inputStream.use { ins ->
        val outputStream =
            try {
              ensureParentDirIfFileScheme(tgtFileUri)
              contentResolver.openOutputStream(tgtFileUri, writeMode.value)
            } catch (e: SecurityException) {
              return@withContext FileCopyResult.Error.TgtPermissionDenied(e)
            } catch (e: FileNotFoundException) {
              return@withContext FileCopyResult.Error.TgtNotFound(e)
            } catch (e: CancellationException) {
              throw e
            } catch (e: Exception) {
              return@withContext FileCopyResult.Error.TgtOpenUnexpected(e)
            }

        if (outputStream == null) {
          return@withContext FileCopyResult.Error.TgtOpenUnexpected(
              IllegalStateException("openOutputStream returned null for URI: $tgtFileUri"),
          )
        }

        try {
          outputStream.use { outs ->
            val bytesCopied = ins.copyTo(outs, bufferSize)
            FileCopyResult.Success(
                bytesCopied = bytesCopied,
            )
          }
        } catch (e: IOException) {
          FileCopyResult.Error.CopyIOError(e)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          FileCopyResult.Error.CopyUnexpected(e)
        }
      }
    }

sealed interface FileCopyResult {
  data class Success(val bytesCopied: Long) : FileCopyResult

  sealed interface Error : FileCopyResult {
    val cause: Throwable

    data class SrcPermissionDenied(override val cause: SecurityException) : Error

    data class SrcNotFound(override val cause: Throwable) :
        Error // 放宽成 Throwable，兼容 SAF FindUriResult.NotFound

    data class SrcOpenUnexpected(override val cause: Throwable) : Error

    data class TgtPermissionDenied(override val cause: SecurityException) : Error

    data class TgtNotFound(override val cause: Throwable) : Error

    data class TgtOpenUnexpected(override val cause: Throwable) : Error

    data class CopyIOError(override val cause: IOException) : Error

    data class CopyUnexpected(override val cause: Throwable) : Error
  }
}
