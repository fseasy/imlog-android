package top.fseasy.imlog.features.home.conversation.timeline

import android.content.res.Resources
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.LoadedUsername

fun QuotedMessageSenderUiModel.Other.toMessage(resources: Resources) =
    when (name) {
      LoadedUsername.Deleted -> resources.getString(R.string.term_deleted_user)
      is LoadedUsername.Found -> name.value
    }
