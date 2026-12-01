package top.fseasy.imlog.data.util

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.LruCache
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.domain.model.FileDeleteResult

sealed interface FindUriResult {
  data class Success(val uri: Uri) : FindUriResult

  data object NotFound : FindUriResult

  sealed interface Error : FindUriResult {
    val cause: Throwable

    data class PermissionDenied(override val cause: SecurityException) : Error

    data class Unexpected(override val cause: Throwable) : Error
  }
}

sealed interface EnsureUriResult {
  data class Success(val uri: Uri) : EnsureUriResult

  sealed interface Error : EnsureUriResult {
    val cause: Throwable

    data class PermissionDenied(override val cause: SecurityException) : Error

    data class Unexpected(override val cause: Throwable) : Error
  }
}

object UriPathUtil {

  // 拆开目录缓存与文件缓存，防止大量文件访问把高频复用的父目录 URI 挤出缓存
  private val dirUriCache = LruCache<String, Uri>(64)
  private val fileUriCache = LruCache<String, Uri>(256)

  // 按 rootTreeUri 分锁：不同存储根互不阻塞，同一存储根下的创建操作串行化，防止并发产生 xxx(1)
  private val createMutexes = ConcurrentHashMap<String, Mutex>()

  private sealed interface EnsureTarget {
    data object Directory : EnsureTarget

    data class File(val mimeType: String) : EnsureTarget
  }

  private sealed interface WalkResult {
    data class Matched(val deepestUri: Uri, val matchedCount: Int) : WalkResult

    data class TypeConflict(val segment: String, val existingIsDirectory: Boolean) : WalkResult
  }

  private sealed interface FindChildResult {
    data class Found(val uri: Uri, val isDirectory: Boolean?) : FindChildResult

    data object NotFound : FindChildResult

    data class TypeConflict(val name: String, val existingIsDirectory: Boolean) : FindChildResult
  }

  /** Run in IO thread. Swallow all exceptions except CancellationException. */
  suspend fun deleteUri(context: Context, uri: Uri): FileDeleteResult =
      withContext(Dispatchers.IO) {
        val result =
            when (uri.scheme) {
              ContentResolver.SCHEME_CONTENT -> {
                try {
                  val rowsDeleted = context.contentResolver.delete(uri, null, null)
                  if (rowsDeleted > 0) FileDeleteResult.Success else FileDeleteResult.FileNotExist
                } catch (securityException: SecurityException) {
                  Timber.d(securityException, "Delete uri $uri failed on securityException")
                  FileDeleteResult.Error(securityException)
                } catch (e: CancellationException) {
                  throw e
                } catch (e: Exception) {
                  Timber.d(e, "Delete uri $uri failed")
                  FileDeleteResult.Error(e)
                }
              }

              ContentResolver.SCHEME_FILE -> {
                try {
                  val path = uri.path
                  if (path != null) {
                    syncDeleteFile(File(path))
                  } else {
                    FileDeleteResult.Error(
                        IllegalStateException("Uri [$uri] is invalid, no path found"),
                    )
                  }
                } catch (e: CancellationException) {
                  throw e
                } catch (e: Exception) {
                  Timber.d(e, "Delete `file://` schema uri [$uri] failed")
                  FileDeleteResult.Error(e)
                }
              }

              else ->
                  FileDeleteResult.Error(
                      IllegalStateException(
                          "Uri [$uri] is invalid, neither `content://` nor `file://`",
                      ),
                  )
            }

        if (result is FileDeleteResult.Success) {
          evictUriFromCache(uri)
        }
        result
      }

  /**
   * Find uri for given subDirs / file path. Can't distinguish whether the leaf is a file or dir.
   * Lock-free, runs on IO dispatcher.
   */
  suspend fun findSAFUri(
      context: Context,
      rootTreeUri: Uri,
      relativePathSegments: List<String>,
  ): FindUriResult =
      withContext(Dispatchers.IO) {
        validateSegments(relativePathSegments)?.let { error ->
          return@withContext FindUriResult.Error.Unexpected(error)
        }

        try {
          if (relativePathSegments.isEmpty()) {
            val rootDocUri = toQueryableDocumentUri(rootTreeUri)
            return@withContext if (checkSAFUriAccessibleOrThrow(context, rootDocUri)) {
              FindUriResult.Success(rootDocUri)
            } else {
              FindUriResult.NotFound
            }
          }

          when (
              val walked =
                  walkExistingPrefix(
                      context = context,
                      rootTreeUri = rootTreeUri,
                      segments = relativePathSegments,
                      expectLeafDirectory = null,
                  )
          ) {
            is WalkResult.Matched -> {
              if (walked.matchedCount == relativePathSegments.size) {
                FindUriResult.Success(walked.deepestUri)
              } else {
                FindUriResult.NotFound
              }
            }
            // 中间路径段其实是普通文件而不是目录时，目标子路径逻辑上不存在
            is WalkResult.TypeConflict -> FindUriResult.NotFound
          }
        } catch (e: SecurityException) {
          Timber.e(e, "Find SAF uri permission denied")
          FindUriResult.Error.PermissionDenied(e)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.e(e, "Find SAF uri failed")
          FindUriResult.Error.Unexpected(e)
        }
      }

