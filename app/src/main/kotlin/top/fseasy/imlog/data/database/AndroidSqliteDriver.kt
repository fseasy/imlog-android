package top.fseasy.imlog.data.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import top.fseasy.imlog.data.commonmain.database.migration.DatabaseMigrations
import top.fseasy.imlog.sqldelight.SqlDelightDb

/** It will be provided as singleton by Hilt Singleton Binds. see `di.DatabseModel` */
fun createAndroidSqliteDriver(context: Context): AndroidSqliteDriver {
  val driver =
      AndroidSqliteDriver(
          schema = SqlDelightDb.Schema,
          context = context,
          name = "app.db",
          callback =
              object :
                  AndroidSqliteDriver.Callback(
                      SqlDelightDb.Schema,
                      *DatabaseMigrations.afterVersionCallbacks,
                  ) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                  super.onConfigure(db)
                  // 1. WAL 与 busy_timeout 属于连接/库配置，在 onConfigure 阶段开启（早于 onCreate/onUpgrade）
                  db.enableWriteAheadLogging()
                  // 2. 为什么用 db.query() 而不是 db.execSQL()
                  // 在 SQLite 中，PRAGMA busy_timeout = xxx 是有返回值的（会返回一行 xxx）。Android 上部分
                  // SupportSQLiteDatabase 实现（例如 SQLCipher、Requery 或某些包装驱动）对返回结果集的语句调用 execSQL()
                  // 会直接抛出 SQLiteException: Queries can be performed using SQLiteDatabase query or
                  // rawQuery methods only。
                  // 改用 db.query(...).use { it.moveToFirst() } 是全平台兼容的安全写法：
                  // - 必须调用 moveToFirst()：Android 的 Cursor 是惰性执行的，不移动游标就不会真正触发底层的 sqlite3_step[2]；
                  // -  .use 关闭：防止 CursorWindow 泄漏。
                  db.query("PRAGMA busy_timeout = 3000").use { cursor ->
                    cursor.moveToFirst()
                  }
                  // 可选：WAL 模式下搭配 synchronous = NORMAL 可明显提升写入吞吐（断电极端情况可能丢最近未 checkpoint 的几条，但不会坏库）
                  db.query("PRAGMA synchronous = NORMAL").use { it.moveToFirst() }
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                  super.onOpen(db)
                  // 2. 外键约束：保留在 onOpen 中可以避免迁移建表/删表时被外键约束拦截.
                  // 一定要在 open 时才开，不然可能触发级联删除……
                  db.setForeignKeyConstraintsEnabled(true)
                }
              },
      )
  return driver
}
