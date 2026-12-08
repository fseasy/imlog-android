package top.fseasy.imlog.data.media.metaresolver

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.util.EnumMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Using [android.content.ContentResolver] to resolve metadata of content uri!
 *
 * Only suits for content Uri.
 */
internal object ContentResolverMetadataQuerier {

  /**
   * 批量通过 [android.content.ContentResolver.query] 查询多个字段；吞掉所有非取消异常并将缺失字段保留为 `null`。
   *
   * **NOT main-thread safe**: 调用方需确保运行在 IO 线程。
   *
   * @param uri content uri, like `content://`, don't support `file://` type.
   * @throws CancellationException 协程被取消时原样抛出。
   */
  fun syncQueryMultipleFieldsOrNull(
      context: Context,
      uri: Uri,
      fields: Set<MetaDataField>,
  ): MetadataResult {
    if (fields.isEmpty()) {
      return MetadataResult(EnumMap(MetaDataField::class.java))
    }

    val targetFields = fields.mapNotNull { field ->
      queryFieldConfigMap[field]?.let { config -> field to config }
    }
    if (targetFields.isEmpty()) {
      return MetadataResult(EnumMap(MetaDataField::class.java))
    }

    val projection = targetFields.map { it.second.column }.distinct().toTypedArray()
    val resultMap = EnumMap<MetaDataField, Any>(MetaDataField::class.java)

    try {
      context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
          for ((field, config) in targetFields) {
            val index = cursor.getColumnIndex(config.column)
            if (index != -1 && !cursor.isNull(index)) {
              config.read(cursor, index)?.let { value -> resultMap[field] = value }
            }
          }
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.i(e, "Failed to query metadata by contentResolver for uri: $uri")
    }

    return MetadataResult(resultMap)
  }

  enum class MetaDataField {
    DISPLAY_NAME,
    FILE_SIZE,
    MIME_TYPE,
    DURATION,
    WIDTH,
    HEIGHT,
  }

  class MetadataResult(private val data: EnumMap<MetaDataField, Any>) {
    val displayName: String?
      get() = getString(MetaDataField.DISPLAY_NAME)

    val fileSize: Long?
      get() = getLong(MetaDataField.FILE_SIZE)

    val mimeType: String?
      get() = getString(MetaDataField.MIME_TYPE)

    // MediaStore DURATION 单位为毫秒
    val duration: Duration?
      get() = getLong(MetaDataField.DURATION)?.milliseconds

    val width: Int?
      get() = getInt(MetaDataField.WIDTH)

    val height: Int?
      get() = getInt(MetaDataField.HEIGHT)

    private fun getString(field: MetaDataField): String? = data[field] as? String

    private fun getLong(field: MetaDataField): Long? = data[field] as? Long

    private fun getInt(field: MetaDataField): Int? = data[field] as? Int
  }

  private class QueryFieldConfig(
      val column: String,
      val read: (Cursor, Int) -> Any?,
  )

  private val queryFieldConfigMap =
      EnumMap<MetaDataField, QueryFieldConfig>(MetaDataField::class.java).apply {
        put(
            MetaDataField.DISPLAY_NAME,
            QueryFieldConfig(OpenableColumns.DISPLAY_NAME) { c, i -> c.getString(i) },
        )
        put(
            MetaDataField.FILE_SIZE,
            QueryFieldConfig(OpenableColumns.SIZE) { c, i -> c.getLong(i) },
        )
        put(
            MetaDataField.MIME_TYPE,
            QueryFieldConfig(MediaStore.MediaColumns.MIME_TYPE) { c, i -> c.getString(i) },
        )
        put(
            MetaDataField.DURATION,
            QueryFieldConfig(MediaStore.MediaColumns.DURATION) { c, i -> c.getLong(i) },
        )
        put(
            MetaDataField.WIDTH,
            QueryFieldConfig(MediaStore.MediaColumns.WIDTH) { c, i -> c.getInt(i) },
        )
        put(
            MetaDataField.HEIGHT,
            QueryFieldConfig(MediaStore.MediaColumns.HEIGHT) { c, i -> c.getInt(i) },
        )
      }
}

internal typealias MetaDataField = ContentResolverMetadataQuerier.MetaDataField

/**
 * 当 `DISPLAY_NAME` 查询失败时的兜底策略：取 [Uri.getLastPathSegment]（该属性在 Android 中已自动解码， 不可再次调用
 * `Uri.decode`，否则文件名含 `%` 时会抛出异常）。
 */
internal fun getDisplayNameFallbackBySubstring(uri: Uri): String? =
    uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)

internal fun syncGetFileSizeFallback(context: Context, uri: Uri): Long =
    try {
      context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
        afd.length.takeIf { it >= 0L } ?: 0L
      } ?: 0L
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.i(e, "Failed to get file size of [$uri]")
      0L
    }

/** 若为空，则尝试从 Uri 里提取出 display name */
internal fun ContentResolverMetadataQuerier.MetadataResult.getDisplayNameOrExecuteFallback(
    uri: Uri): String? = this.displayName ?: getDisplayNameFallbackBySubstring(uri)

/** NOTE: may open file stream! */
internal suspend fun ContentResolverMetadataQuerier.MetadataResult.getFileSizeOrExecuteFallback(
    context: Context,
    uri: Uri,
): Long = this.fileSize ?: withContext(Dispatchers.IO) { syncGetFileSizeFallback(context, uri) }

/** NOTE: may open file stream! */
internal suspend fun ContentResolverMetadataQuerier.MetadataResult.getMimeTypeOrExecuteFallback(
    context: Context,
    uri: Uri,
    default: String,
): String = this.mimeType ?: MimeTypeUtils.getMimeTypeOrNull(context, uri) ?: default
