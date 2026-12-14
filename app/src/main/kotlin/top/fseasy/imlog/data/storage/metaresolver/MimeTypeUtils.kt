package top.fseasy.imlog.data.storage.metaresolver

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 查询 MimeType. 暴露出分层次查询的接口：
 * 1. 按文件名扩展
 * 2. 按 index 信息 (仅 Uri) + 1
 * 3. 1, 2 + 打开文件流探测
 */
object MimeTypeUtils {

  private const val DEFAULT_MIME_TYPE = "application/octet-stream"
  private const val HEADER_PEEK_BYTES = 12

  fun getErrorDefaultMimeType(): String = DEFAULT_MIME_TYPE

  // ==========================================
  // Tier 1: Pure String (Zero I/O)
  // ==========================================

  /** 根据文件名或路径字符串推断 MIME Type（不触碰文件系统）。 若无法识别或仅映射为通用占位 `application/octet-stream`，返回 `null`。 */
  fun getMimeTypeFromFilenameOrNull(filename: String): String? {
    val ext = extractExtensionFromFilename(filename) ?: return null
    return syncGetMimeTypeFromExtension(ext)
  }

  // ==========================================
  // Tier 2: Index-only (No Content Stream / Cloud-safe)
  // ==========================================

  /**
   * 仅通过索引与轻量属性解析 [uri] 的 MIME Type，**严格不打开文件内容流**（不会触发云端文件下载）。
   *
   * 优先级：
   * 1. 已查到的有效 [queriedMimeType]
   * 2. [ContentResolver.getType]（覆盖 FileProvider / 仅在 getType 中返回类型的第三方 Provider）
   * 3. [displayName] 文件扩展名
   * 4. [uri] 末尾路径扩展名
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   */
  suspend fun queryMimeTypeIndexOnlyOrNull(
      context: Context,
      uri: Uri,
      queriedMimeType: String? = null,
      displayName: String? = null,
  ): String? =
      withContext(Dispatchers.IO) {
        normalizeMimeTypeOrNull(queriedMimeType)?.let {
          return@withContext it
        }

        if (uri.scheme != ContentResolver.SCHEME_FILE) {
          val providerType =
              try {
                context.contentResolver.getType(uri)
              } catch (e: Exception) {
                if (e is CancellationException) throw e
                null
              }
          normalizeMimeTypeOrNull(providerType)?.let {
            return@withContext it
          }
        }

        displayName?.let(::getMimeTypeFromFilenameOrNull)?.let {
          return@withContext it
        }

        extractExtensionFromUri(uri)?.let(::syncGetMimeTypeFromExtension)
      }

  // ==========================================
  // Tier 3: Full Probe (File / Stream Header Magic Bytes)
  // ==========================================

  /**
   * 获取本地 [file] 的 MIME Type，无法识别时兜底返回 `application/octet-stream`。 Main-thread safe: 内部已切至
   * [Dispatchers.IO]。
   */
  suspend fun readMimeType(file: File): String = readMimeTypeOrNull(file) ?: DEFAULT_MIME_TYPE

  /**
   * 获取本地 [file] 的 MIME Type（扩展名 -> 文件头魔数）；无法识别或为占位类型时返回 `null`。 Main-thread safe: 内部已切至
   * [Dispatchers.IO]。
   */
  suspend fun readMimeTypeOrNull(file: File): String? =
      withContext(Dispatchers.IO) {
        if (!file.exists() || file.isDirectory) return@withContext null

        // 1. 扩展名（已过滤 application/octet-stream，因此 .bin 会继续走魔数探测）
        getMimeTypeFromFilenameOrNull(file.name)?.let {
          return@withContext it
        }

        // 2. 文件头魔数
        syncGetMimeTypeFromStream { FileInputStream(file) }
      }

  /**
   * 尽全力获取 [uri] 的 MIME Type，无法识别时兜底返回 `application/octet-stream`。 Main-thread safe: 内部已切至
   * [Dispatchers.IO]。
   */
  suspend fun readMimeType(
      context: Context,
      uri: Uri,
      knownDisplayName: String? = null,
  ): String = readMimeTypeOrNull(context, uri, knownDisplayName) ?: DEFAULT_MIME_TYPE

  /**
   * 尽全力获取 [uri] 的 MIME Type（索引/扩展名 -> 打开流探测魔数）；无法识别时返回 `null`。
   *
   * parse in following steps:
   *
   * 1. 索引
   * 2. 扩展名
   * 3. 打开流探测魔数
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   */
  suspend fun readMimeTypeOrNull(
      context: Context,
      uri: Uri,
      knownDisplayName: String? = null,
  ): String? =
      withContext(Dispatchers.IO) {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
          val file = uri.path?.let(::File) ?: return@withContext null
          return@withContext readMimeTypeOrNull(file)
        }

        // 1. 先走无流开销的索引与扩展名查询
        queryMimeTypeIndexOnlyOrNull(
                context = context,
                uri = uri,
                displayName = knownDisplayName,
            )
            ?.let {
              return@withContext it
            }

