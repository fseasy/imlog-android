package top.fseasy.imlog.features.home.conversation.composer2

import top.fseasy.imlog.domain.model.message.SendPickedAttachmentsResult

sealed interface ComposerSendFailureNotice {
  data object TotalFailure : ComposerSendFailureNotice

  data object TotalFailureWithDraftRollback : ComposerSendFailureNotice

  data class PartialFailure(val failedCount: Int) : ComposerSendFailureNotice
}

fun SendPickedAttachmentsResult.toFailureNoticeOrNull(): ComposerSendFailureNotice? =
    when {
      totalRequested <= 0 || failedCount == 0 -> null
      acceptedCount <= 0 -> ComposerSendFailureNotice.TotalFailure
      else -> ComposerSendFailureNotice.PartialFailure(failedCount = failedCount)
    }
