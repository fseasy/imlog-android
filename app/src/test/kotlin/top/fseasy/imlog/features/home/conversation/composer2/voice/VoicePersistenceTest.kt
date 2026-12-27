package top.fseasy.imlog.features.home.conversation.composer2.voice

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.lang.reflect.Proxy
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import top.fseasy.imlog.data.commonmain.database.SqlDelightDbFactory
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.repository.MessageRepositoryImpl
import top.fseasy.imlog.data.commonmain.repository.TopicRepositoryImpl
import top.fseasy.imlog.domain.model.*
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.policy.pathpolicy.*
import top.fseasy.imlog.domain.port.audio.*
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.composer.DraftRecoveryNotice
import top.fseasy.imlog.domain.usecase.composer.VoiceDraftUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.*
import top.fseasy.imlog.features.home.conversation.ConversationUiEvent
import top.fseasy.imlog.sqldelight.SqlDelightDb

class VoicePersistenceTest {
  private val user = UserId("usr_test")
  private val topic = TopicId("top_test")
  private val paths = StoragePathPolicy()
  private val policy = VoiceDraftPathPolicy(paths)
  private val wave = Waveform(floatArrayOf(0.5f, 1f))
  private val base = VoiceDraft.Committed(VoiceDraftDetail(paths.buildDraftPath("a.aac"), 2.seconds, wave))
  private val merged = VoiceDraft.Committed(base.detail.copy(filePath = paths.buildDraftPath("c.aac")))
  private val actual = AppManagedPathModel.Shared(listOf("user", "quarantine", "renamed.aac"))

  @Test
  fun simultaneousRecordingAndMergeUseDifferentFiles() {
    val now = Clock.System.now()
    val recording = policy.newVoiceDraftPath(now, ".aac")
    val output = policy.newVoiceDraftPath(now, ".aac")
    assertNotEquals(recording, output)
    val readable = Regex("""\d{8}-\d{6}-\d{3}-\d{5}\.voice-note\.aac""")
    assertTrue(readable.matches(recording.fullRelativePath.last()))
    assertTrue(readable.matches(output.fullRelativePath.last()))
  }

  @Test
  fun defaultAttachmentNamesKeepTheirExistingFormat() {
    val now = kotlin.time.Instant.parse("2026-12-27T17:13:43.728Z")
    assertEquals(
        "20261227-171343-728.photo.jpg",
        paths.buildUserFriendlyTimestampedFilename("photo.jpg", now, TimeZone.UTC),
    )
    assertEquals(
        "20261227-171343-728.00001-unknown_name",
        paths.buildUserFriendlyTimestampedFilename(null, now, TimeZone.UTC),
    )
  }

  @Test
  fun directSendPersistsMergedRecordingAndDoesNotWriteAgainAfterTransfer() = runBlocking {
    val writes = mutableListOf<VoiceDraft?>()
    val store = VoiceDraftUiStateStore(this) { writes.add(it) }
    store.markInitialized(base)
    val current = store.state.value
    val sending = VoiceDraftUiState.Sending.Draft(merged)
    assertTrue(store.commit(current, sending, current))
    assertEquals(listOf<VoiceDraft?>(merged), writes)
    store.settleSend(sending, true)
    assertEquals(VoiceDraftUiState.Idle, store.state.value)
    assertEquals(1, writes.size)
  }

  @Test
  fun failedSendDoesNotRewriteSavedDraftOrRepeatQueuedSend() = runBlocking {
    val store = VoiceDraftUiStateStore(this) { error("No draft write expected") }
    store.markInitialized(base)
    val original = store.state.value
    val sending = VoiceDraftUiState.Sending.Draft(base)
    assertTrue(store.commit(original, sending, original))
    store.settleSend(sending, false)
    assertEquals(original, store.state.value)
    assertFalse(store.commit(original, sending, original))
  }

  @Test
  fun discardFailureKeepsOriginalDraft() = runBlocking {
    val store = VoiceDraftUiStateStore(this) { error("DB unavailable") }
    store.markInitialized(base)
    val current = store.state.value
    assertFailsWith<IllegalStateException> { store.commit(current, VoiceDraftUiState.Idle, current) }
    assertEquals(current, store.state.value)
  }

