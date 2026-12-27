package top.fseasy.imlog.worker

import androidx.work.workDataOf
import top.fseasy.imlog.common.KermitLoggers
import androidx.work.ListenableWorker.Result as WorkerResult

internal fun failureWithLog(reason: String, throwable: Throwable? = null): WorkerResult {
  KermitLoggers.bgTask.w(throwable) { "WorkManager failure on <$reason>" }
  return WorkerResult.failure(workDataOf("error" to reason))
}

internal suspend fun executeSafely(
    onFailure: suspend (Exception) -> WorkerResult = { failureWithLog("Worker failed", it) },
    block: suspend () -> WorkerResult,
): WorkerResult = try {
  block()
} catch (e: kotlin.coroutines.cancellation.CancellationException) {
  throw e
} catch (e: Exception) {
  onFailure(e)
}
