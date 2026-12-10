package top.fseasy.imlog.data.commonmain.database

import app.cash.sqldelight.ColumnAdapter
import top.fseasy.imlog.data.commonmain.mapper.AppManagedPathCodec
import top.fseasy.imlog.domain.model.AppManagedPathModel

inline fun <reified T : AppManagedPathModel> appManagedPathColumnAdapter(
    crossinline onInvalidOrMismatch: (raw: String) -> T,
): ColumnAdapter<T, String> =
    object : ColumnAdapter<T, String> {
      override fun decode(databaseValue: String): T =
          AppManagedPathCodec.decodeOrNull(databaseValue) as? T
              ?: onInvalidOrMismatch(databaseValue)

      override fun encode(value: T): String = AppManagedPathCodec.encode(value)
    }

/** 接口委托 */
object AppManagedPathColumnAdapter :
    ColumnAdapter<AppManagedPathModel, String> by appManagedPathColumnAdapter(
        onInvalidOrMismatch = { AppManagedPathModel.Internal.DbLoadedInvalidReplacement },
    )

object AppManagedInternalPathColumnAdapter :
    ColumnAdapter<AppManagedPathModel.Internal, String> by appManagedPathColumnAdapter(
        onInvalidOrMismatch = { AppManagedPathModel.Internal.DbLoadedInvalidReplacement },
    )

object AppManagedSharedPathColumnAdapter :
    ColumnAdapter<AppManagedPathModel.Shared, String> by appManagedPathColumnAdapter(
        onInvalidOrMismatch = { AppManagedPathModel.Shared.DbLoadedInvalidReplacement },
    )
