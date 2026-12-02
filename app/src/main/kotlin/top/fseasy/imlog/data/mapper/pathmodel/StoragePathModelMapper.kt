package top.fseasy.imlog.data.mapper.pathmodel

import android.content.Context
import android.net.Uri
import top.fseasy.imlog.data.commonmain.model.AbsolutePathModel
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UserId

/**
 * Transform @StoragePathModel to absolute path models (DuralWrite will get 2 models!) without
 * creating non-existed uri or files. if this is a StoragePathModel.DuralWrite, will return a list
 * ordering in `[UriStrModel, FileModel]`
 *
 * io parts run in IO.
 *
 * Also see [top.fseasy.imlog.domain.media.MediaUriResolver] to resolve the path to
 * MediaUri.
 *
 * @param userRootUriProvider a helper see [createUserRootUriProviderWithStorageRepository]
 * @throws top.fseasy.imlog.domain.PathResolveException
 * @throws kotlinx.coroutines.CancellationException
 */
suspend fun StoragePathModel.toAbsolutePaths(
    userRootUriProvider: suspend (UserId) -> Uri?,
    context: Context,
): List<AbsolutePathModel> {

  return when (this) {
    is StoragePathModel.Shared -> listOf(toAbsolutePathOrThrow(userRootUriProvider, context))
    is StoragePathModel.Internal -> listOf(toAbsolutePathOrThrow(context))
    is StoragePathModel.Dual ->
        listOf(
            this.toShared().toAbsolutePathOrThrow(userRootUriProvider, context),
            this.toInternal().toAbsolutePathOrThrow(context),
        )
  }
}
