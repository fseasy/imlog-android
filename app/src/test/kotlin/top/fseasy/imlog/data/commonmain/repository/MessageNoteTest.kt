package top.fseasy.imlog.data.commonmain.repository

import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import top.fseasy.imlog.common.ObserveResult
import top.fseasy.imlog.data.commonmain.database.SqlDelightDbFactory
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.database.userAvatarModelAdapter
import top.fseasy.imlog.data.commonmain.repository.entitymapper.toDomain
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.AsrSegment
import top.fseasy.imlog.domain.model.message.AsrTranscript
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot
import top.fseasy.imlog.domain.model.message.EditField
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.policy.pathpolicy.AttachmentPathPolicy
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.policy.pathpolicy.VoiceDraftPathPolicy
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.AttachmentInitialSourcePath
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.InitializeAttachmentMessagesUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ingestion.PendingAttachmentInitItem
import top.fseasy.imlog.features.home.conversation.Destination
import top.fseasy.imlog.features.home.conversation.messagepresentation.editor.EditorExit
import top.fseasy.imlog.features.home.conversation.MessageAction
import top.fseasy.imlog.features.home.conversation.messagepresentation.editor.MessageEditor
import top.fseasy.imlog.features.home.conversation.MessagePresentation
import top.fseasy.imlog.features.home.conversation.messagepresentation.MessageSession
import top.fseasy.imlog.features.home.conversation.messagepresentation.editor.SaveStatus
import top.fseasy.imlog.features.home.conversation.menuActions
import top.fseasy.imlog.features.home.conversation.timeline.TimelineContentNoteUiModel.AsrPreview
import top.fseasy.imlog.features.home.conversation.timeline.TimelineContentNoteUiModel.Caption
import top.fseasy.imlog.features.home.conversation.timeline.toUiModel
import top.fseasy.imlog.sqldelight.SqlDelightDb

class MessageNoteTest {
  private val user = UserId("usr_test")
  private val topic = TopicId("top_test")
  private val paths = StoragePathPolicy()
  private val attachments = AttachmentPathPolicy(paths)

  private inner class Store(val driver: JdbcSqliteDriver) {
    val db = SqlDelightDbFactory.create(driver)
    val runner = SqlDelightRunner(db, Dispatchers.Unconfined, Dispatchers.Unconfined)
    val repo = MessageRepositoryImpl(db, runner, attachments)
    val insert = InitializeAttachmentMessagesUseCase(
        repo, TopicRepositoryImpl(db, VoiceDraftPathPolicy(paths), runner), runner,
    )

    fun sql(statement: String) {
      driver.execute(null, statement, 0)
    }

    fun scalar(sql: String) = driver.executeQuery(null, sql, { cursor ->
      check(cursor.next().value)
      QueryResult.Value(cursor.getString(0))
    }, 0).value

    fun rows() = db.messagePagingQueries.getPagedMessages(topic, 100, 0).executeAsList()
    fun note() = rows().single().toDomain(attachments).toUiModel(user).note
    suspend fun transcript(id: MessageId) =
        (repo.observeTranscript(id).first() as ObserveResult.Success).data
  }

