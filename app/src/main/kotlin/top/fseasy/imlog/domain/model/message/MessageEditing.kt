package top.fseasy.imlog.domain.model.message

import top.fseasy.imlog.domain.model.AppManagedPathModel
import kotlin.time.Duration
import kotlin.time.Instant
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.port.audio.Waveform
import top.fseasy.imlog.domain.util.FilenameUtil

data class MessageDetail(
    val id: MessageId,
    val sender: UserId,
    val type: MessageType,
    val createdAt: Instant,
    val text: String?,
    val caption: String?,
    val filename: String?,
    val mimeType: String?,
    val duration: Duration?,
    val waveform: Waveform?,
    val persisted: Boolean,
    val hasTranscript: Boolean,
    val thumbnail: AppManagedPathModel.Internal?,
    val width: Int?,
    val height: Int?,
)

enum class EditField {
  Body, Caption, Filename;

  fun allowed(type: MessageType, own: Boolean, persisted: Boolean): Boolean =
      own && when (this) {
        Body -> type == MessageType.Text
        Caption -> type is MessageType.Attachment
        Filename -> persisted && type in renameTypes
      }

  fun valid(input: String): Boolean = when (this) {
    Body -> input.isNotBlank()
    Caption -> input.isBlank() || input.textSize().fitsCaption
    Filename -> input.isNotBlank() && input != "." && input != ".." &&
        input.none { it == '/' || it == '\\' || it.isISOControl() }
  }

  companion object {
    val renameTypes = listOf(MessageType.Audio, MessageType.GenericFile)
  }
}

fun String.displayNameParts(): Pair<String, String> {
  val (name, extension) = FilenameUtil.splitNameAndExtension(this)
  return if (name.isEmpty() || extension.isEmpty()) this to "" else name to ".$extension"
}

data class TextSize(val points: Int, val lines: Int) {
  val fitsCaption get() = points <= 240 && lines <= 3
}

fun String.textSize(): TextSize {
  var points = 0
  var lines = 1
  var previous = '\u0000'
  for (c in this) {
    if (!c.isLowSurrogate() || !previous.isHighSurrogate()) points++
    if (c == '\r' || (c == '\n' && previous != '\r')) lines++
    previous = c
  }
  return TextSize(points, lines)
}
