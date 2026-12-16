package top.fseasy.imlog.ui.mapper

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import top.fseasy.imlog.R
import top.fseasy.imlog.ui.commonmain.model.MimeCategory
import top.fseasy.imlog.ui.commonmain.model.resolveMimeCategory

/**
 * Stem is the filename excludes the suffix.
 *
 * abc.txt => stem = `abc`, suffix = `.txt`
 */
@StringRes
fun String?.mimeTypeToDefaultFileStem(): Int = resolveMimeCategory(this).toDefaultFileStemResId()

@DrawableRes fun String?.mimeTypeToIconResId(): Int = resolveMimeCategory(this).toIconResId()

@DrawableRes
fun MimeCategory.toIconResId(): Int =
    when (this) {
      MimeCategory.IMAGE -> R.drawable.icon_image
      MimeCategory.VIDEO -> R.drawable.icon_video_file
      MimeCategory.AUDIO_PLAYLIST -> R.drawable.icon_library_music
      MimeCategory.AUDIO_LOSSLESS -> R.drawable.icon_album
      MimeCategory.AUDIO_CAPTURE -> R.drawable.icon_audio_capture
      MimeCategory.AUDIO -> R.drawable.icon_audio_file
      MimeCategory.PDF -> R.drawable.icon_file_pdf
      MimeCategory.DOCUMENT -> R.drawable.icon_description
      MimeCategory.SPREADSHEET -> R.drawable.icon_table
      MimeCategory.PRESENTATION -> R.drawable.icon_slideshow
      MimeCategory.ARCHIVE -> R.drawable.icon_archive
      MimeCategory.APK -> R.drawable.icon_apk_document
      MimeCategory.TEXT -> R.drawable.icon_description
      MimeCategory.GENERIC -> R.drawable.icon_file_present
    }

@StringRes
fun MimeCategory.toDefaultFileStemResId(): Int =
    when (this) {
      MimeCategory.IMAGE -> R.string.term_default_image_file_stem
      MimeCategory.VIDEO -> R.string.term_default_video_file_stem
      MimeCategory.AUDIO_PLAYLIST,
      MimeCategory.AUDIO_LOSSLESS,
      MimeCategory.AUDIO_CAPTURE,
      MimeCategory.AUDIO -> R.string.term_default_audio_file_stem
      MimeCategory.PDF, // Share the document stem (as pdf.pdf is weird after add suffix)
      MimeCategory.DOCUMENT -> R.string.term_default_document_file_stem
      MimeCategory.SPREADSHEET -> R.string.term_default_spreadsheet_file_stem
      MimeCategory.PRESENTATION -> R.string.term_default_presentation_file_stem
      MimeCategory.ARCHIVE -> R.string.term_default_archive_file_stem
      MimeCategory.APK -> R.string.term_default_apk_file_stem
      MimeCategory.TEXT -> R.string.term_default_text_file_stem
      MimeCategory.GENERIC -> R.string.term_default_generic_file_stem
    }