  private fun withStore(block: suspend Store.() -> Unit) = runBlocking {
    JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
      SqlDelightDb.Schema.create(driver)
      with(Store(driver)) {
        sql("PRAGMA foreign_keys = ON")
        val avatar = userAvatarModelAdapter.encode(AvatarModel.Preset.default())
        sql("INSERT INTO users VALUES('usr_test','name','$avatar',1,1,1)")
        sql("INSERT INTO topics(id,name,avatar_model,created_at,attributes_updated_at) VALUES('top_test','test','',1,1)")
        sql("INSERT INTO topic_message_state(topic_id,user_id) VALUES('top_test','usr_test')")
        block()
      }
    }
  }

  private suspend fun MessageRepositoryImpl.setCaption(id: MessageId, caption: String) =
      editMessage(topic, user, id, EditField.Caption, caption)

  private fun item(type: MessageType.Attachment, time: Long = 10) =
      PendingAttachmentInitItem(
          null, AttachmentInitialSourcePath.ExternalPicked(UriStr("content://test/$time")),
          Instant.fromEpochMilliseconds(time), type, AttachmentMetadataSnapshot("file-$time"),
      )

  @Test fun bodyEditsRespectOwnershipQuotesAndReadState() = withStore {
    sql("INSERT INTO topic_members VALUES('top_test','usr_test','owner',1,1)")
    val first = repo.syncInsertTextMessage(topic, user, null, "one", Instant.fromEpochMilliseconds(1))
    val reply = repo.syncInsertTextMessage(topic, user, first, "two", Instant.fromEpochMilliseconds(2))
    val initial = rows().map { it.id to it.created_at }
    val other = UserId("usr_other")
    val wrongTopic = TopicId("top_other")
    assertFalse(repo.editMessage(topic, other, first, EditField.Body, "bad"))
    assertFalse(repo.editMessage(wrongTopic, user, first, EditField.Body, "bad"))
    assertFalse(repo.editMessage(topic, user, first, EditField.Body, "  \n"))
    assertFalse(repo.editMessage(topic, user, first, EditField.Caption, "bad"))
    val text = "  replaced\r\n🎧  "
    assertTrue(repo.editMessage(topic, user, first, EditField.Body, text))
    assertTrue(repo.editMessage(topic, user, reply, EditField.Body, "latest"))
    assertEquals(initial, rows().map { it.id to it.created_at })
    assertEquals(first, rows().first().quoted_message_id)
    assertNull(rows().last().quoted_message_id)
    assertEquals(text, rows().first().quoted_text)
    assertEquals(listOf(first), repo.searchMessages(topic, "replaced"))
    assertTrue(repo.searchMessages(topic, "one").isEmpty())
    assertEquals("latest", db.topicSelectQueries.getCurrentUserHomeScreenTopics(user).executeAsOne().last_message_text)
    assertNull(scalar("SELECT last_read_message_id FROM topic_message_state"))
    assertNull((repo.observeMessageDetail(wrongTopic, first).first() as ObserveResult.Success).data)
    assertTrue(repo.delete(first))
    assertFalse(repo.editMessage(topic, user, first, EditField.Body, "gone"))
    assertNull((repo.observeMessageDetail(topic, first).first() as ObserveResult.Success).data)
  }

  @Test fun fileEditsKeepLongCaptionAndPhysicalName() = withStore {
    val id = insert.insertSingle(user, topic, item(MessageType.Audio))
    val generated = "🎧".repeat(241)
    val caption = "  $generated\r\nb\nc\nd  "
    val target = MessagePresentation(id, Destination.Caption)
    assertFalse(repo.editMessage(topic, user, id, EditField.Filename, "early"))
    assertTrue(repo.saveGeneratedCaption(id, generated))
    assertEquals(generated, rows().single().caption)
    assertTrue(repo.editMessage(topic, user, id, EditField.Caption, caption))
    val read = repo.observeMessageDetail(topic, id).first() as ObserveResult.Success
    val message = assertNotNull(read.data)
    assertEquals(caption, message.caption)
    assertTrue(target.accepts(message, UserId("usr_other")))
    assertFalse(target.accepts(message.copy(caption = " "), user))
    assertFalse(target.accepts(message.copy(caption = null), user))
    sql("UPDATE messages SET file_path='shared/test/a.mp3', display_filename='a.b.mp3'")
    val rename = repo.observeMessageDetail(topic, id, EditField.Filename).first() as ObserveResult.Success
    assertNull(assertNotNull(rename.data).caption)
    assertFalse(repo.editMessage(topic, user, id, EditField.Filename, "../bad"))
    assertTrue(repo.editMessage(topic, user, id, EditField.Filename, "new.name"))
    assertEquals("new.name.mp3", rows().single().attachment_display_filename)
    assertEquals("shared/test/a.mp3", scalar("SELECT file_path FROM messages"))
    assertEquals(caption, rows().single().caption)
    assertTrue(repo.editMessage(topic, user, id, EditField.Caption, "  \n".repeat(100)))
    assertEquals("", rows().single().caption)
    assertFalse(repo.saveGeneratedCaption(id, "late"))
    sql("CREATE TRIGGER skip BEFORE UPDATE ON messages BEGIN SELECT RAISE(IGNORE); END")
    assertFalse(repo.editMessage(topic, user, id, EditField.Caption, "ignored"))
  }

  @Test fun actionsAcrossTypesAndSenders() = withStore {
    val items = MessageType.Attachment.entries.mapIndexed { i, type -> item(type, 10L + i) }
    insert.insertBatch(user, topic, items, "body")
    for (persisted in listOf(false, true)) {
      if (persisted) sql("UPDATE messages SET file_path='shared/test/a.bin' WHERE type != 'text'")
      sql("UPDATE messages SET caption='note', asr_preview='  ' WHERE type IN ('audio','video','voice')")
      for (row in rows()) {
        for (own in listOf(false, true)) {
          val model = row.toDomain(attachments).toUiModel(if (own) user else UserId("usr_other"))
          val actions = model.menuActions()
          val destinations = actions.filterIsInstance<MessagePresentation>().map { it.destination }
          assertTrue(actions.contains(MessageAction.Quote(row.id)))
          assertEquals(row.type == MessageType.Text, actions.any { it is MessageAction.Copy })
          assertEquals(row.type == MessageType.Text, Destination.Reader in destinations)
          assertEquals(own && row.type == MessageType.Text, Destination.EditBody in destinations)
          assertEquals(own && row.type != MessageType.Text, Destination.EditCaption in destinations)
          assertEquals(own && persisted && row.type in listOf(MessageType.Audio, MessageType.GenericFile),
              Destination.Rename in destinations)
          assertEquals(row.type in listOf(MessageType.Audio, MessageType.Voice), Destination.Playback in destinations)
        }
      }
    }
  }

  @Test fun editSessionRestoresOnlyTargetAndGuardsPendingSave() = withStore {
    val id = repo.syncInsertTextMessage(topic, user, null, "original", Instant.fromEpochMilliseconds(10))
    coroutineScope {
      val saved = SavedStateHandle()
      val session = MessageSession(saved, this, repo, topic, user)
      val target = MessagePresentation(id, Destination.EditBody)
      session.open(target)
      val row = assertNotNull((session.detail(target).first() as ObserveResult.Success).data)
      session.startEditing(target, row)
      val edit = assertNotNull(session.editor)
      assertFalse(edit.canSave)
      assertEquals(EditorExit.Close, edit.exit)
      edit.update(TextFieldValue("  "))
      assertFalse(edit.canSave)
      assertEquals(EditorExit.Confirm, edit.exit)
      edit.update(TextFieldValue("original"))
      assertEquals(EditorExit.Close, edit.exit)
      edit.update(TextFieldValue("unsaved"))
      assertEquals(EditorExit.Confirm, edit.exit)
      session.startEditing(target, row)
      assertEquals("unsaved", session.editor?.input?.text)
      val restored = MessageSession(saved, this, repo, topic, user)
      assertEquals(target, restored.target)
      assertNull(restored.editor)
      assertEquals("original", rows().single().text)
      sql("CREATE TRIGGER skip BEFORE UPDATE ON messages BEGIN SELECT RAISE(IGNORE); END")
      session.save(edit)
      session.save(edit)
      session.close(target)
      assertEquals(SaveStatus.Saving, edit.status)
      assertEquals(EditorExit.Blocked, edit.exit)
      assertEquals(target, session.target)
      yield()
      assertEquals(SaveStatus.Failed, edit.status)
      assertEquals(EditorExit.Confirm, edit.exit)
      assertEquals("unsaved", edit.input.text)
      assertTrue(edit.canSave)
      sql("DROP TRIGGER skip")
      session.save(edit)
      yield()
      assertNull(session.target)
      assertEquals("unsaved", rows().single().text)
      session.open(target.copy())
      session.close(target)
      assertNotNull(session.target)
    }
  }

  @Test fun filenameEditorAllowsLongStemsButRejectsLineBreaks() = withStore {
    val id = insert.insertSingle(user, topic, item(MessageType.GenericFile))
    sql("UPDATE messages SET file_path='shared/test/a.txt', display_filename='a.txt'")
    val result = repo.observeMessageDetail(topic, id, EditField.Filename).first()
    val row = assertNotNull((result as ObserveResult.Success).data)
    val edit = MessageEditor(EditField.Filename, row)
    val longName = "记录".repeat(100)
    edit.update(TextFieldValue(longName))
    assertTrue(edit.canSave)
    assertEquals(".txt", edit.suffix)
    for (lineBreak in listOf("\n", "\r\n", "\u2028", "\u2029")) {
      val invalid = "a${lineBreak}b"
      edit.update(TextFieldValue(invalid))
      assertEquals(longName, edit.input.text)
      assertFalse(EditField.Filename.valid(invalid))
    }
  }

  @Test fun oneSubscriptionTracksReplacementAndRemoval() = withStore {
    val id = insert.insertSingle(user, topic, item(MessageType.Voice))
    withTimeout(5000) {
      val events = repo.observeTranscript(id).produceIn(this)
      try {
        assertNull((events.receive() as ObserveResult.Success).data)
        for (text in listOf("a", "b")) {
          assertTrue(repo.saveTranscript(id, AsrTranscript(text)))
          assertEquals(text, (events.receive() as ObserveResult.Success).data?.fullText)
        }
        assertTrue(repo.deleteTranscript(id))
        assertNull((events.receive() as ObserveResult.Success).data)
        assertNotNull((repo.observeMessageDetail(topic, id).first() as ObserveResult.Success).data)
      } finally {
        events.cancel()
      }
    }
  }

  @Test fun shareKeepsTrailingTextIndependent() = withStore {
    val images = listOf(item(MessageType.Image), item(MessageType.Image, 11))
    val ids = insert.insertBatch(user, topic, images, "备注").map { it.messageId }
    val ordered = rows().reversed()
    assertEquals(ids, ordered.take(2).map { it.id })
    assertTrue(ordered.all { it.caption == null && it.asr_preview == null })
    assertTrue(ordered.take(2).all { it.type == MessageType.Image && it.text == null })
    val text = ordered.last()
    assertEquals(MessageType.Text, text.type)
    assertEquals("备注", text.text)
    assertEquals(listOf(text.id), repo.searchMessages(topic, "备注"))
    assertFalse(repo.setCaption(text.id, "invalid"))
    assertFalse(repo.saveTranscript(ids.first(), AsrTranscript("invalid")))
    insert.insertBatch(user, topic, images, "  ")
    assertEquals(5, rows().size)
  }

  @Test fun captionAndTranscriptAreIndependent() = withStore {
    val id = insert.insertSingle(user, topic, item(MessageType.Voice))
    assertNull(note())
    assertFalse(repo.saveGeneratedCaption(id, "   "))
    assertTrue(repo.saveGeneratedCaption(id, "自动"))
    assertEquals(Caption("自动"), note())
    val before = assertNotNull(repo.captionSnapshot(id))
    assertTrue(repo.saveGeneratedCaption(id, "手动重试", before))
    val snapshot = assertNotNull(repo.captionSnapshot(id))
    assertTrue(repo.setCaption(id, "人工关键词"))
    assertTrue(repo.setCaption(id, "手动重试"))
    assertFalse(repo.saveGeneratedCaption(id, "过期", snapshot))
    assertTrue(repo.setCaption(id, "人工关键词"))
    assertFalse(repo.saveGeneratedCaption(id, "过期"))
    val prefix = "字".repeat(199) + "🎧"
    val first = AsrSegment(51.milliseconds, "行\n一")
    val last = AsrSegment(3020.milliseconds, "二")
    val full = prefix + "关键词%_尾部"
    assertTrue(repo.saveTranscript(id, AsrTranscript(full, listOf(last, first))))
    assertEquals(Caption("人工关键词"), note())
    assertEquals(listOf(id), repo.searchMessages(topic, "关键词"))
    assertEquals(listOf(id), repo.searchMessages(topic, "%_尾部"))
    assertTrue(repo.setCaption(id, " \t\n"))
    assertFalse(repo.saveGeneratedCaption(id, "迟到"))
    assertEquals(AsrPreview(prefix), note())
    assertEquals(AsrTranscript(full, listOf(first, last)), transcript(id))
    assertEquals(listOf(id), repo.searchMessages(topic, "尾部"))
    assertEquals(id.value, scalar("SELECT last_read_message_id FROM topic_message_state"))
    assertEquals(10L, rows().single().created_at.toEpochMilliseconds())
    assertTrue(repo.setCaption(id, "新描述"))
    assertEquals(Caption("新描述"), note())
    assertEquals(full, transcript(id)?.fullText)
    val replacement = AsrTranscript("🎧".repeat(201))
    assertTrue(repo.saveTranscript(id, replacement))
    assertEquals("🎧".repeat(200), rows().single().asr_preview)
    assertEquals(replacement, transcript(id))
    assertTrue(repo.searchMessages(topic, "尾部").isEmpty())
    assertTrue(repo.setCaption(id, ""))
    assertTrue(repo.deleteTranscript(id))
    assertFalse(repo.deleteTranscript(id))
    assertNull(note())
    assertNull(transcript(id))
    assertTrue(repo.searchMessages(topic, "尾部").isEmpty())
  }

  @Test fun editsPreserveMessageOrderAndReadCursorAcrossAttachmentTypes() = withStore {
    val items = MessageType.Attachment.entries.mapIndexed { i, type -> item(type, 10L + i) }
    val ids = insert.insertBatch(user, topic, items).map { it.messageId }
    val initial = rows().map { it.id to it.created_at }
    for ((index, id) in ids.withIndex()) {
      assertTrue(repo.setCaption(id, "描述"))
      val playable = items[index].messageType is MessageType.Playable
      assertEquals(playable, repo.saveTranscript(id, AsrTranscript("完整文本")))
      assertTrue(assertNotNull(repo.captionSnapshot(id)).updatedAt > items[index].messageTimestamp)
    }
    assertEquals(initial, rows().map { it.id to it.created_at })
    assertEquals(ids.last().value, scalar("SELECT last_read_message_id FROM topic_message_state"))
    assertEquals(ids.reversed(), repo.searchMessages(topic, "描述"))
    rows().forEach { assertEquals(Caption("描述"), it.toDomain(attachments).toUiModel(user).note) }
    sql("UPDATE messages SET caption = '   '")
    sql("UPDATE messages SET asr_preview = '  ' WHERE type = 'audio'")
    val notes = rows().associate { it.type to it.toDomain(attachments).toUiModel(user).note }
    assertNull(notes[MessageType.Audio])
    assertEquals(AsrPreview("完整文本"), notes[MessageType.Voice])
  }

  @Test fun interruptedWritesAndDeletesRollBackAndDeletedMessagesStayHidden() = withStore {
    val id = insert.insertSingle(user, topic, item(MessageType.Video))
    val old = AsrTranscript("旧结果")
    assertTrue(repo.saveTranscript(id, old))
    assertFalse(repo.saveTranscript(id, AsrTranscript("  ")))
    assertNull(scalar("SELECT segments FROM message_asr_transcripts"))
    sql("CREATE TRIGGER interrupt BEFORE INSERT ON message_asr_transcripts BEGIN SELECT RAISE(ABORT,'stop'); END")
    assertFails { repo.saveTranscript(id, AsrTranscript("新结果")) }
    sql("DROP TRIGGER interrupt")
    sql("CREATE TRIGGER interrupt BEFORE DELETE ON message_asr_transcripts BEGIN SELECT RAISE(IGNORE); END")
    assertFails { repo.deleteTranscript(id) }
    sql("DROP TRIGGER interrupt")
    assertNull(note())
    assertEquals(listOf(id), repo.searchMessages(topic, old.fullText))
    assertEquals(old, transcript(id))
    assertTrue(repo.delete(id))
    assertNull(transcript(id))
    assertFalse(repo.saveTranscript(id, old))
    assertFalse(repo.saveGeneratedCaption(id, "迟到"))
    assertFalse(repo.setCaption(id, "编辑"))
    assertTrue(repo.searchMessages(topic, "旧").isEmpty())
    sql("DELETE FROM messages")
    assertEquals("0", scalar("SELECT count(*) FROM message_asr_transcripts"))
  }

  @Test fun migrationPreservesLegacyTextAndExplicitClearSurvivesReopen() = runBlocking {
    val file = File.createTempFile("message-note", ".db")
    val id = MessageId("msg_old")
    try {
      File("src/main/sqldelight/databases/4.db").copyTo(file, overwrite = true)
      JdbcSqliteDriver("jdbc:sqlite:$file").use { driver ->
        with(Store(driver)) {
          sql("INSERT INTO messages(id,topic_id,sender_id,type,text,created_at,attributes_updated_at) VALUES('msg_old','top_test','usr_test','audio','legacy',1,1)")
          SqlDelightDb.Schema.migrate(driver, 4, SqlDelightDb.Schema.version)
          val row = rows().single()
          assertEquals("legacy", row.text)
          assertNull(row.caption)
          assertNull(row.asr_preview)
          assertNull(transcript(id))
          assertTrue(repo.searchMessages(topic, "legacy").isEmpty())
          assertTrue(repo.setCaption(id, " "))
        }
      }
      JdbcSqliteDriver("jdbc:sqlite:$file").use { driver ->
        val repo = Store(driver).repo
        assertEquals("", repo.captionSnapshot(id)?.caption)
        assertFalse(repo.saveGeneratedCaption(id, "迟到"))
      }
    } finally {
      file.delete()
    }
  }
}
