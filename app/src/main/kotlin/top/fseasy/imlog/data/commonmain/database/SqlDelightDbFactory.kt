package top.fseasy.imlog.data.commonmain.database

import app.cash.sqldelight.db.SqlDriver
import top.fseasy.imlog.sqldelight.SqlDelightDb
import top.fseasy.imlog.sqldelight.Message_asr_transcripts.Adapter as TranscriptAdapter
import top.fseasy.imlog.sqldelight.Message_attachment_processing_task_states.Adapter as AttachmentProcessingTaskStatesAdapter
import top.fseasy.imlog.sqldelight.Messages.Adapter as MessageAdapter
import top.fseasy.imlog.sqldelight.Topic_members.Adapter as TopicMembersAdapter
import top.fseasy.imlog.sqldelight.Topic_message_state.Adapter as TopicMessageStateAdapter
import top.fseasy.imlog.sqldelight.Topic_preference.Adapter as TopicPreferenceAdapter
import top.fseasy.imlog.sqldelight.Topics.Adapter as TopicsAdapter
import top.fseasy.imlog.sqldelight.User_init_data.Adapter as UserInitDataAdapter
import top.fseasy.imlog.sqldelight.User_preference.Adapter as UserPreferenceAdapter
import top.fseasy.imlog.sqldelight.Users.Adapter as UsersAdapter

object SqlDelightDbFactory {
  fun create(driver: SqlDriver): SqlDelightDb =
      SqlDelightDb(
          driver = driver,
          message_asr_transcriptsAdapter =
              TranscriptAdapter(
                  message_idAdapter = messageIdAdapter,
                  updated_atAdapter = instantAdapter,
              ),
          messagesAdapter =
              MessageAdapter(
                  idAdapter = messageIdAdapter,
                  topic_idAdapter = topicIdAdapter,
                  sender_idAdapter = userIdAdapter,
                  typeAdapter = messageTypeAdapter,
                  quoted_message_idAdapter = messageIdAdapter,
                  widthAdapter = intAdapter,
                  heightAdapter = intAdapter,
                  waveformAdapter = WaveformAdapter,
                  created_atAdapter = instantAdapter,
                  durationAdapter = durationAdapter,
                  attributes_updated_atAdapter = instantAdapter,
                  file_pathAdapter = AppManagedSharedPathColumnAdapter,
                  thumbnail_pathAdapter = AppManagedInternalPathColumnAdapter,
              ),
          topic_message_stateAdapter =
              TopicMessageStateAdapter(
                  topic_idAdapter = topicIdAdapter,
                  user_idAdapter = userIdAdapter,
                  last_read_message_idAdapter = messageIdAdapter,
                  draft_quoted_message_idAdapter = messageIdAdapter,
                  draft_voice_contentAdapter = VoiceDraftJsonAdapter,
              ),
          topic_membersAdapter =
              TopicMembersAdapter(
                  topic_idAdapter = topicIdAdapter,
                  user_idAdapter = userIdAdapter,
                  roleAdapter = topicMemberRoleAdapter,
              ),
          topic_preferenceAdapter =
              TopicPreferenceAdapter(
                  topic_idAdapter = topicIdAdapter,
                  user_idAdapter = userIdAdapter,
              ),
          topicsAdapter =
              TopicsAdapter(
                  idAdapter = topicIdAdapter,
                  creator_idAdapter = userIdAdapter,
                  avatar_modelAdapter = topicAvatarModelAdapter,
              ),
          user_init_dataAdapter =
              UserInitDataAdapter(
                  user_idAdapter = userIdAdapter,
                  data_migration_versionAdapter = intAdapter,
              ),
          message_attachment_processing_task_statesAdapter =
              AttachmentProcessingTaskStatesAdapter(
                  message_idAdapter = messageIdAdapter,
                  external_picked_uri_strAdapter = uriStrAdapter,
                  internal_cached_file_pathAdapter = AppManagedInternalPathColumnAdapter,
                  task_start_timeAdapter = instantAdapter,
                  error_stageAdapter = attachmentProcessingStageAdapter,
              ),
          user_preferenceAdapter = UserPreferenceAdapter(user_idAdapter = userIdAdapter),
          usersAdapter =
              UsersAdapter(
                  idAdapter = userIdAdapter,
                  avatar_modelAdapter = userAvatarModelAdapter,
                  last_signin_atAdapter = instantAdapter,
                  created_atAdapter = instantAdapter,
                  attributes_updated_atAdapter = instantAdapter,
              ),
      )
}
