package top.fseasy.imlog.domain.model

/** The uri representation in Domain level, without introducing the android platform dependency */
@JvmInline value class UriStr(val value: String)

/**
 * Represents a file path that the app can directly access via normal file APIs (e.g.
 * context.filesDir, cacheDir, etc.).
 *
 * Using String is sufficient at the domain level.
 */
@JvmInline value class AppPath(val value: String)

sealed interface SharedStorageRootSource {
  data class Direct(val uriStr: UriStr) : SharedStorageRootSource

  data class LookupByUser(val userId: UserId) : SharedStorageRootSource
}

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
 * @see top.fseasy.imlog.domain.usecase.pathpolicy.StoragePathUseCase to know the storage choose
 *   reason
 * @see top.fseasy.imlog.data.mapper SharedPathMapper.kt
 */
sealed interface StoragePathModel {
  val fullRelativePath: List<String>

  data class Shared(
      override val fullRelativePath: List<String>,
      val root: SharedStorageRootSource,
  ) : StoragePathModel {
    companion object {
      /** In [SharedStorageRootSource.Direct], there is no relative full anymore */
      fun buildFromDirect(directUri: UriStr) =
          Shared(
              fullRelativePath = emptyList(),
              root = SharedStorageRootSource.Direct(directUri),
          )
    }
  }

  data class Internal(
      override val fullRelativePath: List<String>,
      val root: InternalStorageRootSource,
  ) : StoragePathModel

  data class Dual(
      override val fullRelativePath: List<String>,
      val sharedRoot: SharedStorageRootSource,
      val internalRoot: InternalStorageRootSource,
  ) : StoragePathModel {
    fun toShared() = Shared(fullRelativePath, sharedRoot)

    fun toInternal() = Internal(fullRelativePath, internalRoot)
  }
}

