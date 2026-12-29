package top.fseasy.imlog.features.share

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import androidx.core.content.IntentCompat
import top.fseasy.imlog.domain.model.UriStr

internal data class IncomingShare(val images: List<UriStr>, val text: String)

internal fun Context.readShare(intent: Intent): IncomingShare? = try {
  val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
  val clip = intent.clipData
  val multiple = intent.action == Intent.ACTION_SEND_MULTIPLE
  if (!multiple && intent.type == "text/plain" && !intent.hasExtra(Intent.EXTRA_STREAM)) {
    val body = text.ifBlank { clip?.getItemAt(0)?.text?.toString().orEmpty() }
    body.takeIf { it.isNotBlank() }?.let { IncomingShare(emptyList(), it) }
  } else {
    require(intent.type?.startsWith("image/") == true)
    val uris = when {
      !intent.hasExtra(Intent.EXTRA_STREAM) -> {
        requireNotNull(clip)
        List(clip.itemCount) { requireNotNull(clip.getItemAt(it).uri) }
      }
      multiple -> requireNotNull(
          IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
      )
      else -> listOf(requireNotNull(
          IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
      ))
    }
    require(uris.isNotEmpty() && (multiple || uris.size == 1))
    val images = uris.map { uri ->
      require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
      require(uri.authority?.substringAfterLast('@') != "$packageName.fileprovider")
      require(
          checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
              PackageManager.PERMISSION_GRANTED
      )
      UriStr(uri.toString())
    }
    IncomingShare(images, text)
  }
} catch (_: RuntimeException) {
  // Invalid or unparcelable extras from another app.
  null
}