  /**
   * Check whether target path exists and is accessible. Note: returns false on IO/permission
   * errors; use [findSAFUri] if you need to distinguish [FindUriResult.NotFound] from
   * [FindUriResult.Error].
   */
  suspend fun exists(
      context: Context,
      rootTreeUri: Uri,
      relativePathSegments: List<String>?,
  ): Boolean =
      when (
          val result =
              findSAFUri(
                  context = context,
                  rootTreeUri = rootTreeUri,
                  relativePathSegments = relativePathSegments.orEmpty(),
              )
      ) {
        is FindUriResult.Success -> true
        is FindUriResult.NotFound -> false
        is FindUriResult.Error -> {
          Timber.w(result.cause, "findSAFUri error in exists")
          false
        }
      }

  /**
   * Find or create uri for the given relative file path. Runs on IO dispatcher.
   *
   * @param relativePathSegments must not be empty; last segment is the file name.
   * @param fileMimeType valid MIME type matching the file extension.
   */
  suspend fun ensureSAFFileUri(
      context: Context,
      rootTreeUri: Uri,
      relativePathSegments: List<String>,
      fileMimeType: String,
  ): EnsureUriResult {
    if (relativePathSegments.isEmpty()) {
      return EnsureUriResult.Error.Unexpected(
          IllegalArgumentException("relativePathSegments cannot be empty for file"),
      )
    }
    return ensureSAFUri(
        context = context,
        rootTreeUri = rootTreeUri,
        segments = relativePathSegments,
        target = EnsureTarget.File(fileMimeType),
    )
  }

  /**
   * Find or create uri for given sub-directories. Runs on IO dispatcher.
   *
   * @param relativePathSegments directory path segments.
   */
  suspend fun ensureSAFDirectoryUri(
      context: Context,
      rootTreeUri: Uri,
      relativePathSegments: List<String>,
  ): EnsureUriResult =
      ensureSAFUri(
          context = context,
          rootTreeUri = rootTreeUri,
          segments = relativePathSegments,
          target = EnsureTarget.Directory,
      )

  private suspend fun ensureSAFUri(
      context: Context,
      rootTreeUri: Uri,
      segments: List<String>,
      target: EnsureTarget,
  ): EnsureUriResult =
      withContext(Dispatchers.IO) {
        validateSegments(segments)?.let { error ->
          return@withContext EnsureUriResult.Error.Unexpected(error)
        }

        mutexFor(rootTreeUri).withLock {
          try {
            if (segments.isEmpty()) {
              val rootDocUri = toQueryableDocumentUri(rootTreeUri)
              return@withLock if (checkSAFUriAccessibleOrThrow(context, rootDocUri)) {
                EnsureUriResult.Success(rootDocUri)
              } else {
                EnsureUriResult.Error.Unexpected(
                    IllegalStateException("Root tree uri is invalid or inaccessible: $rootTreeUri"),
                )
              }
            }

            val prefixKeys = buildPrefixKeys(rootTreeUri, segments)

            // 1. 锁内优先复用缓存并沿路径向下查找已存在节点
            val walked =
                when (
                    val result =
                        walkExistingPrefix(
                            context = context,
                            rootTreeUri = rootTreeUri,
                            segments = segments,
                            expectLeafDirectory = target is EnsureTarget.Directory,
                            prefixKeys = prefixKeys,
                        )
                ) {
                  is WalkResult.Matched -> result
                  is WalkResult.TypeConflict -> {
                    val existingType = if (result.existingIsDirectory) "directory" else "file"
                    return@withLock EnsureUriResult.Error.Unexpected(
                        IllegalStateException(
                            "Path conflict at '${result.segment}': already exists as a $existingType",
                        ),
                    )
                  }
                }

            if (walked.matchedCount == segments.size) {
              return@withLock EnsureUriResult.Success(walked.deepestUri)
            }

            // 2. 从首个缺失的节点开始逐级创建
            var currentUri = walked.deepestUri
            val resolver = context.contentResolver

            for (i in walked.matchedCount until segments.size) {
              val nodeName = segments[i]
              val isDir = (i < segments.lastIndex) || (target is EnsureTarget.Directory)
              val targetMimeType =
                  if (isDir) {
                    DocumentsContract.Document.MIME_TYPE_DIR
                  } else {
                    (target as EnsureTarget.File).mimeType
                  }

              currentUri =
                  DocumentsContract.createDocument(
                      resolver,
                      currentUri,
                      targetMimeType,
                      nodeName,
                  )
                      ?: return@withLock EnsureUriResult.Error.Unexpected(
                          IllegalStateException(
                              "Failed to create ${if (isDir) "directory" else "file"}: $nodeName",
                          ),
                      )

              putCachedUri(prefixKeys[i], currentUri, isDirectory = isDir)
            }

            EnsureUriResult.Success(currentUri)
          } catch (e: SecurityException) {
            Timber.e(e, "Ensure SAF uri permission denied")
            EnsureUriResult.Error.PermissionDenied(e)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Timber.e(e, "Ensure SAF uri failed")
            EnsureUriResult.Error.Unexpected(e)
          }
        }
      }

