package top.fseasy.imlog.data.mapper.pathmodel

import android.content.Context
import android.net.Uri
import top.fseasy.imlog.data.commonmain.model.AbsolutePathModel
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.data.util.FindOrCreateFileUriResult
import top.fseasy.imlog.data.util.UriPathUtil
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UserId

/**
 * Ensure file uri: find or create file (+ mimeType) uri for the given path and root uri. Run in IO
 * for io parts.
 *
 * @param userRootUriProvider see [createUserRootUriProviderWithStorageRepository]
 * @throws Exception
 */
suspend fun StoragePathModel.Shared.ensureFileUri(
    userRootUriProvider: suspend (UserId) -> Uri?,
    context: Context,
    mimeType: String,
): Uri {
  val rootUri = this.root.toUriOrThrow(userRootUriProvider)
  return when (
      val result =
          UriPathUtil.ensureSAFFileUri(
              context = context,
              rootTreeUri = rootUri,
              relativePathSegments = this.fullRelativePath,
              fileMimeType = mimeType,
          )
  ) {
    is FindOrCreateFileUriResult.Success -> result.uri
    is FindOrCreateFileUriResult.NotFound ->
        throw IllegalStateException("Get NotFound while calling ensureUri")
    is FindOrCreateFileUriResult.Error -> throw result.cause
  }
}

/**
 * Ensure file uri: find or create dir uri for the given path and root uri. Run in IO for io parts.
 *
 * @param userRootUriProvider see [createUserRootUriProviderWithStorageRepository]
 * @throws Exception
 */
suspend fun StoragePathModel.Shared.ensureDirectorUri(
    userRootUriProvider: suspend (UserId) -> Uri?,
    context: Context,
): Uri {
  val rootUri = this.root.toUriOrThrow(userRootUriProvider)
  val result =
      UriPathUtil.ensureSAFDirectoryUri(
          context = context,
          rootTreeUri = rootUri,
          relativePathSegments = this.fullRelativePath,
      )
  return when (result) {
    is FindOrCreateFileUriResult.Success -> result.uri
    is FindOrCreateFileUriResult.NotFound ->
        throw IllegalStateException("Get NotFound while calling ensureUri")
    is FindOrCreateFileUriResult.Error -> throw result.cause
  }
}

/**
 * Find uri: find (only) uri for the given path. Run in IO for io parts.
 *
 * @param userRootUriProvider see [createUserRootUriProviderWithStorageRepository]
 * @throws PathResolveException
 * @throws kotlinx.coroutines.CancellationException
 */
suspend fun StoragePathModel.Shared.findUriOrThrow(
    userRootUriProvider: suspend (UserId) -> Uri?,
    context: Context,
): Uri {
  val rootUri = this.root.toUriOrThrow(userRootUriProvider)
  return when (
      val result =
          UriPathUtil.findSAFUri(
              context = context,
              rootTreeUri = rootUri,
              relativePathSegments = this.fullRelativePath,
          )
  ) {
    is FindOrCreateFileUriResult.Success -> result.uri
    is FindOrCreateFileUriResult.NotFound -> throw PathResolveException("Can not locate uri file")
    is FindOrCreateFileUriResult.Error -> throw PathResolveException("find error", result.cause)
  }
}

/**
 * check path if exists. Run in IO for io parts.
 *
 * @param userRootUriProvider see [createUserRootUriProviderWithStorageRepository]
 * @throws kotlinx.coroutines.CancellationException
 */
suspend fun StoragePathModel.Shared.exists(
    userRootUriProvider: suspend (UserId) -> Uri?,
    context: Context,
): Boolean {
  val rootUri = this.root.toUriOrNull(userRootUriProvider) ?: return false
  return UriPathUtil.exists(
      context = context,
      rootTreeUri = rootUri,
      relativePathSegments = this.fullRelativePath,
  )
}

/**
 * Transform @StoragePathModel to absolute path model without creating non-existed uri.
 *
 * io parts run in IO.
 *
 * @param userRootUriProvider see [createUserRootUriProviderWithStorageRepository]
 * @throws PathResolveException
 * @throws kotlinx.coroutines.CancellationException
 */
suspend fun StoragePathModel.Shared.toAbsolutePathOrThrow(
    userRootUriProvider: suspend (UserId) -> Uri?,
    context: Context,
) = AbsolutePathModel.UriStrModel(findUriOrThrow(userRootUriProvider, context = context).toUriStr())

/**
 * Transform @StoragePathModel to absolute path model without creating non-existed uri.
 *
 * io parts run in IO.
 *
 * @param userRootUriProvider see [createUserRootUriProviderWithStorageRepository]
 * @throws PathResolveException
 * @throws kotlinx.coroutines.CancellationException
 */
suspend fun StoragePathModel.Shared.toUriOrThrow(
    userRootUriProvider: suspend (UserId) -> Uri?,
    context: Context,
) = findUriOrThrow(userRootUriProvider, context = context)
