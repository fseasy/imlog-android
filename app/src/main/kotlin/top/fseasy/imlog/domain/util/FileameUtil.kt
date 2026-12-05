package top.fseasy.imlog.domain.util

private const val DEFAULT_MAX_NAME_CHARS = 60
private const val DEFAULT_MAX_EXT_CHARS = 16
private val INVALID_FAT_CHARS_REGEX = Regex("[\\x00-\\x1F\\x7F\"*/:<>?\\\\|]")


/**
 * Used in Usecase. Put it in domain level.
 */
object FilenameUtil {
  /**
   * Extract path name by substring-after-last. not stable enough for dirty paths. Use it only when
   * you know the path is very clean.
   */
  fun getFromSubstringPath(pathString: String) = pathString.substringAfterLast("/")

  /** 为原始文件名添加前缀（如时间戳），并完成非法字符清洗、安全截断与末尾点/空格修剪， 保证输出在 FAT / FUSE / SAF / POSIX 下合法且总长度不超过 255 字节。 */
  fun addPrefix(
      prefix: String,
      originalFilename: String,
      maxNameChars: Int = DEFAULT_MAX_NAME_CHARS,
      maxExtChars: Int = DEFAULT_MAX_EXT_CHARS,
  ): String {
    val sanitizedFull = sanitizePart(originalFilename)
    val (rawName, rawExt) = splitNameAndExtension(sanitizedFull, maxExtChars)

    val cleanName = truncateUtf16Safely(rawName, maxNameChars).trimEnd('.', ' ')
    val cleanExt = truncateUtf16Safely(rawExt, maxExtChars).trim('.', ' ')

    return buildString {
      append(prefix)
      if (cleanName.isNotEmpty()) {
        append('.')
        append(cleanName)
      }
      if (cleanExt.isNotEmpty()) {
        append('.')
        append(cleanExt)
      }
    }
  }

  /**
   * 将文件名拆分为 `(name, extension)`。 仅当后缀非空、长度不超过 [maxExtChars] 且不含空白字符时才视为有效扩展名； 否则（如 `"2026.12.05
   * 会议纪要"`）视为普通文件名中的点号，返回 `filename to ""`。
   */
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

  private fun sanitizePart(part: String): String = part.replace(INVALID_FAT_CHARS_REGEX, "_").trim()

  /** 防止在 UTF-16 代理对（如 Emoji）中间截断，产生孤立 HighSurrogate */
  private fun truncateUtf16Safely(str: String, maxChars: Int): String {
    if (maxChars <= 0) return ""
    if (str.length <= maxChars) return str
    val end = if (str[maxChars - 1].isHighSurrogate()) maxChars - 1 else maxChars
    return str.substring(0, end)
  }
}
