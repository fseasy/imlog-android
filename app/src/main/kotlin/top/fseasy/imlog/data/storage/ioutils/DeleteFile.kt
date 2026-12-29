package top.fseasy.imlog.data.storage.ioutils

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers

sealed interface DeleteFileResult {
  data object Success : DeleteFileResult

  data object FileNotExist : DeleteFileResult

  data class Error(val cause: Throwable) : DeleteFileResult
}

/**
 * 删除指定 [uri] 对应的文件或目录（支持 `content://` 与 `file://`）。
 *
 * Main-thread safe: 内部已切至 [Dispatchers.IO]。 不会抛出业务或 I/O 异常，所有结果均通过 [DeleteFileResult] 返回。
 *
 * @throws CancellationException 协程被取消时原样抛出。
 */
suspend fun deleteUri(context: Context, uri: Uri): DeleteFileResult =
    withContext(Dispatchers.IO) {
      when (uri.scheme) {
        ContentResolver.SCHEME_CONTENT -> {
          try {
            val rowsDeleted = context.contentResolver.delete(uri, null, null)
            if (rowsDeleted > 0) DeleteFileResult.Success else DeleteFileResult.FileNotExist
          } catch (_: FileNotFoundException) {
            DeleteFileResult.FileNotExist
          } catch (e: SecurityException) {
            KermitLoggers.storage.d(e) { "Delete uri $uri failed on SecurityException" }
            DeleteFileResult.Error(e)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            KermitLoggers.storage.d(e) { "Delete uri $uri failed" }
            DeleteFileResult.Error(e)
          }
        }

        ContentResolver.SCHEME_FILE -> {
          try {
            val path = uri.path
            if (path != null) {
              syncDeleteFile(File(path))
            } else {
              DeleteFileResult.Error(
                  IllegalStateException("Uri [$uri] is invalid, no path found"),
              )
            }
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            KermitLoggers.storage.d(e) { "Delete file:// uri [$uri] failed" }
            DeleteFileResult.Error(e)
          }
        }

        else ->
            DeleteFileResult.Error(
                IllegalStateException(
                    "Uri [$uri] is invalid, neither content:// nor file://",
                ),
            )
      }
    }

/**
 * Delete file with return FileDeleteResult.
 *
 * Sync version. not run in IO thread.
 */
fun syncDeleteFile(file: File): DeleteFileResult =
    try {
      if (file.exists()) {
        if (file.delete()) {
          DeleteFileResult.Success
        } else {
          DeleteFileResult.Error(
              IllegalStateException("File delete return false without exception"),
          )
        }
      } else {
        DeleteFileResult.FileNotExist
      }
    } catch (e: Exception) {
      KermitLoggers.storage.d(e) { "Delete file $file failed" }
      DeleteFileResult.Error(e)
    }
