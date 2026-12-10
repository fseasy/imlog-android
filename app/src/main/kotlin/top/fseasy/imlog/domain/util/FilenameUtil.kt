package top.fseasy.imlog.domain.util

private const val DEFAULT_MAX_NAME_CHARS = 60
private const val DEFAULT_MAX_EXT_CHARS = 16
// 预留 15 字节给 Android SAF 同名冲突自动重命名（如 " (1)"），确保绝对不超过 255 字节
private const val MAX_TOTAL_UTF8_BYTES = 240
private const val FALLBACK_FILENAME = "file"

private val INVALID_FILENAME_CHARS_REGEX =
    Regex(
        "[\\x00-\\x1F\\x7F-\\x9F\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF\"*/:<>?\\\\|]",
    )

/** Used in Usecase. Put it in domain level. */
object FilenameUtil {

  fun getFromPathLastSegment(pathString: String) = pathString.substringAfterLast("/")

  /**
   * 为原始文件名添加前缀（如时间戳），完成非法字符清洗、安全截断（同时受字符数和 UTF-8 字节数约束） 与末尾点/空白修剪，保证输出在 FAT / FUSE / SAF / POSIX
   * 下合法且总长度不超过 240 UTF-8 字节。
   */
  fun addPrefix(
      prefix: String,
      originalFilename: String,
      maxNameChars: Int = DEFAULT_MAX_NAME_CHARS,
      maxExtChars: Int = DEFAULT_MAX_EXT_CHARS,
  ): String {
    val cleanPrefix = sanitizePart(prefix).trimDotsAndWhitespace()
    val sanitizedFull = sanitizePart(originalFilename)
    val (rawName, rawExt) = splitNameAndExtension(sanitizedFull, maxExtChars)

    val safePrefix = truncateSafely(cleanPrefix, maxChars = cleanPrefix.length, maxBytes = 64)
    val prefixBytes = utf8ByteLength(safePrefix)

    // 先保住扩展名（限制字符数 & 字节预算），剩余预算全部留给文件名主体
    val maxExtBytes = (MAX_TOTAL_UTF8_BYTES - prefixBytes - 2).coerceAtLeast(0)
    val cleanExt =
        truncateSafely(rawExt.trimDotsAndWhitespace(), maxExtChars, maxExtBytes)
            .trimDotsAndWhitespace()

    val separatorCount =
        (if (safePrefix.isNotEmpty()) 1 else 0) + (if (cleanExt.isNotEmpty()) 1 else 0)
    val remainingBytesForName =
        (MAX_TOTAL_UTF8_BYTES - prefixBytes - utf8ByteLength(cleanExt) - separatorCount)
            .coerceAtLeast(0)

    val cleanName =
        truncateSafely(rawName, maxNameChars, remainingBytesForName).trimDotsAndWhitespace()

    val joined =
        listOf(safePrefix, cleanName, cleanExt).filter { it.isNotEmpty() }.joinToString(".")

    return joined.ifEmpty { FALLBACK_FILENAME }
  }

  /** 将文件名拆分为 `(name, extension)`。 仅当后缀非空、长度不超过 [maxExtChars] 且不含空白字符时才视为有效扩展名。 */
  fun splitNameAndExtension(
      filename: String,
      maxExtChars: Int = DEFAULT_MAX_EXT_CHARS,
  ): Pair<String, String> {
    val lastDotIndex = filename.lastIndexOf('.')
    if (lastDotIndex == -1) return filename to ""

    val ext = filename.substring(lastDotIndex + 1)
    val isPlausibleExtension =
        ext.isNotEmpty() && ext.length <= maxExtChars && ext.none { it.isWhitespace() }

    return if (isPlausibleExtension) {
      filename.substring(0, lastDotIndex) to ext
    } else {
      filename to ""
    }
  }

  private fun sanitizePart(part: String): String =
      part.replace(INVALID_FILENAME_CHARS_REGEX, "_").trim()

  private fun String.trimDotsAndWhitespace(): String = trim { it == '.' || it.isWhitespace() }

  /** 纯 KMP：同时防止切断 UTF-16 代理对（Emoji）以及超出 [maxBytes] UTF-8 字节上限 */
  private fun truncateSafely(str: String, maxChars: Int, maxBytes: Int): String {
    if (maxChars <= 0 || maxBytes <= 0 || str.isEmpty()) return ""
    var utf8Bytes = 0
    var i = 0
    val charLimit = minOf(str.length, maxChars)
    while (i < charLimit) {
      val c = str[i]
      if (c.isHighSurrogate()) {
        if (i + 1 >= charLimit || !str[i + 1].isLowSurrogate() || utf8Bytes + 4 > maxBytes) break
        utf8Bytes += 4
        i += 2
      } else {
        val charBytes =
            when {
              c.code <= 0x7F -> 1
              c.code <= 0x7FF -> 2
              else -> 3
            }
        if (utf8Bytes + charBytes > maxBytes) break
        utf8Bytes += charBytes
        i += 1
      }
    }
    return str.substring(0, i)
  }

  private fun utf8ByteLength(str: String): Int {
    var bytes = 0
    var i = 0
    while (i < str.length) {
      val c = str[i]
      if (c.isHighSurrogate() && i + 1 < str.length && str[i + 1].isLowSurrogate()) {
        bytes += 4
        i += 2
      } else {
        bytes +=
            when {
              c.code <= 0x7F -> 1
              c.code <= 0x7FF -> 2
              else -> 3
            }
        i += 1
      }
    }
    return bytes
  }
}
