package top.fseasy.imlog.worker

import androidx.work.WorkInfo
import androidx.work.WorkInfo.State
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import top.fseasy.imlog.data.storage.migration.migrationStates
import top.fseasy.imlog.domain.port.storage.DataMigrationState
import top.fseasy.imlog.domain.port.storage.DataMigrationStep
import top.fseasy.imlog.domain.port.task.BackgroundTaskState
import top.fseasy.imlog.worker.common.taskProgress
import top.fseasy.imlog.worker.common.trackTask

class MigrationWorkTest {
  private val id = UUID.randomUUID()
  private val old = UUID.randomUUID()

  private fun work(key: UUID, state: State) =
      WorkInfo(key, state, emptySet(), progress = taskProgress("CleaningUp", 2, 3))

  @Test
  fun rejectedEnqueueCanRetryToCompletion() = runBlocking {
    var current = false
    val rejected = migrationStates({ current }) { error("rejected") }
    assertEquals(listOf(DataMigrationState.Failed(null)), rejected.toList())
    val retry = migrationStates({ current }) {
      current = true
      flowOf(BackgroundTaskState.Succeeded)
    }
    assertEquals(listOf(DataMigrationState.Completed), retry.toList())
  }

  @Test
  fun terminalStatesDoNotLeaveRunning() = runBlocking {
    for (terminal in listOf(State.FAILED, State.CANCELLED, State.SUCCEEDED, null)) {
      val states = migrationStates({ false }) {
        flowOf(listOf(work(id, State.RUNNING)), listOfNotNull(terminal?.let { work(id, it) }))
            .trackTask(id)
      }
      assertEquals(
          listOf(DataMigrationState.Running(DataMigrationStep.CleaningUp, 2, 3),
              DataMigrationState.Failed(null)),
          states.toList())
    }
  }

  @Test
  fun followsReplacementAndIgnoresHistoricalCancellation() = runBlocking {
    val cancelled = work(old, State.CANCELLED)
    val states = flowOf(
        listOf(cancelled, work(id, State.ENQUEUED)),
        listOf(cancelled, work(id, State.SUCCEEDED)),
        emptyList(),
    ).trackTask(old)
    assertEquals(listOf(BackgroundTaskState.Enqueued, BackgroundTaskState.Succeeded), states.toList())
  }

  @Test
  fun cancellingObservationDoesNotReportWorkerFailure() {
    runBlocking {
      assertFailsWith<CancellationException> {
        migrationStates({ false }) { throw CancellationException() }.toList()
      }
    }
  }

  @Test
  fun currentVersionSkipsScheduling() = runBlocking {
    val states = migrationStates({ true }) { error("unexpected enqueue") }
    assertEquals(listOf(DataMigrationState.Completed), states.toList())
  }

  @Test
  fun foregroundExceptionFailsButCancellationPropagates() {
    runBlocking {
      val result = executeSafely { error("foreground") }
      assertEquals(androidx.work.ListenableWorker.Result.failure(
          androidx.work.workDataOf("error" to "Worker failed")), result)
      assertFailsWith<CancellationException> { executeSafely { throw CancellationException() } }
    }
  }
}
