package top.fseasy.imlog.data.mapper

import android.content.ContentResolver
import android.net.Uri
import android.os.Parcel
import androidx.core.net.toUri
import kotlinx.parcelize.Parceler
import top.fseasy.imlog.domain.model.UriStr

/**
 * 校验并解析为通用合法 [Uri]（非空白、含有效 scheme 与内容），不合法返回 `null`。
 *
 * Pure CPU. No exception.
 */
fun UriStr?.toValidUriOrNull(): Uri? {
  val raw = this?.value
  if (raw.isNullOrBlank()) return null
  val uri = raw.toUri()
  return uri.takeIf { !it.scheme.isNullOrBlank() && !it.schemeSpecificPart.isNullOrBlank() }
}

/**
 * 校验并解析为当前支持的 [Uri]（仅允许有效的 `content://` (SAF/MediaStore) 或 `file://`），否则返回 `null`。
 *
 * Pure CPU. No exception.
 */
fun UriStr?.toSupportedUriOrNull(): Uri? {
  val uri = toValidUriOrNull() ?: return null
  return when (uri.scheme) {
    ContentResolver.SCHEME_CONTENT -> uri.takeIf { !it.authority.isNullOrBlank() }
    ContentResolver.SCHEME_FILE -> uri.takeIf { !it.path.isNullOrBlank() }
    else -> null
  }
}

/**
 * 仅做轻量包装（同 androidx.core.net.toUri），不校验合法性；可空调用直接用 `uriStr?.toUri()`。
 *
 * Pure CPU.
 */
fun UriStr.toUri(): Uri = value.toUri()

fun Uri.toUriStr(): UriStr = UriStr(this.toString())

object UriStrParceler : Parceler<UriStr> {
  override fun create(parcel: Parcel): UriStr = UriStr(parcel.readString()!!)

  override fun UriStr.write(parcel: Parcel, flags: Int) = parcel.writeString(this.value)
}
