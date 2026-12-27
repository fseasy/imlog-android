package top.fseasy.imlog.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class PersistedStateStoreTest {
  @Test
  fun explicitSavePropagatesFailureAndOnlyDeduplicatesSuccessfulWrites() = runBlocking {
    val failure = IllegalStateException("Write failed")
    val reported = mutableListOf<Throwable>()
    var attempts = 0
    val store =
        PersistedStateStore<String, String>(
            initialState = "",
            appScope = this,
            extractPersistTarget = { PersistTarget.Value(it) },
            persist = { if (++attempts <= 2) throw failure },
            onPersistError = { reported.add(it) },
        )

    val updateError = assertFailsWith<IllegalStateException> { store.updateAndPersist("draft") }
    assertEquals(failure.message, updateError.message)
    assertEquals("draft", store.state.value)
    val retryError = assertFailsWith<IllegalStateException> { store.persistLatestNow() }
    assertEquals(failure.message, retryError.message)
    assertTrue(reported.isEmpty())

    store.persistLatestNow()
    store.persistLatestNow()
    assertEquals(3, attempts)
  }

  @Test
  fun queuedAutosaveCannotWriteAfterRollback() = runBlocking {
    val queued = mutableListOf<Runnable>()
    var paused = true
    val dispatcher = object : CoroutineDispatcher() {
      override fun dispatch(context: CoroutineContext, block: Runnable) {
        if (paused) queued.add(block) else block.run()
      }
    }
    val writes = mutableListOf<String?>()
    val store = PersistedStateStore<String, String>(
        initialState = "base",
        appScope = CoroutineScope(coroutineContext + dispatcher),
        extractPersistTarget = { PersistTarget.Value(it) },
        persist = {
          writes.add(it)
          if (it == "merged") error("Write failed")
        },
    )
    store.markInitialized("base", "appending")
    store.tryTransition { TransitionDecision.Next("recording") }
    assertFailsWith<IllegalStateException> {
      store.updateAndPersist("merged", onFailureState = "base")
    }
    paused = false
    queued.single().run()
    coroutineContext.job.children.toList().joinAll()
    assertEquals("base", store.state.value)
    assertEquals(listOf<String?>("merged"), writes)
  }

  @Test
  fun scheduledSaveReportsFailureThroughCallback() = runBlocking {
    val failure = IllegalStateException("Write failed")
    val reported = CompletableDeferred<Throwable>()
    val store =
        PersistedStateStore<String, String>(
            initialState = "",
            appScope = this,
            extractPersistTarget = { PersistTarget.Value(it) },
            persist = { throw failure },
            onPersistError = { reported.complete(it) },
        )

    store.tryTransition { TransitionDecision.Next("draft") }
    val error = withTimeout(5_000) { reported.await() }
    assertIs<IllegalStateException>(error)
    assertEquals(failure.message, error.message)
  }
}
