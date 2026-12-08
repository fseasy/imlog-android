package top.fseasy.imlog.domain.media

import top.fseasy.imlog.domain.model.AppManagedPathModel

/** Resolve [AppManagedPathModel] to [MediaUri]. */
fun interface MediaUriResolver {
  /**
   * Rule: Main-thread safe; no exception except cancellationException
   *
   * @throws kotlinx.coroutines.CancellationException
   */
  suspend fun resolve(path: AppManagedPathModel): MediaUri?
}
