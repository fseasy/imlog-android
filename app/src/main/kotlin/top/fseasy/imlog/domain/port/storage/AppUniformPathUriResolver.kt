package top.fseasy.imlog.domain.port.storage

import top.fseasy.imlog.domain.model.AppUniformPathModel
import top.fseasy.imlog.domain.model.UriStr

/** Resolve [AppUniformPathModel] to [UriStr]. */
interface AppUniformPathUriResolver {
  /**
   * Rule: Main-thread safe; no exception except cancellationException
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun resolveExisting(path: AppUniformPathModel): UriStr?
}
