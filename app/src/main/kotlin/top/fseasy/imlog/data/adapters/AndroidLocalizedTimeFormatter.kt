package top.fseasy.imlog.data.adapters

import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import top.fseasy.imlog.domain.port.LocalizedTimeFormatter
import top.fseasy.imlog.ui.util.toJavaInstant

/** currently no need to be Singleton. bind in DI */
class AndroidLocalizedDateFormatter @Inject constructor() : LocalizedTimeFormatter {
  override fun formatMediumDate(instant: kotlin.time.Instant): String {
    val localDate = instant.toJavaInstant().atZone(ZoneId.systemDefault()).toLocalDate()

    val formatter =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())

    return localDate.format(formatter)
  }
}
