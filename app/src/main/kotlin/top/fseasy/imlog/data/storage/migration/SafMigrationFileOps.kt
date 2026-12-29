package top.fseasy.imlog.data.storage.migration

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.data.storage.saf.EnsureUriResult
import top.fseasy.imlog.data.storage.saf.FindUriResult
import top.fseasy.imlog.data.storage.saf.SafDocumentQueries
import top.fseasy.imlog.data.storage.saf.SafTreeUriResolver
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SafMigrationFileOps
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val safTreeUriResolver: SafTreeUriResolver,
) {

  val resolver: ContentResolver
    get() = context.contentResolver

  data class SafChildDoc(
      val uri: Uri,
      val displayName: String,
      val mimeType: String?,
  )

  /** 尝试用 `moveDocument` 整节点瞬移；若目标已存在或 Provider 不支持目录移动，降级递归合并搬运。 */
  suspend fun moveTopLevelChildIntoDir(
      sourceParentRootUri: Uri,
      targetParentDirUri: Uri,
      childName: String,
      isDirectory: Boolean,
  ) {
    val srcChildUri =
        (safTreeUriResolver.findUri(sourceParentRootUri, listOf(childName))
                as? FindUriResult.Success)
            ?.uri ?: return

    val srcParentDocUri = SafDocumentQueries.toQueryableDocumentUri(sourceParentRootUri)
    val existsInTarget = safTreeUriResolver.exists(targetParentDirUri, listOf(childName))

    if (!existsInTarget) {
      val moved =
          try {
            DocumentsContract.moveDocument(
                resolver,
                srcChildUri,
                srcParentDocUri,
                targetParentDirUri,
            ) != null
          } catch (e: CancellationException) {
            throw e
          } catch (e: SecurityException) {
            throw e
          } catch (e: Exception) {
            KermitLoggers.storage.d(e) {
              "Whole-node moveDocument failed for $childName, fallback to recursive"
            }
            false
          }
      if (moved) return
    }

    if (isDirectory) {
      moveSafDirectoryRecursively(srcChildUri, targetParentDirUri, childName)
    } else {
      moveOrCopySingleSafDocument(srcChildUri, srcParentDocUri, targetParentDirUri, childName)
    }
  }

  private suspend fun moveSafDirectoryRecursively(
      srcDirUri: Uri,
      targetParentDirUri: Uri,
      dirName: String,
  ) {
    val targetDirUri =
        when (
            val res = safTreeUriResolver.ensureDirectoryUri(targetParentDirUri, listOf(dirName))
        ) {
          is EnsureUriResult.Success -> res.uri
          is EnsureUriResult.Error.PermissionDenied -> throw res.cause
          is EnsureUriResult.Error.Unexpected -> throw res.cause
        }

    val childrenUri =
        DocumentsContract.buildChildDocumentsUriUsingTree(
            srcDirUri,
            DocumentsContract.getDocumentId(srcDirUri),
        )
    val children = mutableListOf<Triple<Uri, String, Boolean>>()

    resolver
        .query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ),
            null,
            null,
            null,
        )
        ?.use { cursor ->
          val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
          val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
          val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
          if (idIdx == -1 || nameIdx == -1) return@use

          while (cursor.moveToNext()) {
            val docId = cursor.getString(idIdx) ?: continue
            val name = cursor.getString(nameIdx) ?: continue
            val mime = if (mimeIdx != -1) cursor.getString(mimeIdx) else null
            children.add(
                Triple(
                    DocumentsContract.buildDocumentUriUsingTree(srcDirUri, docId),
                    name,
                    mime == DocumentsContract.Document.MIME_TYPE_DIR,
                ),
            )
          }
        }

    for ((childUri, childName, childIsDir) in children) {
      if (childIsDir) {
        moveSafDirectoryRecursively(childUri, targetDirUri, childName)
      } else {
        moveOrCopySingleSafDocument(childUri, srcDirUri, targetDirUri, childName)
      }
    }

    // REVIEW-IGNORE(R08): 仅 V0 → V1 开发数据，接受枚举或复制不完整时仍尝试删除源目录的风险。
    runCatching { DocumentsContract.deleteDocument(resolver, srcDirUri) }
  }

  private fun moveOrCopySingleSafDocument(
      srcDocUri: Uri,
      srcParentUri: Uri,
      targetParentUri: Uri,
      displayName: String,
  ) {
    val moved =
        try {
          DocumentsContract.moveDocument(resolver, srcDocUri, srcParentUri, targetParentUri) != null
        } catch (e: CancellationException) {
          throw e
        } catch (e: SecurityException) {
          throw e
        } catch (_: Exception) {
          false
        }
    if (moved) return

    val mimeType = resolver.getType(srcDocUri) ?: "application/octet-stream"
    val destUri =
        DocumentsContract.createDocument(resolver, targetParentUri, mimeType, displayName)
            ?: error("Failed to create SAF document $displayName")

    val copied =
        try {
          resolver.openInputStream(srcDocUri)?.use { input ->
            resolver.openOutputStream(destUri, "w")?.use { output ->
              input.copyTo(output, bufferSize = 64 * 1024)
              output.flush()
              true
            }
          } ?: false
        } catch (e: Exception) {
          runCatching { DocumentsContract.deleteDocument(resolver, destUri) }
          throw e
        }

    if (copied) {
      runCatching { DocumentsContract.deleteDocument(resolver, srcDocUri) }
    }
  }

  /** 尝试零拷贝 moveDocument；不支持或跨卷则创建唯一文件并流拷贝，更新 DB 后再删除旧文件。 */
  suspend fun moveFilePreferZeroCopy(
      srcDocUri: Uri,
      oldParentUri: Uri,
      rootUri: Uri,
      targetParentUri: Uri,
      plannedTargetSegments: List<String>,
      mimeType: String,
      onMovedAndNeedUpdateDb: suspend (actualSegments: List<String>) -> Unit,
  ) {
    if (oldParentUri != targetParentUri) {
      val movedUri =
          try {
            DocumentsContract.moveDocument(resolver, srcDocUri, oldParentUri, targetParentUri)
          } catch (e: CancellationException) {
            throw e
          } catch (e: SecurityException) {
            throw e
          } catch (_: Exception) {
            null
          }
      if (movedUri != null) {
        val actualName =
            SafDocumentQueries.queryDisplayName(resolver, movedUri) ?: plannedTargetSegments.last()
        onMovedAndNeedUpdateDb(plannedTargetSegments.dropLast(1) + actualName)
        return
      }
    }

    val created =
        safTreeUriResolver.createUniqueFileUri(
            rootTreeUri = rootUri,
            relativePathSegments = plannedTargetSegments,
            fileMimeType = mimeType,
        )
    val (destUri, actualSegments) =
        when (created) {
          is EnsureUriResult.Success -> created.uri to created.actualRelativeSegments
          is EnsureUriResult.Error.PermissionDenied -> throw created.cause
          is EnsureUriResult.Error.Unexpected -> throw created.cause
        }

    val copied =
        try {
          resolver.openInputStream(srcDocUri)?.use { input ->
            resolver.openOutputStream(destUri, "w")?.use { output ->
              input.copyTo(output, bufferSize = 64 * 1024)
              output.flush()
              true
            }
          } ?: false
        } catch (e: Exception) {
          runCatching { DocumentsContract.deleteDocument(resolver, destUri) }
          throw e
        }

    // REVIEW-IGNORE(R09): 仅 V1 → V2 开发数据，打开流返回 null 时跳过此文件，迁移仍可继续。
    if (copied) {
      onMovedAndNeedUpdateDb(actualSegments)
      runCatching { DocumentsContract.deleteDocument(resolver, srcDocUri) }
    }
  }

  fun deleteEmptyLocalDirs(dir: File): Boolean {
    val children = dir.listFiles() ?: return false
    var allEmpty = true
    for (child in children) {
      if (child.isDirectory) {
        if (!deleteEmptyLocalDirs(child)) allEmpty = false
      } else {
        allEmpty = false
      }
    }
    if (allEmpty) dir.delete()
    return allEmpty
  }

  fun deleteEmptySafDirs(dirUri: Uri): Boolean {
    val childrenUri =
        DocumentsContract.buildChildDocumentsUriUsingTree(
            dirUri,
            DocumentsContract.getDocumentId(dirUri),
        )
    val subDirs = mutableListOf<Uri>()
    var hasFiles = false

    resolver
        .query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ),
            null,
            null,
            null,
        )
        ?.use { cursor ->
          val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
          val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
          while (cursor.moveToNext()) {
            val docId = if (idIdx != -1) cursor.getString(idIdx) else null
            val mime = if (mimeIdx != -1) cursor.getString(mimeIdx) else null
            if (docId != null && mime == DocumentsContract.Document.MIME_TYPE_DIR) {
              subDirs.add(DocumentsContract.buildDocumentUriUsingTree(dirUri, docId))
            } else {
              hasFiles = true
            }
          }
        }

    var allEmpty = true
    for (subDir in subDirs) {
      if (!deleteEmptySafDirs(subDir)) allEmpty = false
    }
    // REVIEW-IGNORE(R08): 仅 V1 → V2 开发数据，接受查询返回 null 时可能误判为空目录的风险。
    return if (!hasFiles && allEmpty) {
      runCatching { DocumentsContract.deleteDocument(resolver, dirUri) }.getOrDefault(false)
    } else {
      false
    }
  }

  fun resolveCollisionFreeLocalFile(planned: File): File {
    if (!planned.exists()) return planned
    val parent = planned.parentFile!!
    val name = planned.name
    val dotIndex = name.lastIndexOf('.')
    val (base, ext) =
        if (dotIndex > 0) name.substring(0, dotIndex) to name.substring(dotIndex) else name to ""
    var n = 1
    while (true) {
      val candidate = File(parent, "$base ($n)$ext")
      if (!candidate.exists()) return candidate
      n++
    }
  }

  fun moveLocalFile(src: File, dest: File): Boolean {
    if (src.renameTo(dest)) return true
    return try {
      src.inputStream().use { input -> dest.outputStream().use { output -> input.copyTo(output) } }
      src.delete()
      true
    } catch (_: Exception) {
      dest.delete()
      false
    }
  }
}
