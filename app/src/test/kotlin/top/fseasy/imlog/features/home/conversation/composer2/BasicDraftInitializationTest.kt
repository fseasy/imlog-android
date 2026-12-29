package top.fseasy.imlog.features.home.conversation.composer2

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import top.fseasy.imlog.domain.model.MessageBasicDraft
import top.fseasy.imlog.domain.model.message.MessageId

class BasicDraftInitializationTest {
  @Test
  fun staysLoadingUntilInitializationCompletes() = runBlocking {
    val started = CompletableDeferred<Unit>()
    val finish = CompletableDeferred<Unit>()
    val state = initializeBasicDraft(load = { null }) {
      started.complete(Unit)
      finish.await()
    }
    started.await()
    assertEquals(BasicDraftLoadState.Loading, state.value)
    finish.complete(Unit)
    assertEquals(BasicDraftLoadState.Ready, state.first { it != BasicDraftLoadState.Loading })
  }

  @Test
  fun failedReadDoesNotInitializeEmptyDraftAndReopeningRestoresOriginal() = runBlocking {
    val original = MessageBasicDraft(quotedMessageId = MessageId("msg_test"), text = "original")
    val initialized = mutableListOf<MessageBasicDraft?>()
    val state = coroutineScope {
      initializeBasicDraft(load = { error("Read failed") }) { initialized.add(it) }
    }
    assertEquals(BasicDraftLoadState.Failed, state.value)
    assertTrue(initialized.isEmpty())

    val reopened = coroutineScope {
      initializeBasicDraft(load = { original }) { initialized.add(it) }
    }
    assertEquals(BasicDraftLoadState.Ready, reopened.value)
    assertEquals(listOf<MessageBasicDraft?>(original), initialized)
  }

  @Test
  fun missingDraftInitializesNormally() = runBlocking {
    var initialized = false
    val state = coroutineScope {
      initializeBasicDraft(load = { null }) { initialized = it == null }
    }
    assertEquals(BasicDraftLoadState.Ready, state.value)
    assertTrue(initialized)
  }

  @Test
  fun cancellationDoesNotReportFailureOrInitialize() = runBlocking {
    var initialized = false
    val state = coroutineScope {
      initializeBasicDraft(load = { throw CancellationException() }) { initialized = true }
    }
    assertEquals(BasicDraftLoadState.Loading, state.value)
    assertFalse(initialized)
  }
}
