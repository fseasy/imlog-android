package top.fseasy.imlog.domain.repository

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy

class ShareBatchTest {
  private val paths = AttachmentPathPolicy(StoragePathPolicy())
  private val scope = ProvisionalFileScope()
  private val files = List(2) {
    scope.track(paths.generateInternalCachePath(Instant.fromEpochMilliseconds(0), "photo.jpg"))
  }

  @Test
  fun failedInsertLeavesBothSameNamedImagesForCleanup() = runBlocking {
    assertNotEquals(files.first(), files.last())
    assertFailsWith<IllegalStateException> {
      scope.commitBatchWithDb { error("Database write failed") }
    }
    assertEquals(files, scope.drainUncommitted())
  }

  @Test
  fun cancellationBeforeInsertLeavesWholeBatchForCleanup() = runBlocking {
    var inserted = false
    launch {
      cancel()
      scope.commitBatchWithDb { inserted = true }
    }.join()
    assertTrue(!inserted)
    assertEquals(files, scope.drainUncommitted())
  }

  @Test
  fun cancellationDuringInsertKeepsAllReferencedImages() = runBlocking {
    val task = launch {
      val owner = this
      scope.commitBatchWithDb {
        owner.cancel()
        yield()
      }
    }
    task.join()
    assertTrue(task.isCancelled)
    assertTrue(scope.drainUncommitted().isEmpty())
  }
}
