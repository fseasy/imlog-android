package top.fseasy.imlog.data.commonmain.database.migration

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import top.fseasy.imlog.data.commonmain.database.AppManagedInternalPathColumnAdapter
import top.fseasy.imlog.data.commonmain.database.AppManagedSharedPathColumnAdapter
import top.fseasy.imlog.data.commonmain.mapper.createAvatarAdapter
import top.fseasy.imlog.data.commonmain.migration.database.DatabaseMigrations
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.InternalStorageRootSource
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserPresetAvatar
import top.fseasy.imlog.sqldelight.SqlDelightDb
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class Migration2To4Test {

  @Test
  fun `migrate from v2 to v4 converts legacy filenames rescues root uri and marks migration`() {
    val v2SchemaFile = File("src/main/sqldelight/databases/2.db")
    require(v2SchemaFile.exists()) {
      "找不到 2.db，当前工作目录: ${File(".").absolutePath}"
    }

    val tempDbFile = Files.createTempFile("imlog_migration_test_", ".db").toFile()
    v2SchemaFile.copyTo(tempDbFile, overwrite = true)

    try {
      JdbcSqliteDriver("jdbc:sqlite:${tempDbFile.absolutePath}").use { driver ->
        val ts = Instant.parse("2026-07-05T12:34:56.789Z").toEpochMilliseconds()
        val legacyRootUri =
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments"
        seedV2TestData(driver, ts, legacyRootUri)

        SqlDelightDb.Schema.migrate(
            driver = driver,
            oldVersion = 2,
            newVersion = SqlDelightDb.Schema.version,
            *DatabaseMigrations.afterVersionCallbacks,
        )

        // 1. 校验 messages 迁移结果
        val msg1 = queryMigratedMessagePaths(driver, "m_media")
        assertEquals(
            AppManagedPathModel.Shared(
                listOf("user_1", "message", "topic_1", "2026-07", "day01-10-utc", "100%测试 图.jpg"),
            ),
            msg1.filePath,
        )
        assertEquals(
            AppManagedPathModel.Internal(
                listOf("user_1", "thumbnail", "topic_1", "2026-07", "day01-10-utc", "thumb.webp"),
                InternalStorageRootSource.Persistent,
            ),
            msg1.thumbnailPath,
        )

        val msgText = queryMigratedMessagePaths(driver, "m_text")
        assertNull(msgText.filePath)
        assertNull(msgText.thumbnailPath)

        // 2. 校验 shared_storage_root_uri 已抢救到 app_state
        val rescuedRootUri =
            driver
                .executeQuery(
                    identifier = null,
                    sql = "SELECT value FROM app_state WHERE key = 'shared_storage_root_uri'",
                    parameters = 0,
                    mapper = { cursor ->
                      QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null)
                    },
                )
                .value
        assertEquals(legacyRootUri, rescuedRootUri)

        // 3. 校验老用户 data_migration_version 被置为 0
        val migrationVersion =
            driver
                .executeQuery(
                    identifier = null,
                    sql =
                        "SELECT data_migration_version FROM user_init_data WHERE user_id = 'user_1'",
                    parameters = 0,
                    mapper = { cursor ->
                      QueryResult.Value(
                          if (cursor.next().value) cursor.getLong(0)?.toInt() else null,
                      )
                    },
                )
                .value
        assertEquals(0, migrationVersion)

        // 4. 校验 user_init_data 单行单例约束
        val userAvatar = sqlLiteral(defaultUserAvatarJson())
        driver.execute(
            null,
            """
                INSERT INTO users(
                    id, username, avatar_model, last_signin_at, created_at, attributes_updated_at
                ) VALUES (
                    'user_2', 'user_2', $userAvatar, $ts, $ts, $ts
                )
                """
                .trimIndent(),
            0,
        )

        val ex = assertFails {
          driver.execute(
              null,
              "INSERT INTO user_init_data(user_id, first_topic_created, data_migration_version, welcome_shown) VALUES ('user_2', 1, 0, 1)",
              0,
          )
        }
        assertTrue(
            ex.message.orEmpty().contains("singleton_guard", ignoreCase = true) ||
                ex.message.orEmpty().contains("UNIQUE", ignoreCase = true),
            "期望 user_init_data 单例约束失败，实际异常: ${ex.message}",
        )

        // 5. 校验外键完整性
        driver.execute(null, "PRAGMA foreign_keys = ON;", 0)
        val fkViolations =
            driver
                .executeQuery(
                    null,
                    "PRAGMA foreign_key_check;",
                    mapper = { cursor -> QueryResult.Value(cursor.next().value) },
                    parameters = 0,
                )
                .value
        assertEquals(false, fkViolations, "迁移后存在外键违规记录")
      }
    } finally {
      tempDbFile.delete()
    }
  }

  private data class MigratedPaths(
      val filePath: AppManagedPathModel.Shared?,
      val thumbnailPath: AppManagedPathModel.Internal?,
  )

  private fun queryMigratedMessagePaths(driver: JdbcSqliteDriver, id: String): MigratedPaths =
      driver
          .executeQuery(
              identifier = null,
              sql = "SELECT file_path, thumbnail_path FROM messages WHERE id = ?",
              parameters = 1,
              binders = { bindString(0, id) },
              mapper = { cursor ->
                if (!cursor.next().value) error("Message $id not found")
                val rawFile = cursor.getString(0)?.let(AppManagedSharedPathColumnAdapter::decode)
                val rawThumb = cursor.getString(1)?.let(AppManagedInternalPathColumnAdapter::decode)
                QueryResult.Value(MigratedPaths(rawFile, rawThumb))
              },
          )
          .value
}