  /** 共享路径遍历逻辑：先逆向查缓存找到最深有效节点，再向下用 findChild 尽可能匹配已存在节点。 发生权限/Provider 异常时直接向上抛出，避免误判。 */
  private fun walkExistingPrefix(
      context: Context,
      rootTreeUri: Uri,
      segments: List<String>,
      expectLeafDirectory: Boolean?,
      prefixKeys: List<String> = buildPrefixKeys(rootTreeUri, segments),
  ): WalkResult {
    var currentUri = toQueryableDocumentUri(rootTreeUri)
    var startIndex = 0

    // 1. 逆向查缓存，命中有效节点即可跳过前面的层级
    for (i in segments.indices.reversed()) {
      val expectDir = if (i < segments.lastIndex) true else expectLeafDirectory
      val key = prefixKeys[i]
      val cachedUri = getCachedUri(key, expectDir) ?: continue

      if (checkSAFUriAccessibleOrThrow(context, cachedUri)) {
        currentUri = cachedUri
        startIndex = i + 1
        break
      } else {
        removeCachedUri(key, expectDir)
      }
    }

    if (startIndex == segments.size) {
      return WalkResult.Matched(currentUri, segments.size)
    }

    // 2. 从最近的有效父节点向下查找
    for (i in startIndex until segments.size) {
      val expectDir = if (i < segments.lastIndex) true else expectLeafDirectory
      when (val found = findChild(context, currentUri, segments[i], expectDir)) {
        is FindChildResult.Found -> {
          currentUri = found.uri
          if (found.isDirectory != null) {
            putCachedUri(prefixKeys[i], found.uri, isDirectory = found.isDirectory)
          }
        }
        is FindChildResult.NotFound -> return WalkResult.Matched(currentUri, i)
        is FindChildResult.TypeConflict -> {
          return WalkResult.TypeConflict(
              segment = found.name,
              existingIsDirectory = found.existingIsDirectory,
          )
        }
      }
    }

    return WalkResult.Matched(currentUri, segments.size)
  }

