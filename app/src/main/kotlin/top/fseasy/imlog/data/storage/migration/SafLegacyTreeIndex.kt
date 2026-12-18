package top.fseasy.imlog.data.storage.migration

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import top.fseasy.imlog.data.storage.saf.SafDocumentQueries

internal class SafLegacyTreeIndex(
    private val resolver: ContentResolver,
    rootUri: Uri,
) {

  data class SafFileMatch(
      val child: SafMigrationFileOps.SafChildDoc,
      val parentDirUri: Uri,
  )

  private val delegate =
      LegacyTreeIndex(
          rootDirId = SafDocumentQueries.toQueryableDocumentUri(rootUri),
          listChildren = ::querySafChildren,
      )

  fun findMatchingDirsAtRoot(dirName: String): List<Uri> = delegate.findMatchingDirsAtRoot(dirName)

  fun <T> matchGroup(
      oldParentSegments: List<String>,
      rows: List<T>,
      filenameOf: (T) -> String,
  ): Map<T, SafFileMatch> =
      delegate.matchGroup(oldParentSegments, rows, filenameOf).mapValues { (_, match) ->
        SafFileMatch(
            child =
                SafMigrationFileOps.SafChildDoc(
                    uri = match.file.id,
                    displayName = match.file.name,
                    mimeType = match.file.mimeType,
                ),
            parentDirUri = match.parentDirId,
        )
      }

  private fun querySafChildren(dirUri: Uri): List<TreeEntry<Uri>> {
    val entries = mutableListOf<TreeEntry<Uri>>()
    val childrenUri =
        DocumentsContract.buildChildDocumentsUriUsingTree(
            dirUri,
            DocumentsContract.getDocumentId(dirUri),
        )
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
            val childUri = DocumentsContract.buildDocumentUriUsingTree(dirUri, docId)
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
              entries.add(TreeEntry.Dir(id = childUri, name = name))
            } else {
              entries.add(TreeEntry.File(id = childUri, name = name, mimeType = mime))
            }
          }
        }
    return entries
  }
}
