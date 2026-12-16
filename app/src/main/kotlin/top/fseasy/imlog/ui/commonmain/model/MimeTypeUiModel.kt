package top.fseasy.imlog.ui.commonmain.model

enum class MimeCategory {
  IMAGE,
  VIDEO,
  AUDIO_PLAYLIST,
  AUDIO_LOSSLESS,
  AUDIO_CAPTURE,
  AUDIO,
  PDF,
  DOCUMENT,
  SPREADSHEET,
  PRESENTATION,
  ARCHIVE,
  APK,
  TEXT,
  GENERIC,
}

fun resolveMimeCategory(mimeType: String?): MimeCategory {
  val normalized = normalizeMimeType(mimeType) ?: return MimeCategory.GENERIC

  return when {
    normalized.startsWith("image/") -> MimeCategory.IMAGE
    normalized.startsWith("video/") -> MimeCategory.VIDEO
    normalized in AUDIO_PLAYLIST_MIME_TYPES -> MimeCategory.AUDIO_PLAYLIST
    normalized in AUDIO_LOSSLESS_MIME_TYPES -> MimeCategory.AUDIO_LOSSLESS
    normalized in AUDIO_CAPTURE_MIME_TYPES -> MimeCategory.AUDIO_CAPTURE
    normalized.startsWith("audio/") || normalized in AUDIO_EXTRA_MIME_TYPES -> MimeCategory.AUDIO
    normalized == "application/pdf" -> MimeCategory.PDF
    normalized in WORD_MIME_TYPES -> MimeCategory.DOCUMENT
    normalized in EXCEL_MIME_TYPES -> MimeCategory.SPREADSHEET
    normalized in POWERPOINT_MIME_TYPES -> MimeCategory.PRESENTATION
    normalized in ARCHIVE_MIME_TYPES -> MimeCategory.ARCHIVE
    normalized == "application/vnd.android.package-archive" -> MimeCategory.APK
    normalized.startsWith("text/") || normalized in TEXT_EXTRA_MIME_TYPES -> MimeCategory.TEXT
    else -> MimeCategory.GENERIC
  }
}

/**
 * 纯 KMP 常见 MIME -> 扩展名映射.
 *
 * @return it has a leading `.`!, like `.jpg`
 */
fun String?.mimeTypeToExtensionOrNull(): String? {
  val normalized = this?.substringBefore(';')?.trim()?.lowercase() ?: return null
  val v =
      when (normalized) {
        "image/jpeg",
        "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/heic" -> "heic"
        "image/heif" -> "heif"
        "image/avif" -> "avif"
        "image/bmp" -> "bmp"
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        "video/x-matroska" -> "mkv"
        "video/3gpp" -> "3gp"
        "video/quicktime" -> "mov"
        "audio/mp4",
        "audio/mp4a-latm" -> "m4a"
        "audio/aac" -> "aac"
        "audio/mpeg" -> "mp3"
        "audio/wav",
        "audio/x-wav" -> "wav"
        "audio/flac" -> "flac"
        "audio/ogg" -> "ogg"
        "application/pdf" -> "pdf"
        "application/zip" -> "zip"
        "text/plain" -> "txt"
        else -> null
      } ?: return null
  return ".$v"
}

private fun normalizeMimeType(mimeType: String?): String? {
  return mimeType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
}

private val AUDIO_PLAYLIST_MIME_TYPES =
    setOf(
        "audio/x-mpegurl",
        "audio/x-scpls",
        "application/vnd.apple.mpegurl",
    )

private val AUDIO_LOSSLESS_MIME_TYPES =
    setOf(
        "audio/flac",
        "audio/x-flac",
        "audio/alac",
        "audio/ape",
    )

private val AUDIO_CAPTURE_MIME_TYPES =
    setOf(
        "audio/amr",
        "audio/3gpp",
        "audio/opus",
    )

private val AUDIO_EXTRA_MIME_TYPES =
    setOf(
        "application/ogg",
        "application/x-mpegurl", // m3u list
    )

private val WORD_MIME_TYPES =
    setOf(
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    )

private val EXCEL_MIME_TYPES =
    setOf(
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    )

private val POWERPOINT_MIME_TYPES =
    setOf(
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    )

private val ARCHIVE_MIME_TYPES =
    setOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/x-rar-compressed",
        "application/vnd.rar",
        "application/x-7z-compressed",
        "application/gzip",
        "application/x-tar",
    )

private val TEXT_EXTRA_MIME_TYPES =
    setOf(
        "application/json",
        "application/xml",
        "application/javascript",
        "application/x-javascript",
    )
