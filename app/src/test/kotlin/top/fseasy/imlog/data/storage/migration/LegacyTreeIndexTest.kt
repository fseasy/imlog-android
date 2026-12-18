package top.fseasy.imlog.data.storage.migration

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LegacyTreeIndexTest {

  private class InMemoryTree(
      paths: List<String>,
      emptyDirs: List<String> = emptyList(),
  ) {
    private val childrenByDir = mutableMapOf<String, MutableList<TreeEntry<String>>>()
    val queryCounts = mutableMapOf<String, Int>()

    init {
      for (dir in emptyDirs) {
        ensureDirChain(dir.split('/'))
      }
      for (fullPath in paths) {
        val parts = fullPath.split('/')
        require(parts.size >= 2) { "Path must have dir + file: $fullPath" }
        val parentId = ensureDirChain(parts.dropLast(1))
        val filename = parts.last()
        childrenByDir
            .getOrPut(parentId) { mutableListOf() }
            .add(
                TreeEntry.File(
                    id = "$parentId/$filename",
                    name = filename,
                    mimeType = "image/jpeg",
                ),
            )
      }
    }

    private fun ensureDirChain(dirSegments: List<String>): String {
      var currentId = ROOT
      for (segment in dirSegments) {
        val nextId = "$currentId/$segment"
        val siblings = childrenByDir.getOrPut(currentId) { mutableListOf() }
        if (siblings.none { it is TreeEntry.Dir && it.id == nextId }) {
          siblings.add(TreeEntry.Dir(id = nextId, name = segment))
        }
        currentId = nextId
      }
      return currentId
    }

    fun listChildren(dirId: String): List<TreeEntry<String>> {
      queryCounts[dirId] = (queryCounts[dirId] ?: 0) + 1
      return childrenByDir[dirId].orEmpty()
    }

    companion object {
      const val ROOT = "root"
    }
  }

  private fun newIndex(tree: InMemoryTree): LegacyTreeIndex<String> =
      LegacyTreeIndex(rootDirId = InMemoryTree.ROOT, listChildren = tree::listChildren)

  @Test
  fun `exact match takes priority over renamed file and renamed directory`() {
    val tree =
        InMemoryTree(
            listOf(
                "a/b/c/d.jpg",
                "a/b/c/d (1).jpg",
                "a/b/c (1)/d.jpg",
            ),
        )
    val index = newIndex(tree)

    val result =
        index.matchGroup(
            oldParentSegments = listOf("a", "b", "c"),
            rows = listOf("row1"),
            filenameOf = { "d.jpg" },
        )

    assertEquals("root/a/b/c/d.jpg", result["row1"]?.file?.id)
    assertEquals("root/a/b/c", result["row1"]?.parentDirId)
  }

  @Test
  fun `consumes exact and fallback files without double claiming`() {
    val tree =
        InMemoryTree(
            listOf(
                "u1/message/t1/2026-07/day01-10-utc/photo.jpg",
                "u1/message/t1/2026-07/day01-10-utc/photo (1).jpg",
                "u1/message/t1/2026-07/day01-10-utc/photo (2).jpg",
            ),
        )
    val index = newIndex(tree)

    val rows = listOf("m1", "m2", "m3", "m4")
    val result =
        index.matchGroup(
            oldParentSegments = listOf("u1", "message", "t1", "2026-07", "day01-10-utc"),
            rows = rows,
            filenameOf = { "photo.jpg" },
        )

    assertEquals("photo.jpg", result["m1"]?.file?.name)
    assertEquals("photo (1).jpg", result["m2"]?.file?.name)
    assertEquals("photo (2).jpg", result["m3"]?.file?.name)
    assertNull(result["m4"], "不应重复认领已被消费的文件")
  }

  @Test
  fun `exact renamed filename is not stolen before fallback`() {
    val tree =
        InMemoryTree(
            listOf(
                "a/b/c/my (1).jpg",
                "a/b/c/my (1) (1).jpg",
            ),
        )
    val index = newIndex(tree)

    // r1 原始文件名就是 "my (1).jpg"，r2 是普通 "my.jpg"（其实物理上原文件已删，只剩上述两个）
    val result =
        index.matchGroup(
            oldParentSegments = listOf("a", "b", "c"),
            rows = listOf("r_exact_paren" to "my (1).jpg", "r_plain" to "my.jpg"),
            filenameOf = { it.second },
        )

    // Pass 1 先让 r_exact_paren 精确命中 "my (1).jpg"，Pass 2 不再重复拿走它
    assertEquals("my (1).jpg", result["r_exact_paren" to "my (1).jpg"]?.file?.name)
    assertNull(result["r_plain" to "my.jpg"])
  }

  @Test
  fun `matches double parenthesized filename when original already had counter`() {
    val tree = InMemoryTree(listOf("a/b/c/my (1) (1).jpg"))
    val index = newIndex(tree)

    val result =
        index.matchGroup(
            oldParentSegments = listOf("a", "b", "c"),
            rows = listOf("r1"),
            filenameOf = { "my (1).jpg" },
        )

    assertEquals("my (1) (1).jpg", result["r1"]?.file?.name)
  }

  @Test
  fun `falls back to intermediate renamed directory when exact dir lacks file`() {
    val tree =
        InMemoryTree(
            listOf(
                "a/b/c/d.jpg",
                "a/b/c (1)/k.jpg",
                "a/b/c (2)/z.jpg",
            ),
        )
    val index = newIndex(tree)

    val rows = listOf("f1" to "d.jpg", "f2" to "k.jpg", "f3" to "z.jpg")
    val result =
        index.matchGroup(
            oldParentSegments = listOf("a", "b", "c"),
            rows = rows,
            filenameOf = { it.second },
        )

    assertEquals("root/a/b/c/d.jpg", result["f1" to "d.jpg"]?.file?.id)
    assertEquals("root/a/b/c (1)/k.jpg", result["f2" to "k.jpg"]?.file?.id)
    assertEquals("root/a/b/c (2)/z.jpg", result["f3" to "z.jpg"]?.file?.id)
  }

  @Test
  fun `prefers fewer altered directory levels and lower suffix numbers`() {
    val tree =
        InMemoryTree(
            listOf(
                "a/b (1)/c (1)/dup.jpg",
                "a/b/c (2)/dup.jpg",
                "a/b/c (1)/dup.jpg",
            ),
        )
    val index = newIndex(tree)

    val result =
        index.matchGroup(
            oldParentSegments = listOf("a", "b", "c"),
            rows = listOf("r1", "r2", "r3"),
            filenameOf = { "dup.jpg" },
        )

    assertEquals("root/a/b/c (1)/dup.jpg", result["r1"]?.file?.id)
    assertEquals("root/a/b/c (2)/dup.jpg", result["r2"]?.file?.id)
    assertEquals("root/a/b (1)/c (1)/dup.jpg", result["r3"]?.file?.id)
  }

  @Test
  fun `supports no-space suffix, mime-mismatch suffix, extensionless, dotfiles, and case-insensitive`() {
    val tree =
        InMemoryTree(
            listOf(
                "dir/Photo(1).JPG",
                "dir/report.pdf (1)",
                "dir/README (2)",
                "dir/.nomedia (1)",
            ),
        )
    val index = newIndex(tree)

    val rows =
        listOf(
            "r1" to "photo.jpg",
            "r2" to "report.pdf",
            "r3" to "README",
            "r4" to ".nomedia",
        )
    val result =
        index.matchGroup(
            oldParentSegments = listOf("DIR"),
            rows = rows,
            filenameOf = { it.second },
        )

    assertEquals("Photo(1).JPG", result["r1" to "photo.jpg"]?.file?.name)
    assertEquals("report.pdf (1)", result["r2" to "report.pdf"]?.file?.name)
    assertEquals("README (2)", result["r3" to "README"]?.file?.name)
    assertEquals(".nomedia (1)", result["r4" to ".nomedia"]?.file?.name)
  }

  @Test
  fun `each directory is queried at most once even across multiple groups`() {
    val tree =
        InMemoryTree(
            listOf(
                "u1/message/t1/2026-07/day01-10-utc/a.jpg",
                "u1/message/t1/2026-07/day01-10-utc/b.jpg",
                "u1/message/t1/2026-07/day11-20-utc/c.jpg",
            ),
        )
    val index = newIndex(tree)

    index.matchGroup(
        oldParentSegments = listOf("u1", "message", "t1", "2026-07", "day01-10-utc"),
        rows = listOf("a.jpg", "b.jpg"),
        filenameOf = { it },
    )
    index.matchGroup(
        oldParentSegments = listOf("u1", "message", "t1", "2026-07", "day11-20-utc"),
        rows = listOf("c.jpg"),
        filenameOf = { it },
    )
    index.findMatchingDirsAtRoot("u1")

    assertTrue(tree.queryCounts.isNotEmpty())
    tree.queryCounts.forEach { (dirId, count) ->
      assertEquals(1, count, "目录 $dirId 被重复查询了 $count 次")
    }
  }

  @Test
  fun `findMatchingDirsAtRoot returns exact and renamed siblings without touching prefix collisions`() {
    val tree =
        InMemoryTree(
            paths = emptyList(),
            emptyDirs =
                listOf(
                    "user_1",
                    "user_1 (2)",
                    "user_1 (1)",
                    "user_1(3)",
                    "user_10",
                    "user_2",
                    "user",
                ),
        )
    val index = newIndex(tree)

    val matched = index.findMatchingDirsAtRoot("user_1")
    assertEquals(
        listOf(
            "root/user_1",
            "root/user_1 (1)",
            "root/user_1 (2)",
            "root/user_1(3)",
        ),
        matched,
    )
  }
}
