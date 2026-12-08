package top.fseasy.imlog.data.commonmain.mapper

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import top.fseasy.imlog.domain.model.InternalStorageRootSource
import top.fseasy.imlog.domain.model.SharedStorageRootSource
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId

@Serializable
sealed interface StoragePathDto {
  val path: List<String>

  @Serializable
  @SerialName("shared")
  data class Shared(
      override val path: List<String>,
      val root: SharedRootDto,
  ) : StoragePathDto

  @Serializable
  @SerialName("internal")
  data class Internal(
      override val path: List<String>,
      val root: InternalRootDto,
  ) : StoragePathDto

  @Serializable
  @SerialName("dual")
  data class Dual(
      override val path: List<String>,
      val sharedRoot: SharedRootDto,
      val internalRoot: InternalRootDto,
  ) : StoragePathDto
}

@Serializable
sealed interface SharedRootDto {
  @Serializable @SerialName("direct") data class Direct(val uri: String) : SharedRootDto

  @Serializable
  @SerialName("lookup_by_user")
  data class LookupByUser(val userId: String) : SharedRootDto
}

@Serializable
enum class InternalRootDto {
  @SerialName("persistent") Persistent,
  @SerialName("cache") Cache,
}

// ==================== StoragePathModel Domain <-> DTO Mappers ====================

fun AppManagedPathModel.toDto(): StoragePathDto =
    when (this) {
      is AppManagedPathModel.Shared ->
          StoragePathDto.Shared(
              path = fullRelativePath,
              root = root.toDto(),
          )
      is AppManagedPathModel.Internal ->
          StoragePathDto.Internal(
              path = fullRelativePath,
              root = root.toDto(),
          )
      is AppManagedPathModel.Dual ->
          StoragePathDto.Dual(
              path = fullRelativePath,
              sharedRoot = sharedRoot.toDto(),
              internalRoot = internalRoot.toDto(),
          )
    }

fun StoragePathDto.toDomain(): AppManagedPathModel =
    when (this) {
      is StoragePathDto.Shared ->
          AppManagedPathModel.Shared(
              fullRelativePath = path,
              root = root.toDomain(),
          )
      is StoragePathDto.Internal ->
          AppManagedPathModel.Internal(
              fullRelativePath = path,
              root = root.toDomain(),
          )
      is StoragePathDto.Dual ->
          AppManagedPathModel.Dual(
              fullRelativePath = path,
              sharedRoot = sharedRoot.toDomain(),
              internalRoot = internalRoot.toDomain(),
          )
    }

// ==================== StoragePathModel.Shared <-> StoragePathDto.Shared ====================

fun AppManagedPathModel.Shared.toDto(): StoragePathDto.Shared =
    StoragePathDto.Shared(
        path = fullRelativePath,
        root = root.toDto(),
    )

fun StoragePathDto.Shared.toDomain(): AppManagedPathModel.Shared =
    AppManagedPathModel.Shared(
        fullRelativePath = path,
        root = root.toDomain(),
    )

// ==================== StoragePathModel.Internal <-> StoragePathDto.Internal ====================

fun AppManagedPathModel.Internal.toDto(): StoragePathDto.Internal =
    StoragePathDto.Internal(
        path = fullRelativePath,
        root = root.toDto(),
    )

fun StoragePathDto.Internal.toDomain(): AppManagedPathModel.Internal =
    AppManagedPathModel.Internal(
        fullRelativePath = path,
        root = root.toDomain(),
    )

// ============= Fine-grained level ==========

fun SharedStorageRootSource.toDto(): SharedRootDto =
    when (this) {
      is SharedStorageRootSource.Direct -> SharedRootDto.Direct(uri = uriStr.value)
      is SharedStorageRootSource.LookupByUser -> SharedRootDto.LookupByUser(userId = userId.value)
    }

fun SharedRootDto.toDomain(): SharedStorageRootSource =
    when (this) {
      is SharedRootDto.Direct -> SharedStorageRootSource.Direct(uriStr = UriStr(uri))
      is SharedRootDto.LookupByUser -> SharedStorageRootSource.LookupByUser(userId = UserId(userId))
    }

fun InternalStorageRootSource.toDto(): InternalRootDto =
    when (this) {
      InternalStorageRootSource.Persistent -> InternalRootDto.Persistent
      InternalStorageRootSource.Cache -> InternalRootDto.Cache
    }

fun InternalRootDto.toDomain(): InternalStorageRootSource =
    when (this) {
      InternalRootDto.Persistent -> InternalStorageRootSource.Persistent
      InternalRootDto.Cache -> InternalStorageRootSource.Cache
    }
