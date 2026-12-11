package top.fseasy.imlog.data.storage.metaresolver

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MediaDimension
import top.fseasy.imlog.domain.model.message.VideoStreamInfo
import top.fseasy.imlog.domain.repository.QueriedFileIndexMetadata

@Singleton
class FileMetadataResolver
@Inject
constructor(
    @ApplicationContext private val context: Context,
) {

  /**
   * 仅从本地索引查询轻量属性（严格不开流，不触发云端下载）。
   *
   * 对 `file://` 本地文件，可能会读取文件头获取 MIME Type。但不会去读取 dimension/duration 等字段，因为这里不知道其文件的具体类型
   */
  suspend fun queryIndexOnly(uri: Uri): QueriedFileIndexMetadata? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          if (!file.exists()) return@withContext null
          return@withContext QueriedFileIndexMetadata(
              displayName = file.name,
              fileSize = file.length(),
              mimeType = MimeTypeUtils.getMimeTypeOrNull(file),
          )
        }

        val resolverQueried = ContentResolverMetadataQuerier.queryIndex(context, uri)
        // contentResolver 里面用 query 查 mimetype 可能不准或者查不到，还可以通过 .getType 或者名字后缀映射来获取。
        val finalMimeType =
            MimeTypeUtils.getMimeTypeIndexOnlyOrNull(
                context = context,
                uri = uri,
                queriedMimeType = resolverQueried.mimeType,
                displayName = resolverQueried.displayName,
            )

        resolverQueried.copy(mimeType = finalMimeType)
      }

  suspend fun getDisplayNameOrNull(uri: Uri): String? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          return@withContext uri.path?.let { File(it).name.takeIf(String::isNotEmpty) }
        }
        ContentResolverMetadataQuerier.queryDisplayNameOrNull(context, uri)
      }

  /** NOTE: will open file to read header */
  suspend fun readImageDimensionOrNull(file: File): MediaDimension? =
      ImageUtil.readDimensionOrNull(file = file)

  /** NOTE: will open file to read header */
  suspend fun readImageDimensionOrNull(uri: Uri): MediaDimension? =
      ImageUtil.readDimensionOrNull(context, uri = uri)

  /** NOTE: will open file to read header */
  suspend fun readVideoStreamInfoOrNull(file: File): VideoStreamInfo? =
      VideoUtil.readDimensionOrNull(context, file)

  /** NOTE: will open file to read header */
  suspend fun readVideoStreamInfoOrNull(uri: Uri): VideoStreamInfo? =
      VideoUtil.readDimensionOrNull(context, uri = uri)

  private fun defaultDisplayNameProvider() = context.getString(R.string.term_unknown_filename)
}
