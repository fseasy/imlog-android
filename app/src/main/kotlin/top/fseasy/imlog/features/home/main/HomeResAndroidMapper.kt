package top.fseasy.imlog.features.home.main

import android.content.res.Resources
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.MessageType

fun HomeTopicActionError.toMessage(resources: Resources): String =
    when (this) {
      HomeTopicActionError.TogglePinFailed -> resources.getString(R.string.error_unknown)
      HomeTopicActionError.ToggleArchiveFailed -> resources.getString(R.string.error_unknown)
      HomeTopicActionError.DeleteTopicFailed -> resources.getString(R.string.error_unknown)
    }

@Composable
fun HomeTopicSnippet.toAnnotatedString(): AnnotatedString {
  val resources = LocalResources.current
  val draftHeaderColor = MaterialTheme.colorScheme.error

  return remember(this, resources, draftHeaderColor) {
    buildAnnotatedString {
      when (header) {
        SnippetHeader.None -> Unit
        SnippetHeader.Draft -> {
          val draftText = resources.getString(R.string.home_topic_message_snippet_draft_header)
          withStyle(style = SpanStyle(color = draftHeaderColor)) {
            append("[$draftText]")
            if (body !is SnippetBody.Empty) append(" ")
          }
        }
      }

      when (val b = body) {
        SnippetBody.Empty -> Unit
        SnippetBody.VoiceDraft -> append(resources.getString(R.string.term_voice_draft))
        is SnippetBody.PlainText -> append(b.text)
        is SnippetBody.TypedMessage -> {
          val parts = buildList {
            b.senderName?.let { add("$it:") }
            b.type.toSnippetNoteResId()?.let { resId ->
              add("[${resources.getString(resId)}]")
            }
            b.text?.let { add(it) }
          }
          append(parts.joinToString(" "))
        }
      }
    }
  }
}

private fun MessageType.toSnippetNoteResId(): Int? =
    when (this) {
      MessageType.Text -> null
      MessageType.Image -> R.string.home_topic_message_snippet_image_type_note
      MessageType.Video -> R.string.home_topic_message_snippet_video_type_note
      MessageType.Audio -> R.string.home_topic_message_snippet_Audio_type_note
      MessageType.Voice -> R.string.home_topic_message_snippet_voice_type_note
      MessageType.GenericFile -> R.string.home_topic_message_snippet_generic_file_type_note
    }
