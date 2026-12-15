package top.fseasy.imlog.features.home.conversation

import android.content.res.Resources
import top.fseasy.imlog.R

fun GeneralNotice.toMessage(resources: Resources): String {
  return when (this) {
    GeneralNotice.FailedToResolveFile -> resources.getString(R.string.term_failed_to_resolve_file)

    is GeneralNotice.FailedToResolveFileWithName -> {
      resources.getString(R.string.prefix_failed_to_resolve_file_with_name, this.displayName)
    }

    GeneralNotice.AttachmentFileIsProcessing -> resources.getString(R.string.term_attachment_is_under_processing)
  }
}
