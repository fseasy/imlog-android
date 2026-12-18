package top.fseasy.imlog.features.home.conversation.composer2

import android.content.res.Resources
import top.fseasy.imlog.R

fun ComposerSendFailureNotice.toMessage(resources: Resources) =
    when (this) {
      is ComposerSendFailureNotice.PartialFailure ->
          resources.getQuantityString(
              R.plurals.composer_send_partial_failure,
              failedCount,
              failedCount,
          )
      ComposerSendFailureNotice.TotalFailure ->
          resources.getString(R.string.composer_send_total_failure)
      ComposerSendFailureNotice.TotalFailureWithDraftRollback ->
          resources.getString(R.string.composer_send_total_failure_saved_as_draft)
    }
