package top.fseasy.imlog.data.commonmain.repository

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import top.fseasy.imlog.domain.model.message.AsrSegment
import top.fseasy.imlog.domain.model.message.AsrTranscript
import kotlin.time.Duration.Companion.milliseconds

@Serializable
private data class StoredSegment(val startTimeMs: Long, val text: String)

internal fun AsrTranscript.encodeSegments(): String? {
  if (segments.isEmpty()) return null
  return Json.encodeToString(
      segments.sortedBy { it.startTime }.map {
        StoredSegment(it.startTime.inWholeMilliseconds, it.text)
      },
  )
}

internal fun decodeTranscript(fullText: String, segments: String?): AsrTranscript =
    AsrTranscript(
        fullText,
        segments?.let { json ->
          Json.decodeFromString<List<StoredSegment>>(json).map {
            AsrSegment(it.startTimeMs.milliseconds, it.text)
          }
        }.orEmpty(),
    )

internal fun AsrTranscript.preview(): String {
  var end = 0
  repeat(200) {
    if (end == fullText.length) return fullText
    if (fullText[end++].isHighSurrogate() && fullText.getOrNull(end)?.isLowSurrogate() == true) {
      end++
    }
  }
  return fullText.substring(0, end)
}
