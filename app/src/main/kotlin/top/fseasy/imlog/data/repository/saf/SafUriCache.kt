package top.fseasy.imlog.data.repository.saf

import android.net.Uri
import android.util.LruCache
import javax.inject.Inject
import javax.inject.Singleton

/** SAF 目录与文件 URI 的线程安全内存缓存。 拆开目录缓存与文件缓存，防止大量文件访问把高频复用的父目录 URI 挤出缓存。 */
@Singleton
internal class SafUriCache @Inject constructor() {

  private val dirUriCache = LruCache<String, Uri>(64)
  private val fileUriCache = LruCache<String, Uri>(256)

  fun get(
      rootTreeUri: Uri,
      segments: List<String>,
      upToIndex: Int,
      expectDirectory: Boolean?,
  ): Uri? {
    val key = buildKey(rootTreeUri, segments, upToIndex)
    return when (expectDirectory) {
      true -> dirUriCache[key]
      false -> fileUriCache[key]
      null -> fileUriCache[key] ?: dirUriCache[key]
    }
  }

  fun put(
      rootTreeUri: Uri,
      segments: List<String>,
      upToIndex: Int,
      uri: Uri,
      isDirectory: Boolean,
  ) {
    val key = buildKey(rootTreeUri, segments, upToIndex)
    if (isDirectory) {
      dirUriCache.put(key, uri)
    } else {
      fileUriCache.put(key, uri)
    }
  }

  fun remove(
      rootTreeUri: Uri,
      segments: List<String>,
      upToIndex: Int,
      expectDirectory: Boolean?,
  ) {
    val key = buildKey(rootTreeUri, segments, upToIndex)
    when (expectDirectory) {
      true -> dirUriCache.remove(key)
      false -> fileUriCache.remove(key)
      null -> {
        fileUriCache.remove(key)
        dirUriCache.remove(key)
      }
    }
  }

  /** 切换或重置某个共享存储根目录时，清理该根目录下的旧缓存。 */
  fun invalidateRoot(rootTreeUri: Uri) {
    val prefix = "${rootTreeUri}$KEY_ROOT_SEPARATOR"
    dirUriCache.snapshot().keys.forEach { key ->
      if (key.startsWith(prefix)) dirUriCache.remove(key)
    }
    fileUriCache.snapshot().keys.forEach { key ->
      if (key.startsWith(prefix)) fileUriCache.remove(key)
    }
  }

  fun clear() {
    dirUriCache.evictAll()
    fileUriCache.evictAll()
  }

  private fun buildKey(
      rootTreeUri: Uri,
      segments: List<String>,
      upToIndex: Int,
  ): String = buildString {
    append(rootTreeUri.toString()).append(KEY_ROOT_SEPARATOR)
    for (idx in 0..upToIndex) {
      if (idx > 0) append('/')
      append(segments[idx])
    }
  }

  private companion object {
    const val KEY_ROOT_SEPARATOR = "::"
  }
}
