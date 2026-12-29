package top.fseasy.imlog.data.commonmain.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import top.fseasy.imlog.common.safeObserveFlowOrNull
import top.fseasy.imlog.data.commonmain.database.SqlDelightRunner
import top.fseasy.imlog.data.commonmain.mapper.VoiceDraftJson
import top.fseasy.imlog.data.commonmain.mapper.toLoadedVoiceDraft
import top.fseasy.imlog.data.commonmain.mapper.toVoiceDraftJson
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.DbRetryModel
import top.fseasy.imlog.domain.model.HomeTopic
import top.fseasy.imlog.domain.model.LoadedVoiceDraft
import top.fseasy.imlog.domain.model.MessageBasicDraft
import top.fseasy.imlog.domain.model.MessageDraftPreview
import top.fseasy.imlog.domain.model.MessagePreview
import top.fseasy.imlog.domain.model.Topic
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicMemberRole
import top.fseasy.imlog.domain.model.TopicPreference
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.policy.pathpolicy.VoiceDraftPathPolicy
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.sqldelight.GetCurrentUserHomeScreenTopics as HomeTopicEntity
import top.fseasy.imlog.sqldelight.SqlDelightDb
import top.fseasy.imlog.sqldelight.Topic_members as TopicMemberEntity
import top.fseasy.imlog.sqldelight.Topic_message_state
import top.fseasy.imlog.sqldelight.Topic_preference as TopicPreferenceEntity
import top.fseasy.imlog.sqldelight.Topics as TopicEntity

