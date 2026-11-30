package top.fseasy.imlog.data.commonmain.mapper

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import top.fseasy.imlog.domain.model.InternalStorageRootSource
import top.fseasy.imlog.domain.model.SharedStorageRootSource
import top.fseasy.imlog.domain.model.StoragePathModel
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

// ==================== Domain <-> DTO Mappers ====================

fun StoragePathModel.toDto(): StoragePathDto =
    when (this) {
      is StoragePathModel.Shared ->
          StoragePathDto.Shared(
              path = fullRelativePath,
              root = root.toDto(),
          )
      is StoragePathModel.Internal ->
          StoragePathDto.Internal(
              path = fullRelativePath,
              root = root.toDto(),
          )
      is StoragePathModel.Dual ->
          StoragePathDto.Dual(
              path = fullRelativePath,
              sharedRoot = sharedRoot.toDto(),
              internalRoot = internalRoot.toDto(),
          )
    }

fun StoragePathDto.toDomain(): StoragePathModel =
    when (this) {
      is StoragePathDto.Shared ->
          StoragePathModel.Shared(
              fullRelativePath = path,
              root = root.toDomain(),
          )
      is StoragePathDto.Internal ->
          StoragePathModel.Internal(
              fullRelativePath = path,
              root = root.toDomain(),
          )
      is StoragePathDto.Dual ->
          StoragePathModel.Dual(
              fullRelativePath = path,
              sharedRoot = sharedRoot.toDomain(),
              internalRoot = internalRoot.toDomain(),
          )
    }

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
