package top.fseasy.imlog.data.commonmain.database.migration

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.data.commonmain.mapper.AppManagedPathCodec
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.InternalStorageRootSource

/**
 * 对应 2.sqm -> 3.sqm 之间的历史数据迁移（DB 版本处于 v3 时执行）。 本文件内冻结了 v1/v2 时期的旧路径规则，与主业务 StoragePathPolicy 彻底隔离。
 */
internal object AfterVersion2Migration {

  fun migrate(driver: SqlDriver) {
    KermitLoggers.database.i { "run AfterVersion2Migration" }
    val ownerUserId =
        querySingleLocalUserId(driver)
            ?: run {
              KermitLoggers.database.w {
                "haven't found local user id when AfterVersion2Migration. Give up"
              }
              return
            }
    migrateMessages(driver = driver, ownerUserId = ownerUserId)
  }

  private fun querySingleLocalUserId(driver: SqlDriver): String? =
      driver
          .executeQuery(
              identifier = null,
              sql = "SELECT user_id FROM user_init_data LIMIT 1",
              parameters = 0,
              mapper = { cursor ->
                QueryResult.Value(
                    if (cursor.next().value) cursor.getString(0) else null,
                )
              },
          )
          .value

  private fun migrateMessages(driver: SqlDriver, ownerUserId: String) {
    val rows =
        driver
            .executeQuery(
                identifier = null,
                sql =
                    """
                    SELECT id, topic_id, created_at, raw_filename, thumbnail_filename
                    FROM messages
                    WHERE (raw_filename IS NOT NULL AND raw_filename != '')
                       OR (thumbnail_filename IS NOT NULL AND thumbnail_filename != '')
                    """
                        .trimIndent(),
                parameters = 0,
                mapper = { cursor ->
                  QueryResult.Value(
                      buildList {
                        while (cursor.next().value) {
                          add(
                              LegacyMessageRow(
                                  id = cursor.getString(0)!!,
                                  topicId = cursor.getString(1)!!,
                                  createdAt = Instant.fromEpochMilliseconds(cursor.getLong(2)!!),
                                  rawFilename = cursor.getString(3),
                                  thumbnailFilename = cursor.getString(4),
                              ),
                          )
                        }
                      },
                  )
                },
            )
            .value

    for ((id, topicId, createdAt, rawFilename, thumbnailFilename) in rows) {
      val filePathEncoded =
          rawFilename
              ?.takeIf { it.isNotEmpty() }
              ?.let { filename ->
                val model =
                    legacyBuildMessageRawFilePath(
                        userId = ownerUserId,
                        topicId = topicId,
                        timestamp = createdAt,
                        filename = filename,
                    )
                AppManagedPathCodec.encode(model)
              }

      val thumbnailPathEncoded =
          thumbnailFilename
              ?.takeIf { it.isNotEmpty() }
              ?.let { filename ->
                val model =
                    legacyBuildMessageThumbnailPath(
                        userId = ownerUserId,
                        topicId = topicId,
                        timestamp = createdAt,
                        filename = filename,
                    )
                AppManagedPathCodec.encode(model)
              }

      driver.execute(
          identifier = null,
          sql = "UPDATE messages SET file_path = ?, thumbnail_path = ? WHERE id = ?",
          parameters = 3,
      ) {
        bindString(0, filePathEncoded)
        bindString(1, thumbnailPathEncoded)
        bindString(2, id)
      }
    }
  }

  // ==================== 冻结的 v1/v2 旧 StoragePathPolicy 规则 ====================

  private enum class LegacyResourceName(val value: String) {
    MessageFileRaw("message"),
    MessageThumbnail("thumbnail"),
  }

  private fun legacyBuildMessageRawFilePath(
      userId: String,
      topicId: String,
      timestamp: Instant,
      filename: String,
  ): AppManagedPathModel.Shared =
      AppManagedPathModel.Shared(
          fullRelativePath =
              legacyBuildMessageFileFullRelativePath(
                  userId = userId,
                  resourceName = LegacyResourceName.MessageFileRaw,
                  topicId = topicId,
                  timestamp = timestamp,
                  filename = filename,
              ),
      )

  private fun legacyBuildMessageThumbnailPath(
      userId: String,
      topicId: String,
      timestamp: Instant,
      filename: String,
  ): AppManagedPathModel.Internal =
      AppManagedPathModel.Internal(
          fullRelativePath =
              legacyBuildMessageFileFullRelativePath(
                  userId = userId,
                  resourceName = LegacyResourceName.MessageThumbnail,
                  topicId = topicId,
                  timestamp = timestamp,
                  filename = filename,
              ),
          root = InternalStorageRootSource.Persistent,
      )

  private fun legacyBuildMessageFileFullRelativePath(
      userId: String,
      resourceName: LegacyResourceName,
      topicId: String,
      timestamp: Instant,
      filename: String,
  ): List<String> =
      buildList(6) {
        add(userId)
        add(resourceName.value)
        add(topicId)
        addAll(legacyBuildDatePartitionHierarchy(timestamp))
        add(filename)
      }

  private fun legacyBuildDatePartitionHierarchy(timestamp: Instant): List<String> {
    val date = timestamp.toLocalDateTime(TimeZone.UTC).date

    val yearMonth = buildString {
      append(date.year)
      append('-')
      append(date.month.number.toString().padStart(2, '0'))
    }

    val dayRange =
        when (date.day) {
          in 1..10 -> "day01-10-utc"
          in 11..20 -> "day11-20-utc"
          else -> "day21-31-utc"
        }

    return listOf(yearMonth, dayRange)
  }

  private data class LegacyMessageRow(
      val id: String,
      val topicId: String,
      val createdAt: Instant,
      val rawFilename: String?,
      val thumbnailFilename: String?,
  )
}