class TopicRepositoryImpl(
    private val database: SqlDelightDb,
    private val voiceDraftPathPolicy: VoiceDraftPathPolicy,
    private val dbRunner: SqlDelightRunner,
) : TopicRepository {

  override fun observeTopicOrNull(topicId: TopicId): Flow<Topic?> =
      safeObserveFlowOrNull({ "No Topic found for id=${topicId}" }) {
        database.topicSelectQueries
            .getTopicById(topicId)
            .asFlow()
            .mapToOneOrNull(dbRunner.readDbDispatcher)
            .map {
              it?.toDomain()
            }
      }

  override fun observeTopicPreferenceOrNull(
      userId: UserId,
      topicId: TopicId,
  ): Flow<TopicPreference?> =
      safeObserveFlowOrNull({ "Observe TopicPersonalState failed on id=${topicId}" }) {
        database.topicSelectQueries
            .getPreference(topic_id = topicId, user_id = userId)
            .asFlow()
            .mapToOneOrNull(dbRunner.readDbDispatcher)
            .map { it?.toDomain() }
      }

  /** Used for Log Screen Topics lists (home screen) */
  override fun observeHomeTopics(userId: UserId): Flow<List<HomeTopic>> {
    return database.topicSelectQueries
        .getCurrentUserHomeScreenTopics(userId)
        .asFlow()
        .mapToList(dbRunner.readDbDispatcher)
        .map { rows -> rows.map { it.toDomain(userId) } }
  }

  /** @see top.fseasy.imlog.domain.usecase.appinit.WelcomeUseCase */
  override suspend fun countAllRelatedTopicsForUser(userId: UserId): Long = dbRunner.read {
    database.topicSelectQueries.countAllRelatedTopicsForUser(userId).executeAsOne()
  }

  /**
   * NOTE: it's SYNC. Not In IO thread, not in transaction. It's expected to be used in
   * withContext(IO) and transaction block!
   *
   * @throws Exception
   */
  override fun syncCreateNewTopic(
      creatorId: UserId,
      name: String,
      avatarModel: TopicAvatarModel,
      description: String?,
      createdAt: Instant,
  ): TopicId {
    val topicId = TopicId.random()
    val createdAtMs = createdAt.toEpochMilliseconds()

    // needs to insert to 3 tables: 1. topic 2. personal state 3. topic-members
    database.topicQueries.insertTopic(
        TopicEntity(
            id = topicId,
            name = name,
            avatar_model = avatarModel,
            description = description,
            creator_id = creatorId,
            created_at = createdAtMs,
            attributes_updated_at = createdAtMs,
            archived = false,
        ),
    )
    database.topicQueries.insertPersonalPreference(
        TopicPreferenceEntity(
            topic_id = topicId,
            user_id = creatorId,
            pinned = false,
            background = null,
            attributes_updated_at = createdAtMs,
        ),
    )
    database.topicQueries.insertMember(
        TopicMemberEntity(
            topic_id = topicId,
            user_id = creatorId,
            role = TopicMemberRole.Admin,
            joined_at = createdAtMs,
            attributes_updated_at = createdAtMs,
        ),
    )
    database.topicQueries.insertMessageState(
        Topic_message_state(
            topic_id = topicId,
            user_id = creatorId,
            last_read_message_id = null,
            draft_quoted_message_id = null,
            draft_text_content = null,
            draft_voice_content = null,
        ),
    )
    return topicId
  }

  override suspend fun createNewTopic(
      creatorId: UserId,
      name: String,
      avatarModel: TopicAvatarModel,
      description: String?,
      createdAt: Instant,
  ): TopicId = dbRunner.writeTransaction {
    syncCreateNewTopic(
        creatorId = creatorId,
        name = name,
        avatarModel = avatarModel,
        description = description,
        createdAt = createdAt,
    )
  }

  override suspend fun updateTopicName(
      userId: UserId,
      topicId: TopicId,
      newName: String,
  ): Boolean = dbRunner.write {
    val now = System.currentTimeMillis()
    val rowsAffected =
        database.topicUpdateQueries
            .updateTopicName(
                newName = newName,
                updatedAt = now,
                topicId = topicId,
                triggerUserId = userId,
                adminRoleValue = TopicMemberRole.Admin,
            )
            .value
    rowsAffected > 0L
  }

  override suspend fun updateTopicDescription(
      userId: UserId,
      topicId: TopicId,
      newDescription: String?,
  ): Boolean = dbRunner.write {
    val now = System.currentTimeMillis()
    val rowsAffected =
        database.topicUpdateQueries
            .updateTopicDescription(
                newDescription = newDescription,
                updatedAt = now,
                topicId = topicId,
                triggerUserId = userId,
                adminRoleValue = TopicMemberRole.Admin,
            )
            .value
    rowsAffected > 0L
  }

  override suspend fun updateAvatarModel(
      userId: UserId,
      topicId: TopicId,
      newAvatarModel: TopicAvatarModel,
  ): Boolean = dbRunner.write {
    val now = System.currentTimeMillis()
    val rowsAffected =
        database.topicUpdateQueries
            .updateTopicAvatarModel(
                newAvatarModel = newAvatarModel,
                updatedAt = now,
                topicId = topicId,
                triggerUserId = userId,
                adminRoleValue = TopicMemberRole.Admin,
            )
            .value
    rowsAffected > 0L
  }

  override suspend fun updateTopicBackground(
      userId: UserId,
      topicId: TopicId,
      background: String?,
  ): Boolean = dbRunner.write {
    val now = System.currentTimeMillis()
    val rowsAffected =
        database.topicUpdateQueries
            .updateTopicPersonalBackground(
                newBackground = background,
                updatedAt = now,
                topicId = topicId,
                triggerUserId = userId,
            )
            .value
    rowsAffected > 0L
  }

  override suspend fun pinTopic(userId: UserId, topicId: TopicId, pinned: Boolean): Boolean =
      dbRunner.write {
        val now = System.currentTimeMillis()
        val rowsAffected =
            database.topicUpdateQueries
                .updateTopicPersonalPinned(
                    newPinned = pinned,
                    updatedAt = now,
                    topicId = topicId,
                    triggerUserId = userId,
                )
                .value
        rowsAffected > 0L
      }

  override suspend fun archiveTopic(
      userId: UserId,
      topicId: TopicId,
      archived: Boolean,
  ): Boolean = dbRunner.write {
    val rowsAffected =
        database.topicUpdateQueries
            .updateTopicArchived(
                newArchived = archived,
                updatedAt = Clock.System.now().toEpochMilliseconds(),
                topicId = topicId,
                triggerUserId = userId,
                adminRoleValue = TopicMemberRole.Admin,
            )
            .value
    rowsAffected > 0L
  }

  override suspend fun deleteTopic(userId: UserId, topicId: TopicId): Boolean = dbRunner.write {
    val rowsAffected =
        database.topicQueries
            .deleteTopic(
                topicId = topicId,
                triggerUserId = userId,
                adminRoleValue = TopicMemberRole.Admin,
            )
            .value
    rowsAffected > 0L
  }

  override suspend fun getMessageBasicDraft(userId: UserId, topicId: TopicId): MessageBasicDraft? =
      dbRunner.read(DbRetryModel.TransientError) {
        val entity =
            database.topicSelectQueries
                .getMessageBasicDraft(topicId = topicId, userId = userId)
                .executeAsOneOrNull() ?: return@read null
        buildMessageBasicDraft(
            quotedMessageId = entity.draft_quoted_message_id,
            text = entity.draft_text_content,
        )
      }

  override fun syncClearVoiceDraftIfMatching(
      userId: UserId,
      topicId: TopicId,
      path: AppManagedPathModel.Internal,
  ) {
    val loaded =
        database.topicSelectQueries.getMessageVoiceDraft(topicId, userId)
            .executeAsOneOrNull()
            ?.draft_voice_content
            .toLoadedVoiceDraft()
    val draft = (loaded as? LoadedVoiceDraft.Valid)?.draft as? VoiceDraft.Committed
    if (draft?.detail?.filePath != path) return
    val updated =
        database.topicUpdateQueries
            .updateTopicMessageDraftVoice(newVoice = null, topicId = topicId, triggerUserId = userId)
            .value
    check(updated > 0L) { "Could not transfer voice draft to attachment" }
  }

  override suspend fun getMessageVoiceDraft(userId: UserId, topicId: TopicId): LoadedVoiceDraft =
      dbRunner.read {
        database.topicSelectQueries
            .getMessageVoiceDraft(topicId = topicId, userId = userId)
            .executeAsOneOrNull()
            ?.draft_voice_content
            .toLoadedVoiceDraft()
      }

  override suspend fun setMessageDraftQuotedMessageId(
      userId: UserId,
      topicId: TopicId,
      quotedMessageId: MessageId?,
  ): Boolean = dbRunner.write {
    database.topicUpdateQueries
        .updateTopicMessageDraftQuotedMessageId(
            quotedMessageId,
            topicId = topicId,
            triggerUserId = userId,
        )
        .value > 0L
  }

  override suspend fun setMessageDraftVoiceContent(
      userId: UserId,
      topicId: TopicId,
      draft: VoiceDraft?,
  ): Boolean = dbRunner.write {
    database.topicUpdateQueries
        .updateTopicMessageDraftVoice(
            draft?.toVoiceDraftJson(),
            topicId = topicId,
            triggerUserId = userId,
        )
        .value > 0L
  }

  override suspend fun setMessageDraftTextContent(
      userId: UserId,
      topicId: TopicId,
      draft: String?,
  ): Boolean = dbRunner.write {
    database.topicUpdateQueries
        .updateTopicMessageDraftText(
            newText = draft,
            topicId = topicId,
            triggerUserId = userId,
        )
        .value > 0L
  }

  override fun syncUpdateTopicLastReadMessageId(
      userId: UserId,
      topicId: TopicId,
      messageId: MessageId,
  ): Boolean =
      database.topicUpdateQueries
          .updateTopicLastReadMessageId(
              lastReadMessageId = messageId,
              topicId = topicId,
              triggerUserId = userId,
          )
          .value > 0L

  override suspend fun markTopicAsRead(userId: UserId, topicId: TopicId): Boolean = dbRunner.write {
    database.topicUpdateQueries
        .markTopicAsRead(
            topicId = topicId,
            userId = userId,
        )
        .value > 0L
  }

  private fun TopicEntity.toDomain() =
      Topic(
          id = id,
          name = name,
          avatarModel = avatar_model,
          description = description,
          creatorId = creator_id,
          createdAt = Instant.fromEpochMilliseconds(created_at),
          archived = archived,
      )

  private fun TopicPreferenceEntity.toDomain() =
      TopicPreference(
          topicId = topic_id,
          userId = user_id,
          isPinned = pinned,
          background = background,
      )

  private fun HomeTopicEntity.toDomain(userId: UserId): HomeTopic {
    val lastMessagePreview =
        if (last_message_type != null && last_message_sender_id != null) {
          MessagePreview(
              type = last_message_type,
              text = last_message_text,
              senderId = last_message_sender_id,
              senderName = last_message_sender_name,
          )
        } else {
          null
        }
    val messageDraft =
        buildMessageDraftPreview(
            quotedMessageId = draft_quoted_message_id,
            text = draft_text_content,
            voiceDraftJson = draft_voice_content,
        )
    return HomeTopic(
        id = id,
        name = name,
        avatarModel = avatar_model,
        description = description,
        isPinned = pinned == 1L,
        hasUnread = has_unread == 1L,
        messageUpdatedAt = Instant.fromEpochMilliseconds(topic_message_update_at),
        lastMessagePreview = lastMessagePreview,
        draft = messageDraft,
    )
  }

  private fun buildMessageBasicDraft(
      quotedMessageId: MessageId?,
      text: String?,
  ): MessageBasicDraft? {
    return if (text.isNullOrEmpty() && quotedMessageId == null) {
      null
    } else {
      MessageBasicDraft(
          inputMode = null,
          quotedMessageId = quotedMessageId,
          text = text,
      )
    }
  }

  private fun buildMessageDraftPreview(
      quotedMessageId: MessageId?,
      text: String?,
      voiceDraftJson: VoiceDraftJson?,
  ): MessageDraftPreview? {
    return if (text.isNullOrEmpty() && quotedMessageId == null && voiceDraftJson == null) {
      null
    } else {
      MessageDraftPreview(
          quotedMessageId = quotedMessageId,
          text = text,
          hasVoice = voiceDraftJson != null,
      )
    }
  }
}
