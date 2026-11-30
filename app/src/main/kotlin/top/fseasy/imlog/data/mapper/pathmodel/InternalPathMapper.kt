package top.fseasy.imlog.data.mapper.pathmodel

import android.content.Context
import java.nio.file.InvalidPathException
import java.nio.file.Path
import top.fseasy.imlog.data.commonmain.model.AbsolutePathModel
import top.fseasy.imlog.data.mapper.toAppPath
import top.fseasy.imlog.data.util.resolve
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.model.StoragePathModel

/**
 * pure cpu operations. Limited in Android.
 *
 * @throws top.fseasy.imlog.domain.PathResolveException
 */
fun StoragePathModel.Internal.toNioPathOrThrow(context: Context): Path =
    try {
      toJavaIoFile(context).toPath()
    } catch (e: InvalidPathException) {
      throw PathResolveException(e.message ?: "resolve path $this failed")
    }

/**
 * pure cpu operations. Limited in Android.
 *
 * No exception
 */
fun StoragePathModel.Internal.toJavaIoFile(context: Context): java.io.File =
    root.toFile(context).resolve(fullRelativePath)

/**
 * To absolute path model without creating dirs/files. pure cpu operations.
 *
 * @throws PathResolveException
 */
fun StoragePathModel.Internal.toAbsolutePath(context: Context) =
    AbsolutePathModel.AppPathModel(toNioPathOrThrow(context).toAppPath())
