package top.fseasy.imlog.data.storage.metaresolver

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.domain.model.message.AttachmentMetadataSnapshot

/**
 * 通过 [android.content.ContentResolver.query] 查询 `content://` URI 的索引属性（不开文件流）。
 *
 * main-thread safe
 */
internal object ContentResolverMetadataQuerier {

  /**
   * 不打开文件流，仅查询 displayName
   *
   * @throws CancellationException
   */
  suspend fun queryDisplayNameOrNull(context: Context, uri: Uri): String? =
      withContext(Dispatchers.IO) {
        syncQueryWithProjectionOrNull(context, uri, DISPLAY_NAME_PROJECTION) { cursor ->
          readDisplayNameOrNull(cursor, uri)
        } ?: getDisplayNameFallbackBySubstring(uri)
      }

  /**
   * 不打开文件流, 查询 [AttachmentMetadataSnapshot] 需要的字段。
   *
   * @throws CancellationException
   */
  suspend fun queryIndex(
      context: Context,
      uri: Uri,
  ): AttachmentMetadataSnapshot =
      withContext(Dispatchers.IO) {
        // 1. 先尝试完整媒体索引列（含宽高、时长、旋转角）
        val fullResult =
            syncQueryWithProjectionOrNull(context, uri, FULL_INDEX_PROJECTION) { cursor ->
              val rawWidth = cursor.getIntOrNull(MediaStore.MediaColumns.WIDTH)?.takeIf { it > 0 }
              val rawHeight = cursor.getIntOrNull(MediaStore.MediaColumns.HEIGHT)?.takeIf { it > 0 }
              val orientation = cursor.getIntOrNull(MediaStore.MediaColumns.ORIENTATION) ?: 0
              val isRotated = orientation == 90 || orientation == 270

              AttachmentMetadataSnapshot(
                  displayName = readDisplayNameOrNull(cursor, uri = uri),
                  fileSize = cursor.getLongOrNull(OpenableColumns.SIZE)?.takeIf { it >= 0L },
                  mimeType =
                      cursor
                          .getStringOrNull(MediaStore.MediaColumns.MIME_TYPE)
                          ?.takeIf(String::isNotBlank),
                  duration =
                      cursor
                          .getLongOrNull(MediaStore.MediaColumns.DURATION)
                          ?.takeIf { it > 0L }
                          ?.milliseconds,
                  width = if (isRotated) rawHeight else rawWidth,
                  height = if (isRotated) rawWidth else rawHeight,
              )
            }
        if (fullResult != null) return@withContext fullResult

        // 2. 若 Provider 拒绝媒体扩展列（如部分 FileProvider），降级只查通用 OpenableColumns
        val basicResult =
            syncQueryWithProjectionOrNull(context, uri, BASIC_INDEX_PROJECTION) { cursor ->
              AttachmentMetadataSnapshot(
                  displayName = readDisplayNameOrNull(cursor, uri = uri),
                  fileSize = cursor.getLongOrNull(OpenableColumns.SIZE)?.takeIf { it >= 0L },
              )
            }
        if (basicResult != null) return@withContext basicResult

        // 3. 查询完全失败时仅保留 URI 末段文件名兜底
        AttachmentMetadataSnapshot(
            displayName = getDisplayNameFallbackBySubstring(uri),
        )
      }

  private val FULL_INDEX_PROJECTION =
      arrayOf(
          OpenableColumns.DISPLAY_NAME,
          OpenableColumns.SIZE,
          MediaStore.MediaColumns.MIME_TYPE,
          MediaStore.MediaColumns.DURATION,
          MediaStore.MediaColumns.WIDTH,
          MediaStore.MediaColumns.HEIGHT,
          MediaStore.MediaColumns.ORIENTATION,
      )

  private val BASIC_INDEX_PROJECTION =
      arrayOf(
          OpenableColumns.DISPLAY_NAME,
          OpenableColumns.SIZE,
      )

  private val DISPLAY_NAME_PROJECTION = arrayOf(OpenableColumns.DISPLAY_NAME)

  private inline fun <T> syncQueryWithProjectionOrNull(
      context: Context,
      uri: Uri,
      projection: Array<String>,
      readRow: (Cursor) -> T,
  ): T? {
    return try {
      context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) readRow(cursor) else null
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      KermitLoggers.storage.i(e) {
        "Failed to query metadata (${projection.size} cols) for uri: $uri"
      }
      null
    }
  }

  private fun readDisplayNameOrNull(cursor: Cursor, uri: Uri): String? =
      cursor.getStringOrNull(OpenableColumns.DISPLAY_NAME)?.takeIf(String::isNotBlank)
          ?: getDisplayNameFallbackBySubstring(uri)

  private fun Cursor.getStringOrNull(column: String): String? {
    val idx = getColumnIndex(column)
    return if (idx != -1 && !isNull(idx)) getString(idx) else null
  }

  private fun Cursor.getIntOrNull(column: String): Int? {
    val idx = getColumnIndex(column)
    return if (idx != -1 && !isNull(idx)) getInt(idx) else null
  }

  private fun Cursor.getLongOrNull(column: String): Long? {
    val idx = getColumnIndex(column)
    return if (idx != -1 && !isNull(idx)) getLong(idx) else null
  }

  /** 取 [Uri.getLastPathSegment] 兜底（Android 中该属性已自动解码，不可再次调用 `Uri.decode`）。 */
  private fun getDisplayNameFallbackBySubstring(uri: Uri): String? =
      uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
}
