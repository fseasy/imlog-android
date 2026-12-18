package top.fseasy.imlog.domain.model

/** The uniform model that contains all possible path condition */
sealed interface AppUniformPathModel

/**
 * The uri representation in Domain level, without introducing the platform dependency
 *
 * 职责：
 *
 * 1. domain 层透明的 path 代理，不可操作，只是传递。
 * 2. 用作且**仅用作**外部选择的路径表示：外部 picked attachment uri, 外部要选中的导出路径等
 */
@JvmInline value class UriStr(val value: String) : AppUniformPathModel

/** To flag it is in internal-persistent or internal-cache location */
enum class InternalStorageRootSource {
  Persistent,
  Cache,
}

/**
 * Platform-agnostic storage path model. Use it
 * - in Domain level
 * - in db: avoid storage-media migration that happens in legacy android.
 *
 * 职责：
 *
 * 1. app 自己管理的 path model. 由 [top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy] 在 domain
 *    层创建， data 层可将其转化为具体的平台相关 path.
 *
 * 2. 除外部路径外，所有的路径，在 domain 层应该都用此 model 来表达！
 *
 * @see top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy to know the storage choose
 *   reason
 * @see top.fseasy.imlog.data.mapper SharedPathMapper.kt
 */
sealed interface AppManagedPathModel : AppUniformPathModel {
  val fullRelativePath: List<String>

  /**
   * 共享路径，app 管理的、支持外部同步、查看的路径。
   *
   * 其 root path 唯一，不在 model 里展示，而是存储在数据库中（所以这里没有 root 字段）。在 app 冷启动时 用户选择共享 path 的 root.
   */
  data class Shared(
      override val fullRelativePath: List<String>,
  ) : AppManagedPathModel {
    companion object {
      val DbLoadedInvalidReplacement = Shared(listOf(".__db_loaded_invalid"))
    }
  }

  /** app 内部路径，不用做外部同步，仅内部使用——如 thumbnail */
  data class Internal(
      override val fullRelativePath: List<String>,
      val root: InternalStorageRootSource,
  ) : AppManagedPathModel {
    companion object {
      // When deserialize from db. there is a branch that deserialization error.
      // To avoid wrap it with a Result<>, here we define an invalid replacement
      val DbLoadedInvalidReplacement =
          Internal(
              fullRelativePath = listOf(".__db_loaded_invalid"),
              root = InternalStorageRootSource.Cache,
          )
    }
  }
}

/**
 * Supports path resolving. Example:
 *
 * - baseShared / "2026/12" / "cover.jpg"
 * - baseShared.resolve("2026", "12", "cover.jpg")
 * - target1 / "../thumb.jpg" // -> ["photos", "2026", "12", "thumb.jpg"]
 *
 * Pay attention to the `..` as if it above the root, error will be thrown
 */
@Suppress("UNCHECKED_CAST")
fun <T : AppManagedPathModel> T.resolve(segments: Iterable<String>): T {
  val newPath = normalizeAppend(fullRelativePath, segments)
  return when (this) {
    is AppManagedPathModel.Shared -> copy(fullRelativePath = newPath)
    is AppManagedPathModel.Internal -> copy(fullRelativePath = newPath)
  }
      as T
}

fun <T : AppManagedPathModel> T.resolve(child: String): T = resolve(listOf(child))

fun <T : AppManagedPathModel> T.resolve(vararg children: String): T = resolve(children.asIterable())

operator fun <T : AppManagedPathModel> T.div(child: String): T = resolve(child)

operator fun <T : AppManagedPathModel> T.div(segments: Iterable<String>): T = resolve(segments)

private fun normalizeAppend(
    base: List<String>,
    appendPaths: Iterable<String>,
): List<String> {
  val result = base.toMutableList()
  for (raw in appendPaths) {
    for (segment in raw.split('/', '\\')) {
      when (segment) {
        "",
        "." -> continue
        ".." -> {
          require(result.isNotEmpty()) {
            "Cannot traverse above root path: base=$base, append=$raw"
          }
          result.removeAt(result.lastIndex)
        }
        else -> result.add(segment)
      }
    }
  }
  return result
}
