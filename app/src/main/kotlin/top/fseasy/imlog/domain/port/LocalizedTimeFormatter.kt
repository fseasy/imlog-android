package top.fseasy.imlog.domain.port

interface LocalizedTimeFormatter {
  fun formatMediumDate(instant: kotlin.time.Instant): String
}