  @Test
  fun attachmentTransactionTransfersOnlyMatchingDraftAndRollsBackOnFailure() = runBlocking {
    JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
      SqlDelightDb.Schema.create(driver)
      val db = SqlDelightDbFactory.create(driver)
      val runner = SqlDelightRunner(db, Dispatchers.Unconfined, Dispatchers.Unconfined)
      val topics = TopicRepositoryImpl(db, policy, runner)
      val messages = MessageRepositoryImpl(db, runner, AttachmentPathPolicy(paths))
      val insert = InitializeAttachmentMessagesUseCase(messages, topics, runner)
      driver.execute(null, "INSERT INTO topic_message_state(topic_id,user_id) VALUES('top_test','usr_test')", 0)
      assertTrue(topics.setMessageDraftVoiceContent(user, topic, base))
      val path = base.detail.filePath
      val item = PendingAttachmentInitItem(
          quotedMessageId = null,
          sourcePath = AttachmentInitialSourcePath.InternalCache(path),
          messageTimestamp = Clock.System.now(),
          messageType = MessageType.Voice,
          metadataSnapshot = AttachmentMetadataSnapshot("test.aac"),
      )
      db.transaction {
        topics.syncClearVoiceDraftIfMatching(user, topic, merged.detail.filePath)
      }
      assertIs<LoadedVoiceDraft.Valid>(topics.getMessageVoiceDraft(user, topic))
      // Fail the final UPDATE after both INSERTs and the draft clear.
      driver.execute(null, """CREATE TRIGGER fail_last_read BEFORE UPDATE OF last_read_message_id
        ON topic_message_state BEGIN SELECT RAISE(ABORT, 'test abort'); END""", 0)
      assertFails { insert.insertSingle(user, topic, item) }
      assertIs<LoadedVoiceDraft.Valid>(topics.getMessageVoiceDraft(user, topic))
      assertEquals(0L, db.messagePagingQueries.getTopicMessageCount(topic).executeAsOne())
      driver.execute(null, "DROP TRIGGER fail_last_read", 0)
      val id = insert.insertSingle(user, topic, item)
      assertEquals(LoadedVoiceDraft.None, topics.getMessageVoiceDraft(user, topic))
      assertEquals(path, messages.getAttachmentProcessingTaskOrNull(id)?.internalCachePath)
    }
  }

  private inline fun <reified T> fake(crossinline invoke: (String, Array<out Any?>) -> Any?): T =
      Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
        invoke(method.name.substringBefore('-'), args ?: emptyArray())
      } as T

  @Test
  fun recoveryZeroRowsBacksUpMergedFileWithoutRemovingSourceSegments() = runBlocking {
    val pending = VoiceDraft.ActiveRecording.Appending(base.detail, paths.buildDraftPath("b.aac"))
    val topics = fake<TopicRepository> { method, _ ->
      when (method) {
        "getMessageVoiceDraft" -> LoadedVoiceDraft.Valid(pending)
        "setMessageDraftVoiceContent" -> false
        else -> error(method)
      }
    }
    val audio = fake<VoiceDraftAudioProcessor> { method, _ ->
      check(method == "mergeWithRecovery")
      AppendMergeResult.Merged(4.seconds, wave)
    }
    val calls = mutableListOf<String>()
    val storage = fake<StorageRepository> { method, _ ->
      calls.add(method)
      if (method == "fileSizeOrNull") 100L else CopiedStorageFile(100L, actual)
    }
    val result = VoiceDraftUseCase(storage, topics, policy, ".aac", audio)
        .prepareVoiceDraftOnEnter(user, topic)
    assertEquals(base, result.draft)
    assertEquals(pending, result.persistedDraft)
    assertEquals(actual, result.recoveryNotice?.quarantinedFilePath)
    assertEquals(listOf("fileSizeOrNull", "copyFile"), calls)
  }

  @Test fun heldSendFailureBacksUpBeforeCleanup() = checkRecordingFailure(holding = true)
  @Test fun backupFailureRetainsInternalFile() = checkRecordingFailure(holding = true, full = true)
  @Test fun failedMergeBackupOffersMergedFileWithoutDeletingSources() =
      checkRecordingFailure(holding = false, full = true, append = true)

  @Test fun lockedSaveFailurePreservesPendingFile() = checkRecordingFailure(holding = false)
  @Test fun appendSaveFailureKeepsBaseAndBacksUpMerge() = checkRecordingFailure(holding = false, append = true)

  @Test fun failedReadPreventsOverwritingUnknownDraft() =
      checkRecordingFailure(holding = false, readFailure = true)

  private fun checkRecordingFailure(
      holding: Boolean,
      full: Boolean = false,
      append: Boolean = false,
      readFailure: Boolean = false,
  ) =
      runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val notice = CompletableDeferred<DraftRecoveryNotice>()
        val calls = mutableListOf<String>()
        var sends = 0
        var copied: Any? = null
        var started = false
        lateinit var recorded: AppManagedPathModel.Internal
        val recorder = object : AudioRecorder {
          override val snapshot = MutableStateFlow(RecordingSnapshot())
          override val outputAudioFileExtension = ".aac"
          override val outputAudioMimeType = "audio/aac"
          override suspend fun start(destinationPath: AppManagedPathModel.Internal, onOsEvent: (RecordingOsEvent) -> Unit) {
            started = true
            recorded = destinationPath
          }
          override suspend fun stop() = AudioRecordResult.Success(recorded, 2.seconds, wave.bars)
          override suspend fun cancel() = AudioRecordCancelResult(recorded)
          override fun close() = Unit
        }
        val topics = fake<TopicRepository> { method, args ->
          when (method) {
            "getMessageVoiceDraft" -> {
              if (readFailure) error("Cannot read draft")
              if (append) LoadedVoiceDraft.Valid(base) else LoadedVoiceDraft.None
            }
            "setMessageDraftVoiceContent" -> if (args[2] is VoiceDraft.Committed) error("full") else true
            else -> error(method)
          }
        }
        val storage = fake<StorageRepository> { method, args ->
          calls.add(method)
          if (method == "fileSizeOrNull") return@fake 100L
          if (method == "copyFile") {
            copied = args[0]
            if (full) error("full")
            CopiedStorageFile(100L, actual)
          } else Unit
        }
        val audio = fake<VoiceDraftAudioProcessor> { method, _ ->
          when (method) {
            "validateCommitted" -> CommittedAudioCheckResult.Valid
            "mergeAudioRecording" -> MergeAudioRecordingResult.Success(4.seconds, wave)
            else -> error(method)
          }
        }
        try {
          val holder = VoiceComposerStateHolder(
              topic, user, storage, topics, policy, audio, VoiceRecordingCoordinator(recorder),
              sendVoiceDraft = { sends++; Result.failure(IllegalStateException("full")) },
              onSendUiEvent = {
                if (it is ConversationUiEvent.ShowVoiceDraftRecoveryNotice) notice.complete(it.notice)
              },
              viewModelScope = scope, appScope = this,
          )
          withTimeout(5000) {
            holder.composerMode.first { it !is VoiceComposerMode.Initializing }
            if (readFailure) {
              assertEquals(DraftRecoveryNotice.RestoreFailed, notice.await())
              holder.onStartDirectLock()
              assertFalse(started)
              return@withTimeout
            }
            when {
              holding -> { holder.onStartHolding(); holder.onStopHolding() }
              append -> { holder.onResumeLocked(); holder.onSendLocked() }
              else -> { holder.onStartDirectLock(); holder.onPauseLocked() }
            }
            val failure = notice.await()
            if (full) {
              val unbacked = assertIs<DraftRecoveryNotice.BackupFailed>(failure)
              assertNull(unbacked.quarantinedFilePath)
              assertEquals(copied, unbacked.originalFilePath)
              assertEquals(unbacked.originalFilePath, unbacked.fileToOpen())
            } else {
              val backed = assertIs<DraftRecoveryNotice.SaveFailedWithBackup>(failure)
              assertEquals(actual, backed.quarantinedFilePath)
              assertEquals(actual, backed.fileToOpen())
            }
            val expected = if (append) VoiceComposerMode.Draft(base) else VoiceComposerMode.Idle
            holder.composerMode.first { it == expected }
          }
          coroutineContext.job.children.toList().joinAll()
          if (readFailure) {
            assertFalse(started)
            assertTrue(calls.isEmpty())
            return@runBlocking
          }
          assertEquals(if (holding) 1 else 0, sends)
          if (append) {
            assertNotEquals(recorded, copied)
            assertNotEquals(base.detail.filePath, copied)
          } else assertEquals(recorded, copied)
          val cleanup = if (holding && !full) listOf("deleteFiles") else emptyList()
          assertEquals(listOf("fileSizeOrNull", "copyFile") + cleanup, calls)
        } finally {
          scope.cancel()
        }
      }
}
