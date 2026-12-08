package top.fseasy.imlog.data.media

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.media.MediaUri
import top.fseasy.imlog.domain.media.MediaUriResolver
import top.fseasy.imlog.data.mapper.pathmodel.createUserRootUriProviderWithStorageRepository
import top.fseasy.imlog.data.mapper.pathmodel.toUnexposedUri
import top.fseasy.imlog.data.mapper.pathmodel.toUriOrThrow
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.repository.StorageRepository

@Singleton
class AndroidMediaUriResolver
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    storageRepository: StorageRepository,
) : MediaUriResolver {

  private val userRootProvider = createUserRootUriProviderWithStorageRepository(storageRepository)

  /** @throws kotlin.coroutines.cancellation.CancellationException */
  override suspend fun resolve(path: AppManagedPathModel): MediaUri? =
      resolveUri(path)?.let { MediaUri(it.toString()) }

  private suspend fun resolveUri(path: AppManagedPathModel): Uri? =
      when (path) {
        is AppManagedPathModel.Dual -> resolveUri(path.toInternal())
        is AppManagedPathModel.Internal -> path.toUnexposedUri(context)
        is AppManagedPathModel.Shared ->
            runSuspendCatching { path.toUriOrThrow(userRootProvider, context) }
                .onFailure { e -> Timber.w(e, "resolve path $path to uri failed") }
                .getOrNull()
      }
}
