package top.fseasy.imlog.ui.commonmain.util

import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * KMP version
 *
 * Don't provide tz as it may be slow in some platform. You should cache it in looping condition. or
 * directly get if only 1 call.
 *
 * @param tz you can get by `= TimeZone.currentSystemDefault()`
 */
fun Instant.toLocaleEpochDays(tz: TimeZone) = toLocalDateTime(tz).date.toEpochDays()
