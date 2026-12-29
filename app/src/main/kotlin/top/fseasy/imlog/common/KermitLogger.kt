package top.fseasy.imlog.common

import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.platformLogWriter

fun initKermitLogger(isDebug: Boolean) {
  if (isDebug) {
    Logger.setLogWriters(platformLogWriter())
    Logger.setMinSeverity(Severity.Verbose)
  } else {
    // Release 包只保留 Warning 以上级别，或者配合 CrashlyticsLogWriter
    Logger.setLogWriters(platformLogWriter()) // 或 CrashlyticsLogWriter()
    Logger.setMinSeverity(Severity.Warn)
  }
}

object KermitLoggers {
  val common = Logger.withTag("Common")
  val database = Logger.withTag("Database")
  val storage = Logger.withTag("Storage")
  val media = Logger.withTag("Media")
  val repository = Logger.withTag("Repository")
  val usecase = Logger.withTag("UseCase")
  val viewModel = Logger.withTag("ViewModel")
  val ui = Logger.withTag("Ui")
  val bgTask = Logger.withTag("bgTask")
}
