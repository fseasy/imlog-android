package top.fseasy.imlog.domain.model.message

import kotlin.time.Duration

data class AsrSegment(
  val startTime: Duration,
  val text: String,
)

data class AsrTranscript(
    val fullText: String,
    val segments: List<AsrSegment> = emptyList(),
)