package top.fseasy.imlog.data.storage.saf

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers

/**
 * SAF Tree URI 路径解析与节点创建器：
 * 1. 基于 `rootTreeUri + relativePathSegments` 解析或构建实际的 Document URI；
 * 2. 通过按根目录分粒度的互斥锁串行化创建操作，避免并发创建产生 `xxx (1)`；
 * 3. 若 Provider 因非法字符或跨应用竞态改名，在 [EnsureUriResult.Success] 中返回真实落盘路径段。
 *
 * 使用了一个 cache, 用来加速 uri 的构建。
 *
 * 注意 SAF 的特性：如果给定的 path 里有非法字符或者与已有文件重名，那么强制创建的话，它内部自动会对文件做处理——重命名最终的文件。 随意针对这种情况，会对 create
 * 的结果，返回一个实际创建的 path
 */
@Singleton
internal class SafTreeUriResolver
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val cache: SafUriCache,
) {

  // 按 rootTreeUri 分锁：不同存储根互不阻塞，同一存储根下的创建操作串行化
  private val createMutexes = ConcurrentHashMap<String, Mutex>()

  private sealed interface EnsureTarget {
    data object Directory : EnsureTarget

    data class File(val mimeType: String) : EnsureTarget
  }

  private sealed interface WalkResult {
    data class Matched(
        val deepestUri: Uri,
        val matchedCount: Int,
        val actualMatchedSegments: List<String>,
    ) : WalkResult

    data class TypeConflict(
        val segment: String,
        val existingIsDirectory: Boolean,
    ) : WalkResult
  }

  /**
   * 查找给定相对路径对应的 SAF Document URI（不区分叶子是文件还是目录，无锁）。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException
   */
  suspend fun findUri(
      rootTreeUri: Uri,
      relativePathSegments: List<String>,
  ): FindUriResult =
      withContext(Dispatchers.IO) {
        validateSegments(relativePathSegments)?.let { error ->
          return@withContext FindUriResult.Error.Unexpected(error)
        }

        val resolver = context.contentResolver
        try {
          if (relativePathSegments.isEmpty()) {
            val rootDocUri = SafDocumentQueries.toQueryableDocumentUri(rootTreeUri)
            return@withContext if (
                SafDocumentQueries.checkAccessibleOrThrow(resolver, rootDocUri)
            ) {
              FindUriResult.Success(rootDocUri)
            } else {
              FindUriResult.NotFound
            }
          }

          when (
              val walked =
                  walkExistingPrefix(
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
          KermitLoggers.storage.e(e) { "Find SAF uri permission denied" }
          FindUriResult.Error.PermissionDenied(e)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          KermitLoggers.storage.e(e) { "Find SAF uri failed" }
          FindUriResult.Error.Unexpected(e)
        }
      }

  /**
   * 检查目标路径是否存在且可访问（IO/权限异常时返回 `false`，需要区分错误请使用 [findUri]）。
   *
   * Main-thread safe: 内部已切至 [Dispatchers.IO]。
   *
   * @throws CancellationException
   */
  suspend fun exists(
      rootTreeUri: Uri,
      relativePathSegments: List<String>?,
  ): Boolean =
      when (val result = findUri(rootTreeUri, relativePathSegments.orEmpty())) {
        is FindUriResult.Success -> true
        is FindUriResult.NotFound -> false
        is FindUriResult.Error -> {
          KermitLoggers.storage.w(result.cause) { "findUri error in exists" }
          false
        }
      }

  /** 查找或创建给定相对路径对应的文件 URI。 适用于“确定要复用/覆盖固定文件名”的场景（如 marker 文件、头像等）。 */
  suspend fun ensureFileUri(
      rootTreeUri: Uri,
      relativePathSegments: List<String>,
      fileMimeType: String,
  ): EnsureUriResult {
    if (relativePathSegments.isEmpty()) {
      return EnsureUriResult.Error.Unexpected(
          IllegalArgumentException("relativePathSegments cannot be empty for file"),
      )
    }
    return ensureUri(
        rootTreeUri = rootTreeUri,
        segments = relativePathSegments,
        target = EnsureTarget.File(fileMimeType),
        createLeafAlways = false,
    )
  }

  /**
   * 确保父目录存在，并强制新建唯一叶子文件（跳过叶子查重）。 适用于不能覆盖已有同名文件的场景；若重名，SAF 会自动生成 `xxx (1).ext` 并在
   * [EnsureUriResult.Success.actualDisplayName] 返回真实文件名。
   */
  suspend fun createUniqueFileUri(
      rootTreeUri: Uri,
      relativePathSegments: List<String>,
      fileMimeType: String,
  ): EnsureUriResult {
    if (relativePathSegments.isEmpty()) {
      return EnsureUriResult.Error.Unexpected(
          IllegalArgumentException("relativePathSegments cannot be empty for file"),
      )
    }
    return ensureUri(
        rootTreeUri = rootTreeUri,
        segments = relativePathSegments,
        target = EnsureTarget.File(fileMimeType),
        createLeafAlways = true,
    )
  }

  /** 查找或逐级创建给定相对路径对应的目录 URI。 */
  suspend fun ensureDirectoryUri(
      rootTreeUri: Uri,
      relativePathSegments: List<String>,
  ): EnsureUriResult =
      ensureUri(
          rootTreeUri = rootTreeUri,
          segments = relativePathSegments,
          target = EnsureTarget.Directory,
          createLeafAlways = false,
      )

  /** 清除指定根目录下的缓存（如用户重新授权共享根目录时调用）。 */
  fun invalidateCache(rootTreeUri: Uri? = null) {
    if (rootTreeUri != null) cache.invalidateRoot(rootTreeUri) else cache.clear()
  }

  private suspend fun ensureUri(
      rootTreeUri: Uri,
      segments: List<String>,
      target: EnsureTarget,
      createLeafAlways: Boolean,
  ): EnsureUriResult =
      withContext(Dispatchers.IO) {
        validateSegments(segments)?.let { error ->
          return@withContext EnsureUriResult.Error.Unexpected(error)
        }

        val resolver = context.contentResolver
        mutexFor(rootTreeUri).withLock {
          try {
            val rootDocUri = SafDocumentQueries.toQueryableDocumentUri(rootTreeUri)
            if (segments.isEmpty()) {
              return@withLock if (SafDocumentQueries.checkAccessibleOrThrow(resolver, rootDocUri)) {
                EnsureUriResult.Success(rootDocUri, emptyList())
              } else {
                EnsureUriResult.Error.Unexpected(
                    IllegalStateException("Root tree uri is invalid or inaccessible: $rootTreeUri"),
                )
              }
            }

            // 当 createLeafAlways = true 时，只沿已有前缀查找父目录，叶子节点强制进入创建流程
            val walkSegments = if (createLeafAlways) segments.dropLast(1) else segments
            val walkExpectLeafDir =
                if (createLeafAlways) true else (target is EnsureTarget.Directory)

            val walked =
                if (walkSegments.isEmpty()) {
                  if (!SafDocumentQueries.checkAccessibleOrThrow(resolver, rootDocUri)) {
                    return@withLock EnsureUriResult.Error.Unexpected(
                        IllegalStateException(
                            "Root tree uri is invalid or inaccessible: $rootTreeUri",
                        ),
                    )
                  }
                  WalkResult.Matched(
                      deepestUri = rootDocUri,
                      matchedCount = 0,
                      actualMatchedSegments = emptyList(),
                  )
                } else {
                  when (
                      val result =
                          walkExistingPrefix(
                              rootTreeUri = rootTreeUri,
                              segments = walkSegments,
                              expectLeafDirectory = walkExpectLeafDir,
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
                }

            val actualSegments = segments.toMutableList()
            for (idx in 0 until walked.matchedCount) {
              actualSegments[idx] = walked.actualMatchedSegments[idx]
            }

            if (walked.matchedCount == segments.size) {
              return@withLock EnsureUriResult.Success(
                  uri = walked.deepestUri,
                  actualRelativeSegments = actualSegments,
              )
            }

            var currentUri = walked.deepestUri
            for (i in walked.matchedCount until segments.size) {
              val nodeName = segments[i]
              val isDir = (i < segments.lastIndex) || (target is EnsureTarget.Directory)
              val targetMimeType =
                  if (isDir) {
                    DocumentsContract.Document.MIME_TYPE_DIR
                  } else {
                    (target as EnsureTarget.File).mimeType
                  }

              var createdUri =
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

              var actualName = SafDocumentQueries.queryDisplayName(resolver, createdUri) ?: nodeName

              // 若中间目录/目标目录在创建时发生了改名（如跨 App 竞态产生了 "dir (1)"），尝试当场自愈
              if (isDir && actualName != nodeName) {
                val racedExisting =
                    SafDocumentQueries.findChild(
                        resolver = resolver,
                        parentUri = currentUri,
                        displayName = nodeName,
                        expectDirectory = true,
                    )
                if (racedExisting is FindChildResult.Found) {
                  try {
                    DocumentsContract.deleteDocument(resolver, createdUri)
                  } catch (e: CancellationException) {
                    throw e
                  } catch (e: Exception) {
                    KermitLoggers.storage.w(e) {
                      "Failed to delete redundant SAF dir: $createdUri"
                    }
                  }
                  createdUri = racedExisting.uri
                  actualName = racedExisting.actualName
                } else {
                  KermitLoggers.storage.w {
                    "SAF directory renamed by provider: '$nodeName' -> '$actualName'"
                  }
                }
              }

              actualSegments[i] = actualName

              // 若为 createUniqueFileUri 新建的叶子文件，不进文件缓存
              if (isDir || !createLeafAlways) {
                cache.put(
                    rootTreeUri = rootTreeUri,
                    segments = actualSegments,
                    upToIndex = i,
                    uri = createdUri,
                    isDirectory = isDir,
                )
              }

              currentUri = createdUri
            }

            EnsureUriResult.Success(
                uri = currentUri,
                actualRelativeSegments = actualSegments,
            )
          } catch (e: SecurityException) {
            KermitLoggers.storage.e(e) { "Ensure SAF uri permission denied" }
            EnsureUriResult.Error.PermissionDenied(e)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            KermitLoggers.storage.e(e) { "Ensure SAF uri failed" }
            EnsureUriResult.Error.Unexpected(e)
          }
        }
      }

  /** 共享路径遍历逻辑：先逆向查缓存找到最深有效节点，再向下用 [SafDocumentQueries.findChild] 匹配已存在节点。 */
  private fun walkExistingPrefix(
      rootTreeUri: Uri,
      segments: List<String>,
      expectLeafDirectory: Boolean?,
  ): WalkResult {
    val resolver = context.contentResolver
    var currentUri = SafDocumentQueries.toQueryableDocumentUri(rootTreeUri)
    var startIndex = 0
    val actualSegments = segments.toMutableList()

    // 1. 逆向查缓存，命中有效节点即可跳过前面的层级
    for (i in segments.indices.reversed()) {
      val expectDir = if (i < segments.lastIndex) true else expectLeafDirectory
      val cachedUri =
          cache.get(
              rootTreeUri = rootTreeUri,
              segments = segments,
              upToIndex = i,
              expectDirectory = expectDir,
          ) ?: continue

      if (SafDocumentQueries.checkAccessibleOrThrow(resolver, cachedUri)) {
        currentUri = cachedUri
        startIndex = i + 1
        break
      } else {
        cache.remove(
            rootTreeUri = rootTreeUri,
            segments = segments,
            upToIndex = i,
            expectDirectory = expectDir,
        )
      }
    }

    if (startIndex == segments.size) {
      return WalkResult.Matched(currentUri, segments.size, actualSegments)
    }

    // 2. 从最近的有效父节点向下查找
    for (i in startIndex until segments.size) {
      val expectDir = if (i < segments.lastIndex) true else expectLeafDirectory
      when (
          val found =
              SafDocumentQueries.findChild(
                  resolver = resolver,
                  parentUri = currentUri,
                  displayName = segments[i],
                  expectDirectory = expectDir,
              )
      ) {
        is FindChildResult.Found -> {
          currentUri = found.uri
          actualSegments[i] = found.actualName
          if (found.isDirectory != null) {
            cache.put(
                rootTreeUri = rootTreeUri,
                segments = actualSegments,
                upToIndex = i,
                uri = found.uri,
                isDirectory = found.isDirectory,
            )
          }
        }
        is FindChildResult.NotFound -> {
          return WalkResult.Matched(currentUri, i, actualSegments.subList(0, i))
        }
        is FindChildResult.TypeConflict -> {
          return WalkResult.TypeConflict(
              segment = found.name,
              existingIsDirectory = found.existingIsDirectory,
          )
        }
      }
    }

    return WalkResult.Matched(currentUri, segments.size, actualSegments)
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
}
