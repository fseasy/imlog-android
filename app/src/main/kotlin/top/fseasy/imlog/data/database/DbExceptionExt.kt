package top.fseasy.imlog.data.database

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteTableLockedException

/** 这些是非 KMP 的函数，需要各平台独立实现！ */
internal fun Throwable.isPrimaryKeyConflict(): Boolean {
  if (this !is SQLiteConstraintException) return false
  val msg = message.orEmpty()
  return msg.contains("SQLITE_CONSTRAINT_PRIMARYKEY", ignoreCase = true) ||
      msg.contains("(code 1555", ignoreCase = true) ||
      msg.contains("PRIMARY KEY must be unique", ignoreCase = true)
}

internal fun Throwable.isDbTransientError(): Boolean =
    when (this) {
      is SQLiteDatabaseLockedException,
      is SQLiteTableLockedException,
      is SQLiteDiskIOException -> true
      is SQLiteException -> {
        val msg = message.orEmpty()
        msg.contains("database is locked", ignoreCase = true) ||
            msg.contains("SQLITE_BUSY", ignoreCase = true)
      }
      else -> false
    }
