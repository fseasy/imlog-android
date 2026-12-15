package top.fseasy.imlog.ui.commonmain.util

import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

interface ImTimeFormatter {
  fun formatMessageTime(
      instant: Instant,
      timeZone: TimeZone = TimeZone.currentSystemDefault(),
  ): String

  fun formatImTimeSummary(
      instant: Instant,
      timeZone: TimeZone = TimeZone.currentSystemDefault(),
  ): String

  fun formatImDay(
      instant: Instant,
      timeZone: TimeZone = TimeZone.currentSystemDefault(),
  ): String
}

val LocalImTimeFormatter =
    staticCompositionLocalOf<ImTimeFormatter> {
      error("ImTimeFormatter not provided")
    }
