package top.fseasy.imlog.domain.media

/**
 * Android MediaItem support this; Coil support this.
 *
 * @param value
 *     - in android, it should be the result of `android.net.Uri.toString()`. Uri can be SAF
 *       `content://...` or `file:///xxx` type.
 */
@JvmInline value class MediaUri(val value: String)
