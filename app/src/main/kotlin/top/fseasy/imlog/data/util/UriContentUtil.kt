package top.fseasy.imlog.data.util

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.domain.model.FileCopyResult

enum class FileWriteMode(val value: String) {
  WRITE_TRUNCATE("wt"),
  WRITE_APPEND("wa"),
}

sealed interface WriteDataResult {
  data object Success : WriteDataResult

  sealed interface Error : WriteDataResult {
    val cause: Throwable

    data class PermissionDenied(override val cause: Throwable) : Error

    data class FileOpenFailed(override val cause: Throwable) : Error

    data class Unexpected(override val cause: Throwable) : Error
  }
}

/** ContentResolver.openOutputStream 对 file:// 不会自动创建父目录， 需要写入前手动补一次 mkdirs()。 */
private fun ensureParentDirIfFileScheme(uri: Uri) {
  if (uri.scheme == ContentResolver.SCHEME_FILE) {
    uri.path?.let { path ->
      File(path).parentFile?.mkdirs()
    }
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

/**
 * Copy file from src uri to tgt uri. Supports SAF content://, MediaStore content://, and internal
 * file:// URIs. Run in IO thread. No exception thrown.
 */
suspend fun copyUri(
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
                resultUriStr = tgtFileUri.toUriStr(),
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
