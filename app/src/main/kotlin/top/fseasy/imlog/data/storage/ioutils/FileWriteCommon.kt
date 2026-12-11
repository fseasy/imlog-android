package top.fseasy.imlog.data.storage.ioutils

import android.content.ContentResolver
import android.net.Uri
import java.io.File

enum class FileWriteMode(val value: String) {
  WRITE_TRUNCATE("wt"),
  WRITE_APPEND("wa"),
}

/** ContentResolver.openOutputStream 对 file:// 不会自动创建父目录， 需要写入前手动补一次 mkdirs()。 */
internal fun ensureParentDirIfFileScheme(uri: Uri) {
  if (uri.scheme == ContentResolver.SCHEME_FILE) {
    uri.path?.let { path ->
      File(path).parentFile?.mkdirs()
    }
  }
}