  /** 在 parentUri 下查找名为 displayName 的子节点。 注意：不在这里吞掉 query 异常，防止查询失败被误判为“不存在”而触发重复创建 xxx(1)。 */
  private fun findChild(
      context: Context,
      parentUri: Uri,
      displayName: String,
      expectDirectory: Boolean?,
  ): FindChildResult {
    val resolver = context.contentResolver
    val childrenUri =
        DocumentsContract.buildChildDocumentsUriUsingTree(
            parentUri,
            DocumentsContract.getDocumentId(parentUri),
        )

    val projection =
        arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

    return resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
      val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

      if (idIndex == -1 || nameIndex == -1) return@use FindChildResult.NotFound

      var caseInsensitiveMatch: FindChildResult.Found? = null
      var typeConflict: FindChildResult.TypeConflict? = null

      while (cursor.moveToNext()) {
        val name = cursor.getString(nameIndex) ?: continue
        val hasMime = mimeIndex != -1
        val isDir: Boolean? =
            if (hasMime) {
              cursor.getString(mimeIndex) == DocumentsContract.Document.MIME_TYPE_DIR
            } else {
              expectDirectory
            }

        // 类型不匹配时记录潜在冲突并继续向后找（兼容极少数允许同名不同类型共存的云盘 Provider）
        if (expectDirectory != null && hasMime && isDir != expectDirectory) {
          if (typeConflict == null && name.equals(displayName, ignoreCase = true)) {
            typeConflict = FindChildResult.TypeConflict(name, existingIsDirectory = isDir == true)
          }
          continue
        }

        val docId = cursor.getString(idIndex) ?: continue
        if (name == displayName) {
          return@use FindChildResult.Found(
              uri = DocumentsContract.buildDocumentUriUsingTree(parentUri, docId),
              isDirectory = isDir,
          )
        }

        // 兼容 Android 共享存储大小写不敏感特性，记录首个忽略大小写匹配作为兜底
        if (caseInsensitiveMatch == null && name.equals(displayName, ignoreCase = true)) {
          caseInsensitiveMatch =
              FindChildResult.Found(
                  uri = DocumentsContract.buildDocumentUriUsingTree(parentUri, docId),
                  isDirectory = isDir,
              )
        }
      }

      caseInsensitiveMatch ?: typeConflict ?: FindChildResult.NotFound
    } ?: FindChildResult.NotFound
  }

  /**
   * 校验 SAF Document URI 是否存在且可访问。 显式放行 [CancellationException] 与 [SecurityException]，确保权限失效不被静默吞掉。
   */
  private fun checkSAFUriAccessibleOrThrow(context: Context, uri: Uri): Boolean {
    return try {
      val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        cursor.count > 0
      } ?: false
    } catch (e: CancellationException) {
      throw e
    } catch (e: SecurityException) {
      throw e
    } catch (e: Exception) {
      Timber.i(e, "Validate SAF uri failed: $uri")
      false
    }
  }

  private fun validateSegments(segments: List<String>): IllegalArgumentException? {
    segments.forEachIndexed { index, segment ->
      if (
          segment.isBlank() ||
              segment == "." ||
              segment == ".." ||
              segment.contains('/') ||
              segment.contains('\\') ||
              segment.contains('\u0000')
      ) {
        return IllegalArgumentException(
            "Invalid path segment at index $index: '$segment' in $segments",
        )
      }
    }
    return null
  }

  private fun mutexFor(rootTreeUri: Uri): Mutex =
      createMutexes.getOrPut(rootTreeUri.toString()) { Mutex() }

  private fun buildPrefixKeys(rootTreeUri: Uri, segments: List<String>): List<String> {
    if (segments.isEmpty()) return emptyList()
    val prefix = StringBuilder(rootTreeUri.toString()).append("::")
    return List(segments.size) { index ->
      if (index > 0) prefix.append('/')
      prefix.append(segments[index])
      prefix.toString()
    }
  }

  private fun getCachedUri(key: String, expectDirectory: Boolean?): Uri? =
      when (expectDirectory) {
        true -> dirUriCache[key]
        false -> fileUriCache[key]
        null -> fileUriCache[key] ?: dirUriCache[key]
      }

  private fun putCachedUri(key: String, uri: Uri, isDirectory: Boolean) {
    if (isDirectory) {
      dirUriCache.put(key, uri)
    } else {
      fileUriCache.put(key, uri)
    }
  }

  private fun removeCachedUri(key: String, expectDirectory: Boolean?) {
    when (expectDirectory) {
      true -> dirUriCache.remove(key)
      false -> fileUriCache.remove(key)
      null -> {
        fileUriCache.remove(key)
        dirUriCache.remove(key)
      }
    }
  }

  private fun evictUriFromCache(uri: Uri) {
    val deletedDirKeys = mutableListOf<String>()
    dirUriCache.snapshot().forEach { (key, cached) ->
      if (cached == uri) {
        deletedDirKeys += key
        dirUriCache.remove(key)
      }
    }
    fileUriCache.snapshot().forEach { (key, cached) ->
      if (cached == uri || deletedDirKeys.any { key.startsWith("$it/") }) {
        fileUriCache.remove(key)
      }
    }
    if (deletedDirKeys.isNotEmpty()) {
      dirUriCache.snapshot().keys.forEach { key ->
        if (deletedDirKeys.any { key.startsWith("$it/") }) {
          dirUriCache.remove(key)
        }
      }
    }
  }

  /**
   * 仅当 uri 为只有 `tree/<treeId>` 两段的原始 Tree URI 时才转换为可 query 的 Document URI， 避免将已带有
   * `/document/<childId>` 的子文件 URI 误还原成根目录 URI。
   */
  private fun toQueryableDocumentUri(uri: Uri): Uri {
    val segments = uri.pathSegments
    val isRawTreeUri =
        uri.scheme == ContentResolver.SCHEME_CONTENT && segments.size == 2 && segments[0] == "tree"
    return if (isRawTreeUri) {
      DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
    } else {
      uri
    }
  }
}
