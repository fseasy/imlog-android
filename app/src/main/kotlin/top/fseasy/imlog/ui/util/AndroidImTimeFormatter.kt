package top.fseasy.imlog.ui.util

import android.content.Context
import android.database.ContentObserver
import android.provider.Settings
import android.text.format.DateFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant as JavaInstant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaZoneId
import top.fseasy.imlog.ui.commonmain.util.ImTimeFormatter

/**
 * High-performance IM timestamp formatter. Optimized for 120fps scrolling: uses Long range checks
 * and cached thread-safe formatters.
 */
@Singleton
class AndroidImTimeFormatter
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: Clock = Clock.System,
) : ImTimeFormatter {

  @Volatile private var timeBoundaryCache: TimeBoundaries? = null
  @Volatile private var formatterCache: FormatterHolder? = null
  @Volatile private var hourFormatCache: HourFormatCache? = null

  init {
    // 当用户在系统设置中切换 12/24 小时制时自动失效缓存；传 null 在 Binder 线程直接置空，无需 Looper
    runCatching {
      val uri = Settings.System.getUriFor(Settings.System.TIME_12_24)
      context.contentResolver.registerContentObserver(
          uri,
          false,
          object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
              hourFormatCache = null
            }
          },
      )
    }
  }

  override fun formatMessageTime(instant: Instant, timeZone: TimeZone): String {
    val zoneId = timeZone.toJavaZoneId()
    val locale = Locale.getDefault()
    val is24Hour = is24HourFormat(locale)

    val formatters = getFormatters(is24Hour, locale, zoneId)
    val javaInstant = JavaInstant.ofEpochMilli(instant.toEpochMilliseconds())
    return formatters.shortTime.format(javaInstant)
  }

  override fun formatImTimeSummary(instant: Instant, timeZone: TimeZone): String =
      formatRelative(instant = instant, timeZone = timeZone, todayAsClockTime = true)

  override fun formatImDay(instant: Instant, timeZone: TimeZone): String =
      formatRelative(instant = instant, timeZone = timeZone, todayAsClockTime = false)

  private fun formatRelative(
      instant: Instant,
      timeZone: TimeZone,
      todayAsClockTime: Boolean,
  ): String {
    val epochMillis = instant.toEpochMilliseconds()
    val zoneId = timeZone.toJavaZoneId()
    val locale = Locale.getDefault()
    val is24Hour = is24HourFormat(locale)

    val boundaries = getTimeBoundaries(zoneId)
    val formatters = getFormatters(is24Hour, locale, zoneId)
    val javaInstant = JavaInstant.ofEpochMilli(epochMillis)

    return when {
      // Branch condition is within TIME DESC order. DON't Change the branch order!
      // Future time.
      epochMillis >= boundaries.tomorrowStartMillis -> formatters.mediumDate.format(javaInstant)
      // Today
      epochMillis >= boundaries.todayStartMillis &&
          epochMillis < boundaries.tomorrowStartMillis -> {
        if (todayAsClockTime) {
          formatters.shortTime.format(javaInstant)
        } else {
          formatters.todayLabel
        }
      }
      // Yesterday
      epochMillis >= boundaries.yesterdayStartMillis -> {
        formatters.yesterdayLabel
      }
      // This Week
      epochMillis >= boundaries.weekStartMillis -> {
        formatters.weekday.format(javaInstant)
      }
      // This Year
      epochMillis >= boundaries.yearStartMillis -> {
        formatters.monthDay.format(javaInstant)
      }
      else -> {
        formatters.mediumDate.format(javaInstant)
      }
    }
  }

  // --- Internal Caching & Boundary Math ---

  private class TimeBoundaries(
      val zoneId: ZoneId,
      val tomorrowStartMillis: Long,
      val todayStartMillis: Long,
      val yesterdayStartMillis: Long,
      val weekStartMillis: Long,
      val yearStartMillis: Long,
  )

  private class FormatterHolder(
      val locale: Locale,
      val is24Hour: Boolean,
      val zoneId: ZoneId,
      val shortTime: DateTimeFormatter,
      val weekday: DateTimeFormatter,
      val monthDay: DateTimeFormatter,
      val mediumDate: DateTimeFormatter,
      val todayLabel: String,
      val yesterdayLabel: String,
  )

  private class HourFormatCache(
      val locale: Locale,
      val is24Hour: Boolean,
  )

  private fun is24HourFormat(locale: Locale): Boolean {
    val cached = hourFormatCache
    if (cached != null && cached.locale == locale) {
      return cached.is24Hour
    }
    return DateFormat.is24HourFormat(context).also { hourFormatCache = HourFormatCache(locale, it) }
  }

  private fun getTimeBoundaries(zoneId: ZoneId): TimeBoundaries {
    val nowMillis = clock.now().toEpochMilliseconds()
    val cached = timeBoundaryCache
    if (
        cached != null &&
            cached.zoneId == zoneId &&
            nowMillis >= cached.todayStartMillis &&
            nowMillis < cached.tomorrowStartMillis
    ) {
      return cached
    }

    val today = JavaInstant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
    val todayStart = today.atStartOfDay(zoneId).toInstant().toEpochMilli()
    val tomorrowStart = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
    val yesterdayStart = today.minusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

    val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
    val weekStart = monday.atStartOfDay(zoneId).toInstant().toEpochMilli()
    val yearStart = LocalDate.of(today.year, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli()

    return TimeBoundaries(
            zoneId = zoneId,
            tomorrowStartMillis = tomorrowStart,
            todayStartMillis = todayStart,
            yesterdayStartMillis = yesterdayStart,
            weekStartMillis = weekStart,
            yearStartMillis = yearStart,
        )
        .also { timeBoundaryCache = it }
  }

  private fun getFormatters(
      is24Hour: Boolean,
      locale: Locale,
      zoneId: ZoneId,
  ): FormatterHolder {
    val cached = formatterCache
    if (
        cached != null &&
            cached.locale == locale &&
            cached.is24Hour == is24Hour &&
            cached.zoneId == zoneId
    ) {
      return cached
    }

    val shortTimeSkeleton = if (is24Hour) "Hm" else "hm"
    val shortTimePattern = DateFormat.getBestDateTimePattern(locale, shortTimeSkeleton)
    val monthDayPattern = DateFormat.getBestDateTimePattern(locale, "MMMd")
    val weekdayPattern = DateFormat.getBestDateTimePattern(locale, "EEEE")
    val mediumDatePattern = DateFormat.getBestDateTimePattern(locale, "yMMMd")

    return FormatterHolder(
            locale = locale,
            is24Hour = is24Hour,
            zoneId = zoneId,
            shortTime = DateTimeFormatter.ofPattern(shortTimePattern, locale).withZone(zoneId),
            weekday = DateTimeFormatter.ofPattern(weekdayPattern, locale).withZone(zoneId),
            monthDay = DateTimeFormatter.ofPattern(monthDayPattern, locale).withZone(zoneId),
            mediumDate = DateTimeFormatter.ofPattern(mediumDatePattern, locale).withZone(zoneId),
            todayLabel = resolveRelativeDay(locale, isToday = true),
            yesterdayLabel = resolveRelativeDay(locale, isToday = false),
        )
        .also { formatterCache = it }
  }

  private fun resolveRelativeDay(locale: Locale, isToday: Boolean): String {
    return runCatching {
      val direction =
          if (isToday) {
            android.icu.text.RelativeDateTimeFormatter.Direction.THIS
          } else {
            android.icu.text.RelativeDateTimeFormatter.Direction.LAST
          }
      val formatter = android.icu.text.RelativeDateTimeFormatter.getInstance(locale)
      val raw =
          formatter.format(
              direction,
              android.icu.text.RelativeDateTimeFormatter.AbsoluteUnit.DAY,
          )
      raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }
        .getOrElse { if (isToday) "Today" else "Yesterday" }
  }
}
