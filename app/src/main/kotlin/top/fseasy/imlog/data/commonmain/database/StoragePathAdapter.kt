package top.fseasy.imlog.data.commonmain.database

import app.cash.sqldelight.ColumnAdapter
import top.fseasy.imlog.data.commonmain.mapper.StoragePathDto
import top.fseasy.imlog.data.commonmain.mapper.toDomain
import top.fseasy.imlog.data.commonmain.mapper.toDto
import top.fseasy.imlog.data.commonmain.util.defaultJson
import top.fseasy.imlog.domain.model.SharedStorageRootSource
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.UriStr

val storagePathAdapter =
    object : ColumnAdapter<StoragePathModel, String> {

      override fun encode(value: StoragePathModel): String =
          defaultJson.encodeToString(StoragePathDto.serializer(), value.toDto())

      override fun decode(databaseValue: String): StoragePathModel =
          try {
            defaultJson.decodeFromString(StoragePathDto.serializer(), databaseValue).toDomain()
          } catch (_: Exception) {
            StoragePathModel.Shared(
                fullRelativePath = emptyList(),
                root = SharedStorageRootSource.Direct(UriStr(databaseValue)),
            )
          }
    }
