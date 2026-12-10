package top.fseasy.imlog.domain.port

enum class StringArrayResId {
  RandomUsernameAdjectives,
  RandomUsernameNouns,
}

enum class StringResId {
  AppName,
  TopicInitialName,
  TopicInitialDescription,

  /** Only name, no suffix */
  DefaultImageFilename,
  DefaultVideoFilename,
  DefaultAudioFilename,
  DefaultGenericFilename,
}

enum class StringConstantId {
  AppStaticName,
}

interface ResourceProvider {
  fun getStringArray(id: StringArrayResId): Array<String>

  fun getString(id: StringResId): String

  fun getConstString(id: StringConstantId): String
}
