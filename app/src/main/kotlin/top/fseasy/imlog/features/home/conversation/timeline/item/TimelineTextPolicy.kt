package top.fseasy.imlog.features.home.conversation.timeline.item

/** 仅移除首尾空白行。正文的第一行缩进、最后一行空格和内部换行原样保留。 */
internal fun String.withoutEdgeBlankLines(): String {
  val first = indexOfFirst { !it.isWhitespace() }
  if (first < 0) return ""
  val last = indexOfLast { !it.isWhitespace() }
  var start = first
  while (start > 0 && this[start - 1] != '\n' && this[start - 1] != '\r') start--
  var end = last + 1
  while (end < length && this[end] != '\n' && this[end] != '\r') end++
  return if (start == 0 && end == length) this else substring(start, end)
}

internal data class TimelinePreview(val text: String, val folded: Boolean)

/** 只测量足够判断是否溢出的前缀，避免让一条超长日志的全文参与列表排版。 字符数量只决定每次测量的工作量。只要前缀还能放下，就继续扩大范围。 */
internal inline fun timelinePreview(
    text: String,
    exceedsLines: (String) -> Boolean,
): TimelinePreview {
  var end = minOf(text.length, INITIAL_MEASURE_CHARS)
  while (true) {
    if (end < text.length && text[end - 1].isHighSurrogate()) end++
    val sample = if (end == text.length) text else text.substring(0, end)
    if (exceedsLines(sample)) return TimelinePreview(sample, folded = true)
    if (end == text.length) return TimelinePreview(text, folded = false)
    end += minOf(end, text.length - end)
  }
}

private const val INITIAL_MEASURE_CHARS = 2048

/** 阅读页只在换行处切块，让大量日志按需排版。复制全文始终使用原字符串。 */
internal fun String.readerBlocks(): List<String> {
  val blocks = mutableListOf<String>()
  var start = 0
  var lines = 0
  var i = 0
  while (i < length) {
    val ch = this[i++]
    if (ch != '\r' && ch != '\n') continue
    val end = i - 1
    if (ch == '\r' && i < length && this[i] == '\n') i++
    if (++lines == READER_BLOCK_LINES) {
      blocks += substring(start, end)
      start = i
      lines = 0
    }
  }
  blocks += substring(start)
  return blocks
}

private const val READER_BLOCK_LINES = 80