private fun sqlLiteral(value: String): String = "'${value.replace("'", "''")}'"

private fun defaultUserAvatarJson(): String =
    createAvatarAdapter<UserPresetAvatar>().encode(AvatarModel.Preset.default())

private fun defaultTopicAvatarJson(): String =
    createAvatarAdapter<TopicPresetAvatar>().encode(AvatarModel.Preset.default())

private fun seedV2TestData(driver: JdbcSqliteDriver, ts: Long, rootUri: String) {
  val userAvatar = sqlLiteral(defaultUserAvatarJson())
  val topicAvatar = sqlLiteral(defaultTopicAvatarJson())

  driver.execute(
      null,
      """
      INSERT INTO users(
          id, username, avatar_model, last_signin_at, created_at, attributes_updated_at
      ) VALUES (
          'user_1', 'user_1', $userAvatar, $ts, $ts, $ts
      )
      """
          .trimIndent(),
      0,
  )

  // 注入 v2 user_preference 历史数据
  driver.execute(
      null,
      """
      INSERT INTO user_preference(user_id, shared_storage_root_uri, theme_mode)
      VALUES ('user_1', ${sqlLiteral(rootUri)}, 'system')
      """
          .trimIndent(),
      0,
  )

  driver.execute(
      null,
      """
      INSERT INTO topics(
          id, name, avatar_model, creator_id, created_at, attributes_updated_at
      ) VALUES (
          'topic_1', 'Topic 1', $topicAvatar, 'user_1', $ts, $ts
      )
      """
          .trimIndent(),
      0,
  )

  driver.execute(
      null,
      "INSERT INTO app_init_data(user_id, first_topic_created, storage_uri_selected, welcome_shown) VALUES ('user_1', 1, 1, 1)",
      0,
  )

  driver.execute(
      null,
      """
      INSERT INTO messages(
          id, topic_id, sender_id, type, created_at,
          raw_filename, thumbnail_filename, attributes_updated_at
      ) VALUES (
          'm_media', 'topic_1', 'user_1', 'Image', $ts,
          '100%测试 图.jpg', 'thumb.webp', $ts
      )
      """
          .trimIndent(),
      0,
  )

  driver.execute(
      null,
      """
      INSERT INTO messages(
          id, topic_id, sender_id, type, text, created_at, attributes_updated_at
      ) VALUES (
          'm_text', 'topic_1', 'user_1', 'Text', 'hello', $ts, $ts
      )
      """
          .trimIndent(),
      0,
  )
}
