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

internal fun String.needsReaderBlocks(): Boolean {
  if (length < 999) return false
  var points = 0
  var lines = 1
  var previous = '\u0000'
  for (c in this) {
    if (!c.isLowSurrogate() || !previous.isHighSurrogate()) points++
    if (c == '\r' || (c == '\n' && previous != '\r')) lines++
    if (points >= 32_000 || lines >= 1_000) return true
    previous = c
  }
  return false
}

/** 保留原始分隔符，优先在换行后切分，超长单行也限制单次排版量。 */
internal fun String.readerBlocks(): List<String> = buildList {
  var start = 0
  while (start < length) {
    var end = start
    var lines = 0
    var boundary = start
    while (end < length && end - start < 4096 && lines < 80) {
      val c = this@readerBlocks[end++]
      if (c == '\r' || c == '\n') {
        if (c == '\r' && this@readerBlocks.getOrNull(end) == '\n') end++
        lines++
        boundary = end
      } else if (c.isHighSurrogate() && this@readerBlocks.getOrNull(end)?.isLowSurrogate() == true) {
        end++
      }
    }
    if (end < length && boundary > start) end = boundary
    add(substring(start, end))
    start = end
  }
}
