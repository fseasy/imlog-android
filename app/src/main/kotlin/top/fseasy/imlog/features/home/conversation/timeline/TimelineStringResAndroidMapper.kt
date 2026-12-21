package top.fseasy.imlog.features.home.conversation.timeline

import android.content.res.Resources
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.LoadedDisplayName
import top.fseasy.imlog.domain.model.message.LoadedUsername
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.model.mimeTypeToExtensionOrNull
import top.fseasy.imlog.ui.commonmain.util.buildAttachmentFallbackDisplayName
import top.fseasy.imlog.ui.mapper.toDefaultFileStemResId

@Suppress("UnusedReceiverParameter")
fun QuotedMessageUiModel.Deleted.toTextString(resources: Resources) =
    resources.getString(R.string.term_deleted_quoted_message)

fun QuotedMessageSenderUiModel.Other.toTextString(resources: Resources) =
    name.toTextString(resources)

fun LoadedUsername.toTextString(resources: Resources) =
    when (this) {
      LoadedUsername.Deleted -> resources.getString(R.string.term_deleted_user)
      is LoadedUsername.Found -> value
    }

fun LoadedDisplayName.toTextString(
    messageType: MessageType.Attachment,
    mimeType: String?,
    resources: Resources,
) =
    when (this) {
      LoadedDisplayName.Empty -> {
        buildAttachmentFallbackDisplayName(
            messageType = messageType,
            mimeType = mimeType,
        ) { mimeCategory ->
          val stemResId = mimeCategory.toDefaultFileStemResId()
          val stem = resources.getString(stemResId)
          val suffix = mimeType.mimeTypeToExtensionOrNull() ?: ""
          "$stem$suffix"
        }
      }
      is LoadedDisplayName.Valid -> this.value
    }
