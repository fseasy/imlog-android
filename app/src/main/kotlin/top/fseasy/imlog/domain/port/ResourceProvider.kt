package top.fseasy.imlog.domain.port

enum class StringArrayResId {
  RandomUsernameAdjectives,
  RandomUsernameNouns,
}

enum class StringResId {
  AppName,
  TopicInitialName,
  TopicInitialDescription,
}

interface ResourceProvider {
  fun getStringArray(id: StringArrayResId): Array<String>

  fun getString(id: StringResId): String
}
