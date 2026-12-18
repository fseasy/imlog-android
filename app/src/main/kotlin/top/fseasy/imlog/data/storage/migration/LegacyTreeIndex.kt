package top.fseasy.imlog.data.storage.migration

/** Define an interface for Unittest */
internal sealed interface TreeEntry<out NodeId : Any> {
  val id: NodeId
  val name: String

  data class Dir<NodeId : Any>(
      override val id: NodeId,
      override val name: String,
  ) : TreeEntry<NodeId>

  data class File<NodeId : Any>(
      override val id: NodeId,
      override val name: String,
      val mimeType: String? = null,
  ) : TreeEntry<NodeId>
}

/**
 * 迁移期专用的懒加载目录树索引（纯 Kotlin，可直接在 JVM 单测）：
 * 1. 每个目录最多调用 1 次 [listChildren]；
 * 2. 扫描时预先将带 ` (n)` / `(n)` 后缀的目录和文件归入 fallback 桶，避免暴力枚举 1..32；
 * 3. 支持“全路径精确优先 -> 叶子文件 fallback -> 中间目录逐层 fallback”的三阶段匹配。
 */
internal class LegacyTreeIndex<NodeId : Any>(
    private val rootDirId: NodeId,
    private val listChildren: (dirId: NodeId) -> List<TreeEntry<NodeId>>,
) {

  data class FileMatch<NodeId : Any>(
      val file: TreeEntry.File<NodeId>,
      val parentDirId: NodeId,
  )

  private data class RankedItem<T>(
      val item: T,
      val suffixNumber: Int,
  )

  private class DirSnapshot<NodeId : Any>(
      val exactSubDirs: Map<String, NodeId>,
      val subDirFallbacks: Map<String, List<RankedItem<NodeId>>>,
      val exactFiles: MutableMap<String, ArrayDeque<TreeEntry.File<NodeId>>>,
      val fileFallbacks: MutableMap<String, MutableList<RankedItem<TreeEntry.File<NodeId>>>>,
  ) {
    fun popExactFile(filename: String): TreeEntry.File<NodeId>? {
      popExactKey(filename)?.let {
        return it
      }
      // 兼容共享存储大小写不敏感
      val caseKey = exactFiles.keys.firstOrNull { it.equals(filename, ignoreCase = true) }
      return if (caseKey != null) popExactKey(caseKey) else null
    }

    fun popFallbackFile(filename: String): TreeEntry.File<NodeId>? {
      val list =
          fileFallbacks[filename]
              ?: fileFallbacks.entries
                  .firstOrNull { it.key.equals(filename, ignoreCase = true) }
                  ?.value
              ?: return null

      while (list.isNotEmpty()) {
        val candidate = list.removeAt(0).item
        // 同步从 exactFiles 摘除，防止同一文件被后续记录重复认领
        val q = exactFiles[candidate.name]
        if (q != null && q.remove(candidate)) {
          if (q.isEmpty()) exactFiles.remove(candidate.name)
          return candidate
        }
      }
      return null
    }

    private fun popExactKey(key: String): TreeEntry.File<NodeId>? {
      val queue = exactFiles[key] ?: return null
      val doc = queue.removeFirstOrNull() ?: return null
      if (queue.isEmpty()) exactFiles.remove(key)
      return doc
    }
  }

  private val snapshotsById = mutableMapOf<NodeId, DirSnapshot<NodeId>>()
  private val exactDirCache = mutableMapOf<List<String>, NodeId?>()
  private val fallbackDirsCache = mutableMapOf<List<String>, List<NodeId>>()

  /** 找出根目录下名为 [dirName] 的精确目录，以及所有因 SAF 重名产生的兄弟目录（如 `user_1 (1)`）。 */
  fun findMatchingDirsAtRoot(dirName: String): List<NodeId> {
    val rootSnap = getOrLoadSnapshot(rootDirId)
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

  /** 批量匹配同一个旧父目录下的所有记录：返回 `rowKey -> FileMatch`（未找到则不在 Map 中）。 */
  fun <T> matchGroup(
      oldParentSegments: List<String>,
      rows: List<T>,
      filenameOf: (T) -> String,
  ): Map<T, FileMatch<NodeId>> {
    val matched = LinkedHashMap<T, FileMatch<NodeId>>(rows.size)
    val unmatched = mutableListOf<T>()

    val exactDirId = resolveExactDir(oldParentSegments)
    val exactSnapshot = exactDirId?.let(::getOrLoadSnapshot)

    // Pass 1：全路径精确命中（精确父目录 + 精确文件名）
    for (row in rows) {
      val file = exactSnapshot?.popExactFile(filenameOf(row))
      if (file != null) {
        matched[row] = FileMatch(file, exactDirId)
      } else {
        unmatched.add(row)
      }
    }
    if (unmatched.isEmpty()) return matched

    // Pass 2：精确父目录下找重命名文件（如 photo (1).jpg）
    if (exactSnapshot != null) {
      val stillUnmatched = mutableListOf<T>()
      for (row in unmatched) {
        val file = exactSnapshot.popFallbackFile(filenameOf(row))
        if (file != null) {
          matched[row] = FileMatch(file, exactDirId)
        } else {
          stillUnmatched.add(row)
        }
      }
      unmatched.clear()
      unmatched.addAll(stillUnmatched)
    }
    if (unmatched.isEmpty()) return matched

    // Pass 3：中间层目录存在 fallback（如 a/b/c (1)/k.jpg）
    val candidateDirIds = resolveFallbackDirs(oldParentSegments, excludeExact = exactDirId)
    for (candidateId in candidateDirIds) {
      if (unmatched.isEmpty()) break
      val snapshot = getOrLoadSnapshot(candidateId)

      val remainingAfterExact = mutableListOf<T>()
      for (row in unmatched) {
        val file = snapshot.popExactFile(filenameOf(row))
        if (file != null) {
          matched[row] = FileMatch(file, candidateId)
        } else {
          remainingAfterExact.add(row)
        }
      }

      val remainingAfterFallback = mutableListOf<T>()
      for (row in remainingAfterExact) {
        val file = snapshot.popFallbackFile(filenameOf(row))
        if (file != null) {
          matched[row] = FileMatch(file, candidateId)
        } else {
          remainingAfterFallback.add(row)
        }
      }
      unmatched.clear()
      unmatched.addAll(remainingAfterFallback)
    }

    return matched
  }

  private fun resolveExactDir(segments: List<String>): NodeId? =
      exactDirCache.getOrPut(segments) {
        var currentId = rootDirId
        for (segment in segments) {
          val snap = getOrLoadSnapshot(currentId)
          currentId =
              snap.exactSubDirs[segment]
                  ?: snap.exactSubDirs.entries
                      .firstOrNull { it.key.equals(segment, ignoreCase = true) }
                      ?.value
                  ?: return@getOrPut null
        }
        currentId
      }

  private fun resolveFallbackDirs(
      segments: List<String>,
      excludeExact: NodeId?,
  ): List<NodeId> =
      fallbackDirsCache.getOrPut(segments) {
        data class CandidatePath(
            val id: NodeId,
            val alteredDepthCount: Int,
            val totalSuffixWeight: Int,
        )

        val candidates = mutableListOf<CandidatePath>()

        fun dfs(
            currentId: NodeId,
            depth: Int,
            alteredCount: Int,
            weightSum: Int,
        ) {
          if (depth == segments.size) {
            if (currentId != excludeExact) {
              candidates.add(CandidatePath(currentId, alteredCount, weightSum))
            }
            return
          }

          val snap = getOrLoadSnapshot(currentId)
          val targetSeg = segments[depth]

          val exactChild =
              snap.exactSubDirs[targetSeg]
                  ?: snap.exactSubDirs.entries
                      .firstOrNull { it.key.equals(targetSeg, ignoreCase = true) }
                      ?.value
          if (exactChild != null) {
            dfs(exactChild, depth + 1, alteredCount, weightSum)
          }

          val fallbackChildren =
              snap.subDirFallbacks[targetSeg]
                  ?: snap.subDirFallbacks.entries
                      .firstOrNull { it.key.equals(targetSeg, ignoreCase = true) }
                      ?.value
                  ?: emptyList()
          for ((item, suffixNumber) in fallbackChildren) {
            dfs(
                currentId = item,
                depth = depth + 1,
                alteredCount = alteredCount + 1,
                weightSum = weightSum + suffixNumber,
            )
          }
        }

        dfs(currentId = rootDirId, depth = 0, alteredCount = 0, weightSum = 0)

        candidates
            .sortedWith(
                compareBy<CandidatePath> { it.alteredDepthCount }.thenBy { it.totalSuffixWeight },
            )
            .map { it.id }
      }

  private fun getOrLoadSnapshot(dirId: NodeId): DirSnapshot<NodeId> =
      snapshotsById.getOrPut(dirId) { loadSnapshot(dirId) }

  private fun loadSnapshot(dirId: NodeId): DirSnapshot<NodeId> {
    val exactSubDirs = linkedMapOf<String, NodeId>()
    val subDirFallbackMutable = linkedMapOf<String, MutableList<RankedItem<NodeId>>>()
    val exactFiles = linkedMapOf<String, ArrayDeque<TreeEntry.File<NodeId>>>()
    val fileFallbackMutable = linkedMapOf<String, MutableList<RankedItem<TreeEntry.File<NodeId>>>>()

    for (entry in listChildren(dirId)) {
      when (entry) {
        is TreeEntry.Dir -> {
          exactSubDirs.putIfAbsent(entry.name, entry.id)
          parseSuffixStrippedName(entry.name)?.let { (baseDirName, number) ->
            subDirFallbackMutable
                .getOrPut(baseDirName) { mutableListOf() }
                .add(RankedItem(entry.id, number))
          }
        }
        is TreeEntry.File -> {
          exactFiles.getOrPut(entry.name) { ArrayDeque() }.addLast(entry)
          for ((baseFileName, number) in parseFileFallbackKeys(entry.name)) {
            fileFallbackMutable
                .getOrPut(baseFileName) { mutableListOf() }
                .add(RankedItem(entry, number))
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
