package top.fseasy.imlog.data.commonmain.database.migration

import app.cash.sqldelight.db.AfterVersion

object DatabaseMigrations {
  val afterVersionCallbacks: Array<AfterVersion> =
    arrayOf(
      AfterVersion(2, AfterVersion2Migration::migrate),
      // 以后新增：AfterVersion(5, AfterVersion5Migration::migrate),
    )
}
