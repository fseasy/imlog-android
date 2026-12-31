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
    Caption -> true
    Filename -> input.isNotBlank() && input != "." && input != ".." && !input.hasLineBreak() &&
        input.none { it == '/' || it == '\\' || it.isISOControl() }
  }

  companion object {
    val renameTypes = listOf(MessageType.Audio, MessageType.GenericFile)
  }
}

internal fun String.hasLineBreak(): Boolean =
    any { it == '\r' || it == '\n' || it == '\u0085' || it == '\u2028' || it == '\u2029' }

fun String.displayNameParts(): Pair<String, String> {
  val (name, extension) = FilenameUtil.splitNameAndExtension(this)
  return if (name.isEmpty() || extension.isEmpty()) this to "" else name to ".$extension"
}
