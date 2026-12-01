package top.fseasy.imlog.data.mapper.pathmodel

import android.net.Uri
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.mapper.toUri
import top.fseasy.imlog.domain.PathResolveException
import top.fseasy.imlog.domain.model.SharedStorageRootSource
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.StorageRepository

fun createUserRootUriProviderWithStorageRepository(
    storageRepository: StorageRepository,
): suspend (UserId) -> Uri? {
  suspend fun userRootUriProvider(userId: UserId): Uri? {
    return storageRepository.getSharedStorageRootUri(userId)?.toUri()
  }
  return ::userRootUriProvider
}

/**
 * Run in IO thread for io parts.
 *
 * @param userRootUriProvider a helper see [createUserRootUriProviderWithStorageRepository]
 * @throws top.fseasy.imlog.domain.PathResolveException
 * @throws kotlinx.coroutines.CancellationException
 */
suspend fun SharedStorageRootSource.toUriOrThrow(userRootUriProvider: suspend (UserId) -> Uri?) =
    when (this) {
      is SharedStorageRootSource.Direct -> uriStr.toUri()
      is SharedStorageRootSource.LookupByUser ->
          runSuspendCatching { userRootUriProvider(userId) }
              .getOrElse { e ->
                throw PathResolveException(
                    "Get Root URI for  current user $userId get exception: ${e.message}",
                    e,
                )
              } ?: throw PathResolveException("Storage root URI for current user $userId is null.")
    }

/**
 * Run in IO thread for io parts.
 *
 * @param userRootUriProvider a helper see [createUserRootUriProviderWithStorageRepository]
 * @throws kotlinx.coroutines.CancellationException
 */
suspend fun SharedStorageRootSource.toUriOrNull(userRootUriProvider: suspend (UserId) -> Uri?) =
    when (this) {
      is SharedStorageRootSource.Direct -> uriStr.toUri()
      is SharedStorageRootSource.LookupByUser ->
          runSuspendCatching { userRootUriProvider(userId) }
              .onFailure { e ->
                Timber.w(e, "Get Root URI for  current user $userId get exception")
              }
              .getOrNull()
    }
