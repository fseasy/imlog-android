package top.fseasy.imlog.data.commonmain.database

import top.fseasy.imlog.data.commonmain.util.retry
import top.fseasy.imlog.data.database.isDbTransientError
import top.fseasy.imlog.data.database.isPrimaryKeyConflict
import top.fseasy.imlog.domain.model.DbRetryModel

internal suspend fun <T> retryWithDbModel(
    retryModel: DbRetryModel,
    maxAttempts: Int = 3,
    block: suspend () -> T,
): T {
  val (delayMs, shouldRetry) =
      when (retryModel) {
        DbRetryModel.None -> return block()
        DbRetryModel.PkConflict -> 10L to { e: Throwable -> e.isPrimaryKeyConflict() }
        DbRetryModel.TransientError -> 100L to { e: Throwable -> e.isDbTransientError() }
        DbRetryModel.AllRetriable ->
            50L to { e: Throwable -> e.isPrimaryKeyConflict() || e.isDbTransientError() }
      }

  return retry(
      maxAttempts = maxAttempts,
      delayMs = delayMs,
      blockLogName = "DbExecute",
      shouldRetry = shouldRetry,
      block = block,
  )
}
