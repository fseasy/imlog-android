package top.fseasy.imlog.data.storage.migration

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import top.fseasy.imlog.data.storage.saf.SafDocumentQueries

/**
 * 迁移期专用的懒加载 SAF 目录树索引（迁移结束即释放）：
 * 1. 每个目录最多执行 1 次 ContentResolver.query；
 * 2. 扫描时预先将带 ` (n)` / `(n)` 后缀的目录和文件归入 fallback 桶，避免暴力枚举 1..32；
 * 3. 支持“全路径精确优先 -> 叶子文件 fallback -> 中间目录逐层 fallback”的三阶段匹配。
 */
internal class SafLegacyTreeIndex(
    private val resolver: ContentResolver,
    private val rootUri: Uri,
) {

  data class SafFileMatch(
      val child: SafMigrationFileOps.SafChildDoc,
      val parentDirUri: Uri,
  )

  private data class RankedItem<T>(
      val item: T,
      val suffixNumber: Int,
  )

  private class DirSnapshot(
      val exactSubDirs: Map<String, Uri>,
      val subDirFallbacks: Map<String, List<RankedItem<Uri>>>,
      val exactFiles: MutableMap<String, ArrayDeque<SafMigrationFileOps.SafChildDoc>>,
      val fileFallbacks:
          MutableMap<String, MutableList<RankedItem<SafMigrationFileOps.SafChildDoc>>>,
  ) {
    fun popExactFile(filename: String): SafMigrationFileOps.SafChildDoc? {
      popExactKey(filename)?.let {
        return it
      }
      // 兼容共享存储大小写不敏感
      val caseKey = exactFiles.keys.firstOrNull { it.equals(filename, ignoreCase = true) }
      return if (caseKey != null) popExactKey(caseKey) else null
    }

    fun popFallbackFile(filename: String): SafMigrationFileOps.SafChildDoc? {
      val list =
          fileFallbacks[filename]
              ?: fileFallbacks.entries
                  .firstOrNull { it.key.equals(filename, ignoreCase = true) }
                  ?.value
              ?: return null

      while (list.isNotEmpty()) {
        val candidate = list.removeAt(0).item
        // 同步从 exactFiles 摘除，防止同一文件被后续记录重复认领
        val q = exactFiles[candidate.displayName]
        if (q != null && q.remove(candidate)) {
          if (q.isEmpty()) exactFiles.remove(candidate.displayName)
          return candidate
        }
      }
      return null
    }

    private fun popExactKey(key: String): SafMigrationFileOps.SafChildDoc? {
      val queue = exactFiles[key] ?: return null
      val doc = queue.removeFirstOrNull() ?: return null
      if (queue.isEmpty()) exactFiles.remove(key)
      return doc
    }
  }

  private val snapshotsByUri = mutableMapOf<Uri, DirSnapshot>()
  private val exactDirCache = mutableMapOf<List<String>, Uri?>()
  private val fallbackDirsCache = mutableMapOf<List<String>, List<Uri>>()

  /** 找出根目录下名为 [dirName] 的精确目录，以及所有因 SAF 重名产生的兄弟目录（如 `user_1 (1)`）。 */
  fun findMatchingDirsAtRoot(dirName: String): List<Uri> {
    val rootDocUri = SafDocumentQueries.toQueryableDocumentUri(rootUri)
    val rootSnap = getOrLoadSnapshot(rootDocUri)
    return buildList {
      val exact =
          rootSnap.exactSubDirs[dirName]
              ?: rootSnap.exactSubDirs.entries
                  .firstOrNull { it.key.equals(dirName, ignoreCase = true) }
                  ?.value
      if (exact != null) add(exact)

      val fallbacks =
          rootSnap.subDirFallbacks[dirName]
              ?: rootSnap.subDirFallbacks.entries
                  .firstOrNull { it.key.equals(dirName, ignoreCase = true) }
                  ?.value
              ?: emptyList()
      for (ranked in fallbacks) {
        add(ranked.item)
      }
    }
  }

  /** 批量匹配同一个旧父目录下的所有记录： 返回 `rowKey -> SafFileMatch`（未找到则不在 Map 中）。 */
  fun <T> matchGroup(
      oldParentSegments: List<String>,
      rows: List<T>,
      filenameOf: (T) -> String,
  ): Map<T, SafFileMatch> {
    val matched = LinkedHashMap<T, SafFileMatch>(rows.size)
    val unmatched = mutableListOf<T>()

    val exactDirUri = resolveExactDir(oldParentSegments)
    val exactSnapshot = exactDirUri?.let(::getOrLoadSnapshot)

    // Pass 1：全路径精确命中（精确父目录 + 精确文件名）
    for (row in rows) {
      val doc = exactSnapshot?.popExactFile(filenameOf(row))
      if (doc != null) {
        matched[row] = SafFileMatch(doc, exactDirUri)
      } else {
        unmatched.add(row)
      }
    }
    if (unmatched.isEmpty()) return matched

    // Pass 2：精确父目录下找重命名文件（如 photo (1).jpg）
    if (exactSnapshot != null) {
      val stillUnmatched = mutableListOf<T>()
      for (row in unmatched) {
        val doc = exactSnapshot.popFallbackFile(filenameOf(row))
        if (doc != null) {
          matched[row] = SafFileMatch(doc, exactDirUri)
        } else {
          stillUnmatched.add(row)
        }
      }
      unmatched.clear()
      unmatched.addAll(stillUnmatched)
    }
    if (unmatched.isEmpty()) return matched

    // Pass 3：中间层目录存在 fallback（如 a/b/c (1)/k.jpg）
    val candidateDirUris = resolveFallbackDirs(oldParentSegments, excludeExact = exactDirUri)
    for (candidateUri in candidateDirUris) {
      if (unmatched.isEmpty()) break
      val snapshot = getOrLoadSnapshot(candidateUri)

      // 同一候选目录内同样先精确匹配文件名，再 fallback 文件名
      val remainingAfterExact = mutableListOf<T>()
      for (row in unmatched) {
        val doc = snapshot.popExactFile(filenameOf(row))
        if (doc != null) {
          matched[row] = SafFileMatch(doc, candidateUri)
        } else {
          remainingAfterExact.add(row)
        }
      }

      val remainingAfterFallback = mutableListOf<T>()
      for (row in remainingAfterExact) {
        val doc = snapshot.popFallbackFile(filenameOf(row))
        if (doc != null) {
          matched[row] = SafFileMatch(doc, candidateUri)
        } else {
          remainingAfterFallback.add(row)
        }
      }
      unmatched.clear()
      unmatched.addAll(remainingAfterFallback)
    }

    return matched
  }

  private fun resolveExactDir(segments: List<String>): Uri? =
      exactDirCache.getOrPut(segments) {
        var currentUri = SafDocumentQueries.toQueryableDocumentUri(rootUri)
        for (segment in segments) {
          val snap = getOrLoadSnapshot(currentUri)
          currentUri =
              snap.exactSubDirs[segment]
                  ?: snap.exactSubDirs.entries
                      .firstOrNull { it.key.equals(segment, ignoreCase = true) }
                      ?.value
                  ?: return@getOrPut null
        }
        currentUri
      }

  private fun resolveFallbackDirs(
      segments: List<String>,
      excludeExact: Uri?,
  ): List<Uri> =
      fallbackDirsCache.getOrPut(segments) {
        data class CandidatePath(
            val uri: Uri,
            val alteredDepthCount: Int,
            val totalSuffixWeight: Int,
        )

        val candidates = mutableListOf<CandidatePath>()

        fun dfs(
            currentUri: Uri,
            depth: Int,
            alteredCount: Int,
            weightSum: Int,
        ) {
          if (depth == segments.size) {
            if (currentUri != excludeExact) {
              candidates.add(CandidatePath(currentUri, alteredCount, weightSum))
            }
            return
          }

          val snap = getOrLoadSnapshot(currentUri)
          val targetSeg = segments[depth]

          // 1. 优先走当前层精确子目录
          val exactChild =
              snap.exactSubDirs[targetSeg]
                  ?: snap.exactSubDirs.entries
                      .firstOrNull { it.key.equals(targetSeg, ignoreCase = true) }
                      ?.value
          if (exactChild != null) {
            dfs(exactChild, depth + 1, alteredCount, weightSum)
          }

          // 2. 再走当前层预先归类好的 fallback 子目录（如 dir (1)）
          val fallbackChildren =
              snap.subDirFallbacks[targetSeg]
                  ?: snap.subDirFallbacks.entries
                      .firstOrNull { it.key.equals(targetSeg, ignoreCase = true) }
                      ?.value
                  ?: emptyList()
          for ((item, suffixNumber) in fallbackChildren) {
            dfs(
                currentUri = item,
                depth = depth + 1,
                alteredCount = alteredCount + 1,
                weightSum = weightSum + suffixNumber,
            )
          }
        }

        dfs(
            currentUri = SafDocumentQueries.toQueryableDocumentUri(rootUri),
            depth = 0,
            alteredCount = 0,
            weightSum = 0,
        )

        // 优先尝试改名层数最少、且序号最小的目录
        candidates
            .sortedWith(
                compareBy<CandidatePath> { it.alteredDepthCount }.thenBy { it.totalSuffixWeight },
            )
            .map { it.uri }
      }

  private fun getOrLoadSnapshot(dirUri: Uri): DirSnapshot =
      snapshotsByUri.getOrPut(dirUri) { loadSnapshot(dirUri) }

  private fun loadSnapshot(dirUri: Uri): DirSnapshot {
    val exactSubDirs = linkedMapOf<String, Uri>()
    val subDirFallbackMutable = linkedMapOf<String, MutableList<RankedItem<Uri>>>()
    val exactFiles = linkedMapOf<String, ArrayDeque<SafMigrationFileOps.SafChildDoc>>()
    val fileFallbackMutable =
        linkedMapOf<String, MutableList<RankedItem<SafMigrationFileOps.SafChildDoc>>>()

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
              exactSubDirs.putIfAbsent(name, childUri)
              parseSuffixStrippedName(name)?.let { (baseDirName, number) ->
                subDirFallbackMutable
                    .getOrPut(baseDirName) { mutableListOf() }
                    .add(RankedItem(childUri, number))
              }
            } else {
              val doc = SafMigrationFileOps.SafChildDoc(childUri, name, mime)
              exactFiles.getOrPut(name) { ArrayDeque() }.addLast(doc)

              // 同时归类 "stem (1).ext" 和极少数 "stem.ext (1)" 两种命名
              for ((baseFileName, number) in parseFileFallbackKeys(name)) {
                fileFallbackMutable
                    .getOrPut(baseFileName) { mutableListOf() }
                    .add(RankedItem(doc, number))
              }
            }
          }
        }

    val subDirFallbacks = subDirFallbackMutable.mapValues { (_, list) ->
      list.sortedBy { it.suffixNumber }
    }
    fileFallbackMutable.values.forEach { list -> list.sortBy { it.suffixNumber } }

    return DirSnapshot(
        exactSubDirs = exactSubDirs,
        subDirFallbacks = subDirFallbacks,
        exactFiles = exactFiles,
        fileFallbacks = fileFallbackMutable,
    )
  }

  private fun parseFileFallbackKeys(filename: String): List<Pair<String, Int>> {
    val keys = ArrayList<Pair<String, Int>>(2)
    val dotIndex = filename.lastIndexOf('.')
    if (dotIndex > 0) {
      val stem = filename.substring(0, dotIndex)
      val ext = filename.substring(dotIndex)
      parseSuffixStrippedName(stem)?.let { (baseStem, num) ->
        keys.add("$baseStem$ext" to num)
      }
    }
    parseSuffixStrippedName(filename)?.let { (baseFull, num) ->
      if (keys.none { it.first == baseFull }) {
        keys.add(baseFull to num)
      }
    }
    return keys
  }

  private fun parseSuffixStrippedName(name: String): Pair<String, Int>? {
    val match = COUNTER_SUFFIX_REGEX.matchEntire(name) ?: return null
    val base = match.groupValues[1]
    val num = match.groupValues[2].toIntOrNull() ?: return null
    if (base.isBlank() || num <= 0) return null
    return base to num
  }

  private companion object {
    // 兼容 AOSP `name (1)`（半角括号+空格）及部分厂商 `name(1)`（半角括号无空格）
    val COUNTER_SUFFIX_REGEX = Regex("""^(.+?)\s?\((\d{1,3})\)$""")
  }
}
