package top.fseasy.imlog.data.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import top.fseasy.imlog.data.commonmain.database.AppManagedInternalPathColumnAdapter
import top.fseasy.imlog.data.commonmain.database.AppManagedSharedPathColumnAdapter
import top.fseasy.imlog.data.commonmain.database.durationAdapter
import top.fseasy.imlog.data.commonmain.database.instantAdapter
import top.fseasy.imlog.data.commonmain.database.intAdapter
import top.fseasy.imlog.data.commonmain.database.messageIdAdapter
import top.fseasy.imlog.data.commonmain.database.messageTypeAdapter
import top.fseasy.imlog.data.commonmain.database.topicAvatarModelAdapter
import top.fseasy.imlog.data.commonmain.database.topicIdAdapter
import top.fseasy.imlog.data.commonmain.database.topicMemberRoleAdapter
import top.fseasy.imlog.data.commonmain.database.uriStrAdapter
import top.fseasy.imlog.data.commonmain.database.userAvatarModelAdapter
import top.fseasy.imlog.data.commonmain.database.userIdAdapter
import top.fseasy.imlog.data.commonmain.database.voiceDraftEntityAdapter
import top.fseasy.imlog.data.commonmain.database.waveformAdapter
import top.fseasy.imlog.sqldelight.Message_attachment_processing_task_states.Adapter as AttachmentProcessingTaskStatesAdapter
import top.fseasy.imlog.sqldelight.Messages.Adapter as MessageAdapter
import top.fseasy.imlog.sqldelight.SqlDelightDb
import top.fseasy.imlog.sqldelight.Topic_members.Adapter as TopicMembersAdapter
import top.fseasy.imlog.sqldelight.Topic_message_state.Adapter as TopicMessageStateAdapter
import top.fseasy.imlog.sqldelight.Topic_preference.Adapter as TopicPreferenceAdapter
import top.fseasy.imlog.sqldelight.Topics.Adapter as TopicsAdapter
import top.fseasy.imlog.sqldelight.User_init_data.Adapter as UserInitDataAdapter
import top.fseasy.imlog.sqldelight.User_preference.Adapter as UserPreferenceAdapter
import top.fseasy.imlog.sqldelight.Users.Adapter as UsersAdapter

/** It will be provided as singleton by Hilt Singleton Binds. see `di.DatabseModel` */
fun createSqlDelightDb(context: Context): SqlDelightDb {
  val driver =
      AndroidSqliteDriver(
          schema = SqlDelightDb.Schema,
          context = context,
          name = "app.db",
          callback =
              object : AndroidSqliteDriver.Callback(SqlDelightDb.Schema) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                  super.onConfigure(db)
                  // 1. WAL 与 busy_timeout 属于连接/库配置，在 onConfigure 阶段开启（早于 onCreate/onUpgrade）
                  db.enableWriteAheadLogging()
                  // 2. 为什么用 db.query() 而不是 db.execSQL()
                  // 在 SQLite 中，PRAGMA busy_timeout = xxx 是有返回值的（会返回一行 xxx）。Android 上部分
                  // SupportSQLiteDatabase 实现（例如 SQLCipher、Requery 或某些包装驱动）对返回结果集的语句调用 execSQL()
                  // 会直接抛出 SQLiteException: Queries can be performed using SQLiteDatabase query or
                  // rawQuery methods only。
                  // 改用 db.query(...).use { it.moveToFirst() } 是全平台兼容的安全写法：
                  // - 必须调用 moveToFirst()：Android 的 Cursor 是惰性执行的，不移动游标就不会真正触发底层的 sqlite3_step[2]；
                  // -  .use 关闭：防止 CursorWindow 泄漏。
                  db.query("PRAGMA busy_timeout = 3000").use { cursor ->
                    cursor.moveToFirst()
                  }
                  // 可选：WAL 模式下搭配 synchronous = NORMAL 可明显提升写入吞吐（断电极端情况可能丢最近未 checkpoint 的几条，但不会坏库）
                  db.query("PRAGMA synchronous = NORMAL").use { it.moveToFirst() }
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                  super.onOpen(db)
                  // 2. 外键约束：保留在 onOpen 中可以避免迁移建表/删表时被外键约束拦截.
                  // 一定要在 open 时才开，不然可能触发级联删除……
                  db.setForeignKeyConstraintsEnabled(true)
                }
              },
      )
  return SqlDelightDb(
      driver = driver,
      messagesAdapter =
          MessageAdapter(
              idAdapter = messageIdAdapter,
              topic_idAdapter = topicIdAdapter,
              sender_idAdapter = userIdAdapter,
              typeAdapter = messageTypeAdapter,
              quoted_message_idAdapter = messageIdAdapter,
              widthAdapter = intAdapter,
              heightAdapter = intAdapter,
              waveformAdapter = waveformAdapter,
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
              draft_voice_contentAdapter = voiceDraftEntityAdapter,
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
      user_init_dataAdapter = UserInitDataAdapter(user_idAdapter = userIdAdapter),
      message_attachment_processing_task_statesAdapter =
          AttachmentProcessingTaskStatesAdapter(
              message_idAdapter = messageIdAdapter,
              external_picked_uristrAdapter = uriStrAdapter,
              internal_cached_filepathAdapter = AppManagedInternalPathColumnAdapter,
              task_tart_timeAdapter = instantAdapter,
          ),
      user_preferenceAdapter = UserPreferenceAdapter(user_idAdapter = userIdAdapter),
      usersAdapter =
          UsersAdapter(idAdapter = userIdAdapter, avatar_modelAdapter = userAvatarModelAdapter),
  )
}
