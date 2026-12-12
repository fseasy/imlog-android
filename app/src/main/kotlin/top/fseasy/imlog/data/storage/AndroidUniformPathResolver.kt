package top.fseasy.imlog.data.storage

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import top.fseasy.imlog.data.mapper.toSupportedUriOrNull
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.data.storage.saf.SafTreeUriResolver
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.port.storage.AppUniformPathUriResolver

@Singleton
class AndroidUniformPathResolver
@Inject
internal constructor(
  private val uriResolver: AndroidManagedPathUriResolver,
  private val safTreeUriResolver: SafTreeUriResolver,
) : AppUniformPathUriResolver {
  /**
   * Main-thread safe;
   *
   * no exception except cancellationException
   *
   * @throws CancellationException
   */
  override suspend fun resolveExistingOrNull(path: AppUniformPathModel): UriStr? {
    val resolvedUri =
        when (path) {
          is AppManagedPathModel -> uriResolver.resolveExistingOrNull(path)
          is UriStr ->
              path.toSupportedUriOrNull()?.takeIf { safTreeUriResolver.exists(it, null) }
                  ?: return null
        } ?: return null
    return resolvedUri.toUriStr()
  }
}
