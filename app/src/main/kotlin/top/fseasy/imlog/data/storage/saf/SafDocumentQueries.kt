package top.fseasy.imlog.data.storage.saf

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import top.fseasy.imlog.common.KermitLoggers

internal sealed interface FindChildResult {
  data class Found(
    val uri: Uri,
    val isDirectory: Boolean?,
    val actualName: String,
  ) : FindChildResult

  data object NotFound : FindChildResult

  data class TypeConflict(
    val name: String,
    val existingIsDirectory: Boolean,
  ) : FindChildResult
}

/**
 * 纯无状态的 SAF [DocumentsContract] 底层查询封装，不持有缓存与锁。
 */
internal object SafDocumentQueries {

  /**
   * 仅当 uri 为只有 `tree/<treeId>` 两段的原始 Tree URI 时才转换为可 query 的 Document URI，
   * 避免将已带有 `/document/<childId>` 的子目录 URI 误还原成根目录 URI。
   */
  fun toQueryableDocumentUri(uri: Uri): Uri {
    val segments = uri.pathSegments
    val isRawTreeUri =
      uri.scheme == ContentResolver.SCHEME_CONTENT && segments.size == 2 && segments[0] == "tree"
    return if (isRawTreeUri) {
      DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
    } else {
      uri
    }
  }

  /**
   * 校验 SAF Document URI 是否存在且可访问。
   * 显式放行 [CancellationException] 与 [SecurityException]，确保权限失效不被静默吞掉。
   */
  fun checkAccessibleOrThrow(resolver: ContentResolver, uri: Uri): Boolean =
    try {
      val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      resolver.query(uri, projection, null, null, null)?.use { cursor ->
        cursor.count > 0
      } ?: false
    } catch (e: CancellationException) {
      throw e
    } catch (e: SecurityException) {
      throw e
    } catch (e: Exception) {
      KermitLoggers.storage.i(e) { "Validate SAF uri failed: $uri" }
      false
    }

  /**
   * 在 [parentUri] 下查找名为 [displayName] 的子节点。
   * 不在这里吞掉 query 异常，防止查询失败被误判为“不存在”而触发重复创建 xxx(1)。
   */
  fun findChild(
    resolver: ContentResolver,
    parentUri: Uri,
    displayName: String,
    expectDirectory: Boolean?,
  ): FindChildResult {
    val childrenUri =
      DocumentsContract.buildChildDocumentsUriUsingTree(
        parentUri,
        DocumentsContract.getDocumentId(parentUri),
      )

    val projection =
      arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
      )

    return resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
      val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

      if (idIndex == -1 || nameIndex == -1) return@use FindChildResult.NotFound

      var caseInsensitiveMatch: FindChildResult.Found? = null
      var typeConflict: FindChildResult.TypeConflict? = null

      while (cursor.moveToNext()) {
        val name = cursor.getString(nameIndex) ?: continue
        // 即使游标包含 COLUMN_MIME_TYPE 列，部分 Provider 对个别行仍可能返回 null；
        // 只有 mimeValue != null 时才判定类型，避免把未知 MIME 的目录误判为文件冲突跳过
        val mimeValue = if (mimeIndex != -1) cursor.getString(mimeIndex) else null
        val hasMime = mimeValue != null
        val isDir: Boolean? =
          if (hasMime) {
            mimeValue == DocumentsContract.Document.MIME_TYPE_DIR
          } else {
            expectDirectory
          }

        // 类型不匹配时记录潜在冲突并继续向后找（兼容极少数允许同名不同类型共存的云盘 Provider）
        if (expectDirectory != null && hasMime && isDir != expectDirectory) {
          if (typeConflict == null && name.equals(displayName, ignoreCase = true)) {
            typeConflict = FindChildResult.TypeConflict(name, existingIsDirectory = isDir == true)
          }
          continue
        }

        val docId = cursor.getString(idIndex) ?: continue
        if (name == displayName) {
          return@use FindChildResult.Found(
            uri = DocumentsContract.buildDocumentUriUsingTree(parentUri, docId),
            isDirectory = isDir,
            actualName = name,
          )
        }

        // 兼容 Android 共享存储大小写不敏感特性，记录首个忽略大小写匹配作为兜底
        if (caseInsensitiveMatch == null && name.equals(displayName, ignoreCase = true)) {
          caseInsensitiveMatch =
            FindChildResult.Found(
              uri = DocumentsContract.buildDocumentUriUsingTree(parentUri, docId),
              isDirectory = isDir,
              actualName = name,
            )
        }
      }

      caseInsensitiveMatch ?: typeConflict ?: FindChildResult.NotFound
    } ?: FindChildResult.NotFound
  }

  /**
   * 查询文档在 Provider 中实际的 DISPLAY_NAME；
   * 显式放行 [CancellationException] 与 [SecurityException]。
   */
  fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
    try {
      resolver
        .query(
          uri,
          arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
          null,
          null,
          null,
        )
        ?.use { cursor ->
          if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    } catch (e: CancellationException) {
      throw e
    } catch (e: SecurityException) {
      throw e
    } catch (e: Exception) {
      KermitLoggers.storage.w(e) { "Query SAF display name failed: $uri" }
      null
    }
}
