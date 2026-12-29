package top.fseasy.imlog.data.storage.ioutils

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.data.constants.FILE_PROVIDER_AUTHORITIES
import top.fseasy.imlog.domain.PathResolveException

/**
 * Pure CPU.
 *
 * 整个过程不打开文件、不读写磁盘、不走 Binder/IPC，也不检查文件是否真实存在。它是同步、快速、无阻塞的。
 *
 * @throws PathResolveException
 */
fun File.toFileProviderUri(context: Context): Uri =
    try {
      FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITIES, this)
    } catch (e: IllegalArgumentException) {
      throw PathResolveException("File to Uri failed: $e", e)
    }

/**
 * Append multiple sub path segments to base File. No io, pure CPU operations.
 *
 * No exception.
 */
fun File.resolve(
    paths: List<String>,
): File = paths.fold(this) { acc, path -> File(acc, path) }


/** Add content to current file */
fun File.appendContent(newSegment: File): Boolean {
  if (!newSegment.exists() || newSegment.length() == 0L) return false

  // 当前文件不存在时，先尝试同挂载点下的 rename（快速路径）
  if (!exists()) {
    parentFile?.mkdirs() // rename 也要求父目录存在
    if (newSegment.renameTo(this)) return true
    // 跨挂载点 rename 失败，继续走 copy 回退
  }

  return try {
    parentFile?.mkdirs() // FileOutputStream 不会自动创建父目录
    FileOutputStream(this, true).use { output ->
      FileInputStream(newSegment).use { input ->
        input.copyTo(output)
      }
    }
    true
  } catch (e: IOException) {
    KermitLoggers.storage.w(e) { "File Append Content from $newSegment failed(IO error)." }
    false
  } catch (e: SecurityException) {
    KermitLoggers.storage.w(e) { "File Append Content from $newSegment failed(Permission error)." }
    false
  }
}
