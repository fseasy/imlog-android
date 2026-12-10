package top.fseasy.imlog.data.commonmain.mapper

import app.cash.sqldelight.ColumnAdapter
import kotlin.enums.enumEntries
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import top.fseasy.imlog.data.commonmain.util.defaultJson
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.PresetAvatar

@Serializable
sealed interface AvatarDto {
  @Serializable
  @SerialName("storage_file")
  data class StorageFile(val path: AppManagedPathDto) : AvatarDto

  @Serializable @SerialName("preset") data class Preset(val value: String) : AvatarDto
}

// ==================== Domain <-> DTO Mappers ====================

fun <T> AvatarModel<T>.toDto(): AvatarDto where T : Enum<T>, T : PresetAvatar =
    when (this) {
      is AvatarModel.StorageFile -> AvatarDto.StorageFile(path = path.toDto())
      is AvatarModel.Preset -> AvatarDto.Preset(value = value.name)
    }

inline fun <reified T> AvatarDto.toDomain(
    fallback: AvatarModel<T> = AvatarModel.Preset.default(),
): AvatarModel<T> where T : Enum<T>, T : PresetAvatar =
    when (this) {
      is AvatarDto.StorageFile -> {
        if (path.raw.isBlank()) fallback
        else {
          path.toDomainInternalOrNull()?.let { AvatarModel.StorageFile(it) } ?: fallback
        }
      }
      is AvatarDto.Preset -> {
        // 即使未来删除或重命名了某个旧枚举项，也不会反序列化崩溃，而是安全回退到默认头像
        val matched = enumEntries<T>().firstOrNull { it.name == value }
        if (matched != null) AvatarModel.Preset(matched) else fallback
      }
    }

// ==================== SQLDelight 通用 Adapter 工厂 ====================

inline fun <reified T> createAvatarAdapter(
    fallback: AvatarModel<T> = AvatarModel.Preset.default(),
): ColumnAdapter<AvatarModel<T>, String> where T : Enum<T>, T : PresetAvatar =
    object : ColumnAdapter<AvatarModel<T>, String> {
      override fun encode(value: AvatarModel<T>): String =
          defaultJson.encodeToString(AvatarDto.serializer(), value.toDto())

      override fun decode(databaseValue: String): AvatarModel<T> =
          try {
            defaultJson
                .decodeFromString(AvatarDto.serializer(), databaseValue)
                .toDomain(fallback = fallback)
          } catch (_: Exception) {
            fallback
          }
    }
