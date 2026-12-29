package top.fseasy.imlog.debugtools

import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FaultStoreTest {
  private val point = FaultPoint.MIGRATION_EXECUTION
  private var saved: FaultRule? = null
  private fun store() = FaultStore({ saved }, { saved = it })

  @Test
  fun consumesOnlyMatchingRuleAcrossRestarts() {
    for (mode in listOf(FaultMode.THROW_ONCE, FaultMode.CANCEL_WORK, FaultMode.DELAY)) {
      val rule = FaultRule(point, mode, if (mode == FaultMode.DELAY) 500 else 0)
      store().arm(rule)
      assertNull(store().take(FaultPoint.WORK_ENQUEUE))
      assertEquals(rule, store().take(point))
      assertNull(store().peek())
    }
  }

  @Test
  fun persistentUntilClearedOrReplaced() {
    val rule = FaultRule(point, FaultMode.THROW_ALWAYS)
    store().arm(rule)
    repeat(2) { assertEquals(rule, store().take(point)) }
    store().arm(null)
    assertNull(store().take(point))
  }

  @Test
  fun rejectsInvalidRules() {
    for (ms in listOf(-1L, 0L, 120001L)) {
      assertFailsWith<IllegalArgumentException> { FaultRule(point, FaultMode.DELAY, ms) }
    }
    assertFailsWith<IllegalArgumentException> {
      FaultRule(FaultPoint.WORK_ENQUEUE, FaultMode.CANCEL_WORK)
    }
  }

  @Test
  fun oneConsumerWins() {
    val shared = store()
    shared.arm(FaultRule(point, FaultMode.THROW_ONCE))
    val hits = AtomicInteger()
    List(12) { thread { if (shared.take(point) != null) hits.incrementAndGet() } }
        .forEach { it.join() }
    assertEquals(1, hits.get())
  }
}