        // 2. 兜底打开文件流读取魔数
        syncGetMimeTypeFromStream { context.contentResolver.openInputStream(uri) }
      }

  // ==========================================
  // Internal Helpers
  // ==========================================

  private fun normalizeMimeTypeOrNull(mimeType: String?): String? {
    val trimmed = mimeType?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return trimmed.takeUnless { it.equals(DEFAULT_MIME_TYPE, ignoreCase = true) }
  }

  private fun syncGetMimeTypeFromExtension(extension: String): String? {
    if (extension.isEmpty()) return null
    val lowerExt = extension.lowercase()
    val resolved =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(lowerExt)
            ?: syncGetFallbackMimeType(lowerExt)
    return normalizeMimeTypeOrNull(resolved)
  }

  private fun extractExtensionFromFilename(filename: String): String? {
    val cleanName = filename.substringAfterLast('/').substringAfterLast('\\')
    val dotIndex = cleanName.lastIndexOf('.')
    if (dotIndex <= 0 || dotIndex == cleanName.lastIndex) return null
    return cleanName.substring(dotIndex + 1).lowercase()
  }

  private fun extractExtensionFromUri(uri: Uri): String? {
    val lastSegment = uri.lastPathSegment
    if (!lastSegment.isNullOrEmpty()) {
      extractExtensionFromFilename(lastSegment)?.let {
        return it
      }
    }
    return MimeTypeMap.getFileExtensionFromUrl(uri.toString())
        .takeIf { it.isNotEmpty() }
        ?.lowercase()
  }

  private fun syncGetMimeTypeFromStream(openStream: () -> InputStream?): String? {
    return try {
      openStream()?.use { input ->
        val header = ByteArray(HEADER_PEEK_BYTES)
        var totalRead = 0
        while (totalRead < header.size) {
          val read = input.read(header, totalRead, header.size - totalRead)
          if (read <= 0) break
          totalRead += read
        }
        if (totalRead >= 4) {
          syncGetMimeTypeFromHeaderBytes(header, totalRead)
        } else {
          null
        }
      }
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      null
    }
  }

  private fun syncGetMimeTypeFromHeaderBytes(header: ByteArray, bytesRead: Int): String? {
    return when {
      // RIFF Containers (WAV, WEBP)
      header.startsWith(0, b("RIFF")) && bytesRead >= 12 -> {
        when {
          header.startsWith(8, b("WAVE")) -> "audio/wav"
          header.startsWith(8, b("WEBP")) -> "image/webp"
          else -> null
        }
      }

      header.startsWith(0, b("BM")) -> "image/bmp"
      header.startsWith(0, b("GIF8")) -> "image/gif"
      header.startsWith(0, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())) -> "image/jpeg"
      header.startsWith(
          0,
          byteArrayOf(0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte()),
      ) -> "image/png"
      header.startsWith(0, b("%PDF")) -> "application/pdf"
      header.startsWith(0, b("PK\u0003\u0004")) -> "application/zip"
      header.startsWith(0, b("ID3")) -> "audio/mpeg"
      header.startsWith(0, b("fLaC")) -> "audio/flac"
      header.startsWith(0, b("OggS")) -> "audio/ogg"
      header.startsWith(
          0,
          byteArrayOf(0x1A.toByte(), 0x45.toByte(), 0xDF.toByte(), 0xA3.toByte()),
      ) -> "video/webm"

      // ISO Base Media File Format ("ftyp" at offset 4): MP4 / M4A / HEIC / AVIF
      bytesRead >= 8 && header.startsWith(4, b("ftyp")) -> resolveFtypMimeType(header, bytesRead)

      else -> null
    }
  }

  private fun resolveFtypMimeType(header: ByteArray, bytesRead: Int): String {
    if (bytesRead < 12) return "video/mp4"
    return when {
      header.startsWith(8, b("M4A ")) || header.startsWith(8, b("M4B ")) -> "audio/mp4"
      header.startsWith(8, b("heic")) ||
          header.startsWith(8, b("heix")) ||
          header.startsWith(8, b("heim")) ||
          header.startsWith(8, b("heis")) -> "image/heic"
      header.startsWith(8, b("mif1")) || header.startsWith(8, b("msf1")) -> "image/heif"
      header.startsWith(8, b("avif")) || header.startsWith(8, b("avis")) -> "image/avif"
      header.startsWith(8, b("3gp")) -> "video/3gpp"
      else -> "video/mp4"
    }
  }

  private fun syncGetFallbackMimeType(extension: String): String? {
    return when (extension) {
      "webp" -> "image/webp"
      "heic" -> "image/heic"
      "heif" -> "image/heif"
      "avif" -> "image/avif"
      "m4a" -> "audio/mp4"
      "m4v" -> "video/mp4"
      "mkv" -> "video/x-matroska"
      "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
      "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
      "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
      else -> null
    }
  }

  private fun b(str: String): ByteArray = str.toByteArray(StandardCharsets.US_ASCII)

  private fun ByteArray.startsWith(offset: Int, prefix: ByteArray): Boolean {
    if (this.size - offset < prefix.size) return false
    for (i in prefix.indices) {
      if (this[offset + i] != prefix[i]) return false
    }
    return true
  }
}
