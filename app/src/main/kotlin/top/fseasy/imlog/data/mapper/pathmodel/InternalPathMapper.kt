package top.fseasy.imlog.data.mapper.pathmodel

import android.content.Context
import androidx.core.net.toUri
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
fun StoragePathModel.Internal.toAbsolutePathOrThrow(context: Context) =
    AbsolutePathModel.AppPathModel(toNioPathOrThrow(context).toAppPath())

/**
 * Note: it'll return a uri like: `file:///data/user/0/包名/cache/...`, can't be used as share file
 * Intent. In that condition, use [top.fseasy.imlog.data.util.toFileProviderUriOrThrow] instead.
 *
 * No exception. Pure CPU.
 */
fun StoragePathModel.Internal.toUnexposedUri(context: Context) = toJavaIoFile(context).toUri()
