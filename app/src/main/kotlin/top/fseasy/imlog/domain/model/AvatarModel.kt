package top.fseasy.imlog.domain.model

import kotlin.enums.enumEntries

sealed interface PresetAvatar

enum class UserPresetAvatar : PresetAvatar {
  Rabbit,
  Panda,
  Fox,
}

enum class TopicPresetAvatar : PresetAvatar {
  Leaf,
  Flower,
  Raindrop,
}

sealed interface AvatarModel<out T : PresetAvatar> {
  data class StorageFile(val path: AppManagedPathModel.Internal) : AvatarModel<Nothing>

  data class Preset<T : PresetAvatar>(val value: T) : AvatarModel<T> {
    companion object {
      inline fun <reified T> default(): Preset<T> where T : Enum<T>, T : PresetAvatar {
        return Preset(enumEntries<T>().first())
      }

      inline fun <reified T> random(): Preset<T> where T : Enum<T>, T : PresetAvatar {
        return Preset(enumEntries<T>().random())
      }

      inline fun <reified T> all(): List<Preset<T>> where T : Enum<T>, T : PresetAvatar {
        return enumEntries<T>().map { Preset(it) }
      }
    }
  }
}

typealias UserAvatarModel = AvatarModel<UserPresetAvatar>

typealias TopicAvatarModel = AvatarModel<TopicPresetAvatar>
