package top.fseasy.imlog.data.mapper.pathmodel

import android.content.Context
import top.fseasy.imlog.domain.model.InternalStorageRootSource
import java.io.File

fun InternalStorageRootSource.toFile(context: Context): File {
  return when (this) {
    InternalStorageRootSource.Persistent -> context.filesDir
    InternalStorageRootSource.Cache -> context.cacheDir
  }
}