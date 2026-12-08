package top.fseasy.imlog.data.commonmain.database

import app.cash.sqldelight.ColumnAdapter
import top.fseasy.imlog.data.commonmain.mapper.StoragePathDto
import top.fseasy.imlog.data.commonmain.mapper.toDomain
import top.fseasy.imlog.data.commonmain.mapper.toDto
import top.fseasy.imlog.data.commonmain.util.defaultJson
import top.fseasy.imlog.domain.model.SharedStorageRootSource
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.UriStr

val storagePathAdapter =
    object : ColumnAdapter<AppManagedPathModel, String> {

      override fun encode(value: AppManagedPathModel): String =
          defaultJson.encodeToString(StoragePathDto.serializer(), value.toDto())

      override fun decode(databaseValue: String): AppManagedPathModel =
          try {
            defaultJson.decodeFromString(StoragePathDto.serializer(), databaseValue).toDomain()
          } catch (_: Exception) {
            AppManagedPathModel.Shared(
                fullRelativePath = emptyList(),
                root = SharedStorageRootSource.Direct(UriStr(databaseValue)),
            )
          }
    }

val storageInternalPathAdapter =
    object : ColumnAdapter<AppManagedPathModel.Internal, String> {

      override fun encode(value: AppManagedPathModel.Internal): String =
          defaultJson.encodeToString(StoragePathDto.Internal.serializer(), value.toDto())

      override fun decode(databaseValue: String): AppManagedPathModel.Internal =
          try {
            defaultJson
                .decodeFromString(StoragePathDto.Internal.serializer(), databaseValue)
                .toDomain()
          } catch (_: Exception) {
            AppManagedPathModel.Internal.DbLoadedInvalidReplacement
          }
    }
