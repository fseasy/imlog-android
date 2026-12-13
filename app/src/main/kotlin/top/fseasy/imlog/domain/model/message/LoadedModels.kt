package top.fseasy.imlog.domain.model.message

sealed interface LoadedUsername {
  data class Found(val value: String) : LoadedUsername

  data object Deleted : LoadedUsername
}

sealed interface LoadedDisplayName {
  data class Valid(val value: String) : LoadedDisplayName

  data object Empty : LoadedDisplayName
}
