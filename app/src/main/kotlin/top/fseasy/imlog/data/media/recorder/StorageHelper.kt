package top.fseasy.imlog.data.media.recorder

import android.content.Context
import android.os.StatFs
import java.io.File
import top.fseasy.imlog.data.mapper.pathmodel.toNioPathOrThrow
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
    fun syncCreate(path: AppManagedPathModel.Internal, context: Context): ResolvedStoragePath {
      val file = path.toNioPathOrThrow(context).toFile().apply { parentFile?.mkdirs() }
      return ResolvedStoragePath(path = path, file = file)
    }
  }
}
