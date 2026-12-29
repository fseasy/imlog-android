package top.fseasy.imlog.data.util

import top.fseasy.imlog.common.KermitLoggers

inline fun <T> T?.logIfNull(message: () -> String): T? {
  if (this == null) {
    KermitLoggers.common.d { message() }
  }
  return this
}
