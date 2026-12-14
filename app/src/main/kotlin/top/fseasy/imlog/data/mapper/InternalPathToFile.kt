package top.fseasy.imlog.data.mapper

import android.content.Context
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.data.storage.ioutils.resolve
import top.fseasy.imlog.data.storage.ioutils.toFileProviderUri
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.InternalStorageRootSource

/**
 * 解析 App 内部存储对应的 [File] 对象（不会创建文件或父目录）。
 *
 * 1. 如果要转成 Uri 供内部使用, 使用
 * [top.fseasy.imlog.data.storage.AndroidManagedPathUriResolver]
 *
 * 2. 如果要转成 Uri 供外部分享，使用 [toFileProviderUri]
 *
 * main-thread safe
 *
 * @throws CancellationException 协程被取消时原样抛出。
 */
suspend fun AppManagedPathModel.Internal.toFile(context: Context): File =
    root.toFile(context).resolve(fullRelativePath)

/**
 * 内部调用 [Context] 目录获取 API，在 Android 上可能触发 StrictMode 磁盘读写检测，调用方需确保运行在 [Dispatchers.IO] 等后台线程。
 *
 * Main thread safe
 */
suspend fun InternalStorageRootSource.toFile(context: Context): File =
    withContext(Dispatchers.IO) {
      when (this@toFile) {
        InternalStorageRootSource.Persistent -> context.filesDir
        InternalStorageRootSource.Cache -> context.cacheDir
      }
    }
