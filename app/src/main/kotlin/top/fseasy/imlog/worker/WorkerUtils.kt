package top.fseasy.imlog.worker

import androidx.work.workDataOf
import top.fseasy.imlog.common.KermitLoggers
import androidx.work.ListenableWorker.Result as WorkerResult

internal fun failureWithLog(reason: String, throwable: Throwable? = null): WorkerResult {
  KermitLoggers.bgTask.w(throwable) { "WorkManager failure on <$reason>" }
  return WorkerResult.failure(workDataOf("error" to reason))
}
