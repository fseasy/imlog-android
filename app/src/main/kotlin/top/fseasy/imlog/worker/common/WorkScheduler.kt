package top.fseasy.imlog.worker.common

import android.content.Context
import top.fseasy.imlog.debugtools.FaultInjector
import top.fseasy.imlog.debugtools.FaultPoint
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.fseasy.imlog.domain.port.task.BackgroundTaskState

@Singleton
class WorkScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
  private val manager get() = WorkManager.getInstance(context)
  private val admission = Mutex()

  suspend fun enqueueUnique(
      name: String,
      request: OneTimeWorkRequest,
      policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP,
  ) {
    manager.enqueueUniqueWork(name, policy, request).await()
  }

  private suspend fun activeId(name: String): UUID? =
      manager.getWorkInfosForUniqueWorkFlow(name).first().firstOrNull { !it.state.isFinished }?.id

  suspend fun hasActiveWork(name: String): Boolean = activeId(name) != null

  suspend fun cancel(name: String) {
    manager.cancelUniqueWork(name).await()
  }

  /** For independent one-time tasks only. KEEP can reuse a different request ID. */
  fun enqueueOrResume(name: String, request: OneTimeWorkRequest): Flow<BackgroundTaskState> = flow {
    val id = admission.withLock {
      activeId(name) ?: run {
        FaultInjector.check(context, FaultPoint.WORK_ENQUEUE)
        enqueueUnique(name, request)
        request.id
      }
    }
    emitAll(observe(name, id))
  }

  fun observe(name: String, initialId: UUID): Flow<BackgroundTaskState> = flow {
    emitAll(manager.getWorkInfosForUniqueWorkFlow(name).trackTask(initialId))
  }
}

internal fun Flow<List<WorkInfo>>.trackTask(initialId: UUID): Flow<BackgroundTaskState> = flow {
  var id = initialId
  this@trackTask.transformWhile { records ->
    val work = records.firstOrNull { !it.state.isFinished } ?: records.find { it.id == id }
    if (work != null) id = work.id
    emit(work?.toTaskState() ?: BackgroundTaskState.NotFound)
    work != null && !work.state.isFinished
  }.collect { emit(it) }
}.distinctUntilChanged()

internal fun taskProgress(step: String, completed: Int, total: Int) =
    workDataOf("step" to step, "completed" to completed, "total" to total)

private fun WorkInfo.toTaskState(): BackgroundTaskState = when (state) {
  WorkInfo.State.ENQUEUED -> BackgroundTaskState.Enqueued
  WorkInfo.State.BLOCKED -> BackgroundTaskState.Blocked
  WorkInfo.State.RUNNING -> BackgroundTaskState.Running(
      progress.getString("step"), progress.getInt("completed", 0), progress.getInt("total", 0))
  WorkInfo.State.SUCCEEDED -> BackgroundTaskState.Succeeded
  WorkInfo.State.FAILED -> BackgroundTaskState.Failed(outputData.getString("error"))
  WorkInfo.State.CANCELLED -> BackgroundTaskState.Cancelled
}
