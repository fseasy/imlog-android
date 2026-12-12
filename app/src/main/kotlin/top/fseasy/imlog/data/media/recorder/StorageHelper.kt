package top.fseasy.imlog.data.media.recorder

import android.content.Context
import android.os.StatFs
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.domain.model.AppManagedPathModel

fun syncGetAvailableBytes(dir: File): Long {
  return runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
}

fun syncIsStorageCriticallyLow(dir: File): Boolean {
  val criticalBytes = 64L * 1024L
  return syncGetAvailableBytes(dir) <= criticalBytes
}

internal data class ResolvedStoragePath(
    val path: AppManagedPathModel.Internal,
    val file: File,
) {
  companion object {
    /** @throws SecurityException */
    suspend fun create(path: AppManagedPathModel.Internal, context: Context): ResolvedStoragePath =
        withContext(Dispatchers.IO) {
          val file = path.toFile(context).apply { parentFile?.mkdirs() }
          ResolvedStoragePath(path = path, file = file)
        }
  }
}
