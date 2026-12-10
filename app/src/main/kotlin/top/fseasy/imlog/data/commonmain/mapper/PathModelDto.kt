package top.fseasy.imlog.data.commonmain.mapper

import kotlinx.serialization.Serializable
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.InternalStorageRootSource

/** 规范字符串编解码器（Single Source of Truth）。 同时服务于 SQLDelight 持久化与常规 kotlinx.serialization 序列化。 */
object AppManagedPathCodec {
  private const val PREFIX_SHARED = "shared/"
  private const val PREFIX_INTERNAL_PERSISTENT = "internal:persistent/"
  private const val PREFIX_INTERNAL_CACHE = "internal:cache/"

  fun encode(model: AppManagedPathModel): String {
    val prefix =
        when (model) {
          is AppManagedPathModel.Shared -> PREFIX_SHARED
          is AppManagedPathModel.Internal ->
              when (model.root) {
                InternalStorageRootSource.Persistent -> PREFIX_INTERNAL_PERSISTENT
                InternalStorageRootSource.Cache -> PREFIX_INTERNAL_CACHE
              }
        }
    return prefix + model.fullRelativePath.joinToString("/") { escapeSegment(it) }
  }

  fun decodeOrNull(raw: String): AppManagedPathModel? {
    val (prefix, builder) =
        when {
          raw.startsWith(PREFIX_SHARED) ->
              PREFIX_SHARED to { segs: List<String> -> AppManagedPathModel.Shared(segs) }
          raw.startsWith(PREFIX_INTERNAL_PERSISTENT) ->
              PREFIX_INTERNAL_PERSISTENT to
                  { segs: List<String> ->
                    AppManagedPathModel.Internal(segs, InternalStorageRootSource.Persistent)
                  }
          raw.startsWith(PREFIX_INTERNAL_CACHE) ->
              PREFIX_INTERNAL_CACHE to
                  { segs: List<String> ->
                    AppManagedPathModel.Internal(segs, InternalStorageRootSource.Cache)
                  }
          else -> return null
        }

    val body = raw.removePrefix(prefix)
    if (body.isEmpty()) return null

    val segments = body.split('/').map(::unescapeSegment)
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null

    return builder(segments)
  }

  fun decode(raw: String): AppManagedPathModel =
      decodeOrNull(raw) ?: AppManagedPathModel.Internal.DbLoadedInvalidReplacement

  private fun escapeSegment(segment: String): String =
      segment.replace("%", "%25").replace("/", "%2F")

  private fun unescapeSegment(segment: String): String =
      buildString(segment.length) {
        var i = 0
        while (i < segment.length) {
          if (segment[i] == '%' && i + 2 < segment.length) {
            when {
              segment[i + 1] == '2' && segment[i + 2] == '5' -> {
                append('%')
                i += 3
                continue
              }
              segment[i + 1] == '2' && segment[i + 2] == 'F' -> {
                append('/')
                i += 3
                continue
              }
            }
          }
          append(segment[i])
          i++
        }
      }
}

/**
 * 路径 DTO：可用于备份/同步等常规 DTO （如 `val thumbnailPath: AppManagedPathDto? `）。
 *
 * kotlin-serialization 对 value class 有内联支持，在 JSON 中会直接序列化为单个 String，而非嵌套对象。
 */
@Serializable
@JvmInline
value class AppManagedPathDto(val raw: String) {
  fun toDomain(): AppManagedPathModel = AppManagedPathCodec.decode(raw)

  fun toDomainOrNull(): AppManagedPathModel? = AppManagedPathCodec.decodeOrNull(raw)

  fun toDomainInternalOrNull(): AppManagedPathModel.Internal? =
      toDomainOrNull()?.let { it as? AppManagedPathModel.Internal }

  fun toDomainSharedOrNull(): AppManagedPathModel.Shared? =
      toDomainOrNull()?.let { it as? AppManagedPathModel.Shared }

  companion object {
    fun fromDomain(model: AppManagedPathModel): AppManagedPathDto =
        AppManagedPathDto(AppManagedPathCodec.encode(model))
  }
}

fun AppManagedPathModel.toDto(): AppManagedPathDto = AppManagedPathDto.fromDomain(this)
