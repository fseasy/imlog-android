package top.fseasy.imlog.data.storage.migration

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import timber.log.Timber
import top.fseasy.imlog.data.commonmain.database.AppManagedInternalPathColumnAdapter
import top.fseasy.imlog.data.commonmain.database.AppManagedSharedPathColumnAdapter
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.data.repository.SharedStorageRootStore
import top.fseasy.imlog.data.storage.saf.EnsureUriResult
import top.fseasy.imlog.data.storage.saf.FindUriResult
import top.fseasy.imlog.data.storage.saf.SafDocumentQueries
import top.fseasy.imlog.data.storage.saf.SafTreeUriResolver
import top.fseasy.imlog.domain.StorageException
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.InternalStorageRootSource
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.port.ResourceProvider
import top.fseasy.imlog.domain.port.StringConstantId
import top.fseasy.imlog.domain.port.storage.DataMigrationStep
import top.fseasy.imlog.domain.repository.DbRunner
import top.fseasy.imlog.domain.usecase.appinit.PrepareSharedStorageLayoutUseCase
import top.fseasy.imlog.sqldelight.SqlDelightDb
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Instant

@Singleton
internal class AndroidLegacyStorageMigrationEngine
@Inject
constructor(
  @param:ApplicationContext private val context: Context,
  private val db: SqlDelightDb,
  private val dbRunner: DbRunner,
  private val sharedStorageRootStore: SharedStorageRootStore,
  private val safTreeUriResolver: SafTreeUriResolver,
  private val storagePathPolicy: StoragePathPolicy,
  private val resourceProvider: ResourceProvider,
  private val prepareSharedStorageLayoutUseCase: PrepareSharedStorageLayoutUseCase,
) {

  suspend fun runV0ToV1Migration(
    ownerUserId: UserId,
    onProgress: (step: DataMigrationStep, completed: Int, total: Int) -> Unit,
  ): Result<Unit> =
    withContext(Dispatchers.IO) {
      try {
        val resolver = context.contentResolver
        onProgress(DataMigrationStep.CheckingEnvironment, 0, 0)

        // 0. 校验 Root URI 是否存在且有权限
        val currentRootUri = ensureValidRootOrClear(resolver)

        // ==================== 独立 Step 1：修复 `!` bug（仅整目录迁入 imlog-storage） ====================
        onProgress(DataMigrationStep.PreparingTargetRoot, 0, 0)
        val activeRootUri =
          fixLegacyRootSubDirIfNeeded(
            resolver = resolver,
            currentRootUri = currentRootUri,
            ownerUserId = ownerUserId.value,
          )

        // ==================== 独立 Step 2：补齐 Marker / .nomedia + 新布局搬迁 ====================
        // 直接复用正常初始化的 PrepareSharedStorageLayoutUseCase（此时 activeRootUri 已就绪）
        prepareSharedStorageLayoutUseCase()

        val attachmentRows =
          dbRunner.read { db.messagesQueries.selectMessagesWithAttachments().executeAsList() }

        val legacyThumbnails =
          attachmentRows
            .mapNotNull { row ->
              val thumb = row.thumbnail_path ?: return@mapNotNull null
              if (!isLegacySixSegmentPath(thumb.fullRelativePath)) return@mapNotNull null
              LegacyThumbnailRow(
                createdAt = row.created_at,
                oldModel = thumb,
                oldEncoded = AppManagedInternalPathColumnAdapter.encode(thumb),
              )
            }
            .distinctBy { it.oldEncoded }

        val legacySharedFiles =
          attachmentRows
            .mapNotNull { row ->
              val shared = row.file_path ?: return@mapNotNull null
              if (!isLegacySixSegmentPath(shared.fullRelativePath)) return@mapNotNull null
              LegacySharedFileRow(
                createdAt = row.created_at,
                oldModel = shared,
                oldEncoded = AppManagedSharedPathColumnAdapter.encode(shared),
              )
            }
            .distinctBy { it.oldEncoded }

        val tz = TimeZone.currentSystemDefault()

        if (legacyThumbnails.isNotEmpty()) {
          migrateInternalThumbnails(legacyThumbnails, tz) { done, total ->
            onProgress(DataMigrationStep.MigratingThumbnails, done, total)
          }
        }

        if (legacySharedFiles.isNotEmpty()) {
          migrateSharedMessageFiles(
            resolver = resolver,
            rootUri = activeRootUri,
            rows = legacySharedFiles,
            tz = tz,
          ) { done, total ->
            onProgress(DataMigrationStep.MigratingMessageMedia, done, total)
          }
        }

        onProgress(DataMigrationStep.CleaningUp, 0, 0)
        cleanupLegacyUserDirectories(resolver, activeRootUri, ownerUserId.value)

        Result.success(Unit)
      } catch (e: SecurityException) {
        // 权限失效：直接清空 root uri，AppEntryViewModel 会自动跳转去重新选目录
        Timber.w(e, "SAF permission lost during migration, clearing root uri")
        clearRootUriSafely()
        Result.failure(e)
      } catch (e: StorageException.RootUnavailable) {
        Timber.w(e, "Shared root unavailable during migration, clearing root uri")
        clearRootUriSafely()
        Result.failure(e)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Timber.e(e, "Legacy storage migration failed")
        Result.failure(e)
      }
    }

  private suspend fun ensureValidRootOrClear(resolver: ContentResolver): Uri {
    val rootUri =
      sharedStorageRootStore.get()
        ?: throw StorageException.RootUnavailable("Shared storage root URI is null")
    val docUri = SafDocumentQueries.toQueryableDocumentUri(rootUri)
    if (!SafDocumentQueries.checkAccessibleOrThrow(resolver, docUri)) {
      throw StorageException.RootUnavailable("Shared storage root is inaccessible: $rootUri")
    }
    return rootUri
  }

  private suspend fun clearRootUriSafely() {
    runCatching {
      val oldUri = runCatching { sharedStorageRootStore.get() }.getOrNull()
      sharedStorageRootStore.save(uriStr = null, verifiedUri = null)
      if (oldUri != null) safTreeUriResolver.invalidateCache(oldUri)
    }
  }

  /**
   * 独立 Step 1：
   * 若当前 Root 目录名不含 appStaticName（命中旧 `!` bug），在其中创建 `imlog-storage`，
   * 把老的 marker 和 `ownerUserId/` 整目录移入 `imlog-storage/`，最后更新 SharedStorageRootStore。
   */
  private suspend fun fixLegacyRootSubDirIfNeeded(
    resolver: ContentResolver,
    currentRootUri: Uri,
    ownerUserId: String,
  ): Uri {
    val currentDocUri = SafDocumentQueries.toQueryableDocumentUri(currentRootUri)
    val currentName = SafDocumentQueries.queryDisplayName(resolver, currentDocUri)
    val appStaticName = resourceProvider.getConstString(StringConstantId.AppStaticName)

    if (!currentName.isNullOrBlank() && currentName.contains(appStaticName, ignoreCase = true)) {
      return currentRootUri
    }

    val subDirName = "${appStaticName}-storage"
    val subDirUri =
      when (val ensured = safTreeUriResolver.ensureDirectoryUri(currentRootUri, listOf(subDirName))) {
        is EnsureUriResult.Success -> ensured.uri
        is EnsureUriResult.Error.PermissionDenied -> throw ensured.cause
        is EnsureUriResult.Error.Unexpected -> throw ensured.cause
      }

    // 1. 移动根目录 marker（如果存在）
    val markerName = storagePathPolicy.buildSharedStorageRootMarkerFilePath().fullRelativePath.single()
    moveTopLevelChildIntoDir(
      resolver = resolver,
      sourceParentRootUri = currentRootUri,
      targetParentDirUri = subDirUri,
      childName = markerName,
      isDirectory = false,
    )

    // 2. 整目录移动 ownerUserId/（本地存储在 API 24+ 上通常直接走 renameTo 瞬移）
    moveTopLevelChildIntoDir(
      resolver = resolver,
      sourceParentRootUri = currentRootUri,
      targetParentDirUri = subDirUri,
      childName = ownerUserId,
      isDirectory = true,
    )

    // 3. 只有确认外层搬迁完成，才切换 SharedStorageRootStore 并失效旧缓存
    sharedStorageRootStore.save(uriStr = subDirUri.toUriStr(), verifiedUri = subDirUri)
    safTreeUriResolver.invalidateCache(currentRootUri)
    return subDirUri
  }

  /**
   * 尝试用 `moveDocument` 整节点瞬移；若不支持目录移动或目标已存在，降级递归合并移动。
   */
  private suspend fun moveTopLevelChildIntoDir(
    resolver: ContentResolver,
    sourceParentRootUri: Uri,
    targetParentDirUri: Uri,
    childName: String,
    isDirectory: Boolean,
  ) {
    val srcChildUri =
      (safTreeUriResolver.findUri(sourceParentRootUri, listOf(childName)) as? FindUriResult.Success)
        ?.uri ?: return

    val srcParentDocUri = SafDocumentQueries.toQueryableDocumentUri(sourceParentRootUri)
    val targetAlreadyHasChild =
      SafDocumentQueries.findChild(resolver, targetParentDirUri, childName, isDirectory)
    is FindChildResultCompat // 下面直接用 safTreeUriResolver 判断更简洁

    val existsInTarget = safTreeUriResolver.exists(targetParentDirUri, listOf(childName))

    if (!existsInTarget && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      val moved =
        try {
          DocumentsContract.moveDocument(resolver, srcChildUri, srcParentDocUri, targetParentDirUri) !=
              null
        } catch (e: CancellationException) {
          throw e
        } catch (e: SecurityException) {
          throw e
        } catch (e: Exception) {
          Timber.d(e, "Whole-node moveDocument failed for %s, fallback to recursive", childName)
          false
        }
      if (moved) return
    }

    // 降级：递归合并搬运（支持断点续传时 target 目录已存在的情况）
    if (isDirectory) {
      moveSafDirectoryRecursively(resolver, srcChildUri, targetParentDirUri, childName)
    } else {
      moveOrCopySingleSafDocument(resolver, srcChildUri, srcParentDocUri, targetParentDirUri, childName)
    }
  }

  private suspend fun moveSafDirectoryRecursively(
    resolver: ContentResolver,
    srcDirUri: Uri,
    targetParentDirUri: Uri,
    dirName: String,
  ) {
    val targetDirUri =
      when (val res = safTreeUriResolver.ensureDirectoryUri(targetParentDirUri, listOf(dirName))) {
        is EnsureUriResult.Success -> res.uri
        is EnsureUriResult.Error.PermissionDenied -> throw res.cause
        is EnsureUriResult.Error.Unexpected -> throw res.cause
      }

    val childrenUri =
      DocumentsContract.buildChildDocumentsUriUsingTree(
        srcDirUri,
        DocumentsContract.getDocumentId(srcDirUri),
      )
    val children = mutableListOf<Triple<Uri, String, Boolean>>()

    resolver.query(
      childrenUri,
      arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
      ),
      null,
      null,
      null,
    )?.use { cursor ->
      val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
      if (idIdx == -1 || nameIdx == -1) return@use
      while (cursor.moveToNext()) {
        val docId = cursor.getString(idIdx) ?: continue
        val name = cursor.getString(nameIdx) ?: continue
        val mime = if (mimeIdx != -1) cursor.getString(mimeIdx) else null
        children.add(
          Triple(
            DocumentsContract.buildDocumentUriUsingTree(srcDirUri, docId),
            name,
            mime == DocumentsContract.Document.MIME_TYPE_DIR,
          ),
        )
      }
    }

    for ((childUri, childName, childIsDir) in children) {
      if (childIsDir) {
        moveSafDirectoryRecursively(resolver, childUri, targetDirUri, childName)
      } else {
        moveOrCopySingleSafDocument(resolver, childUri, srcDirUri, targetDirUri, childName)
      }
    }

    runCatching { DocumentsContract.deleteDocument(resolver, srcDirUri) }
  }

  private fun moveOrCopySingleSafDocument(
    resolver: ContentResolver,
    srcDocUri: Uri,
    srcParentUri: Uri,
    targetParentUri: Uri,
    displayName: String,
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      val moved =
        try {
          DocumentsContract.moveDocument(resolver, srcDocUri, srcParentUri, targetParentUri) != null
        } catch (e: CancellationException) {
          throw e
        } catch (e: SecurityException) {
          throw e
        } catch (_: Exception) {
          false
        }
      if (moved) return
    }

    val mimeType = resolver.getType(srcDocUri) ?: "application/octet-stream"
    val destUri = DocumentsContract.createDocument(resolver, targetParentUri, mimeType, displayName)
      ?: error("Failed to create SAF document $displayName")

    val copied =
      try {
        resolver.openInputStream(srcDocUri)?.use { input ->
          resolver.openOutputStream(destUri, "w")?.use { output ->
            input.copyTo(output, bufferSize = 64 * 1024)
            output.flush()
            true
          }
        } ?: false
      } catch (e: Exception) {
        runCatching { DocumentsContract.deleteDocument(resolver, destUri) }
        throw e
      }

    if (copied) {
      runCatching { DocumentsContract.deleteDocument(resolver, srcDocUri) }
    }
  }

  // ==================== Step 2（缩略图 + SAF 媒体搬迁，保持简洁） ====================

  private suspend fun migrateInternalThumbnails(
    rows: List<LegacyThumbnailRow>,
    tz: TimeZone,
    onProgress: (Int, Int) -> Unit,
  ) {
    val total = rows.size
    rows.forEachIndexed { index, row ->
      onProgress(index, total)
      val oldFile = row.oldModel.toFile(context)
      val plannedModel =
        storagePathPolicy.buildMessageThumbnailPath(
          filename = row.oldModel.fullRelativePath.last(),
          timestamp = row.createdAt,
          tz = tz,
        )
      val plannedFile = plannedModel.toFile(context)

      if (!oldFile.exists()) {
        if (plannedFile.exists()) updateThumbnailPathInDb(row.oldEncoded, plannedModel)
        return@forEachIndexed
      }

      plannedFile.parentFile?.mkdirs()
      val finalTargetFile = resolveCollisionFreeLocalFile(plannedFile)
      if (moveLocalFile(oldFile, finalTargetFile)) {
        val actualModel =
          AppManagedPathModel.Internal(
            fullRelativePath = plannedModel.fullRelativePath.dropLast(1) + finalTargetFile.name,
            root = InternalStorageRootSource.Persistent,
          )
        updateThumbnailPathInDb(row.oldEncoded, actualModel)
      }
    }
    onProgress(total, total)
  }

  private suspend fun migrateSharedMessageFiles(
    resolver: ContentResolver,
    rootUri: Uri,
    rows: List<LegacySharedFileRow>,
    tz: TimeZone,
    onProgress: (Int, Int) -> Unit,
  ) {
    val total = rows.size
    var processed = 0
    val groupedByParent = rows.groupBy { it.oldModel.fullRelativePath.dropLast(1) }

    for ((oldParentSegments, groupRows) in groupedByParent) {
      val oldParentUri =
        when (val res = safTreeUriResolver.findUri(rootUri, oldParentSegments)) {
          is FindUriResult.Success -> res.uri
          is FindUriResult.NotFound -> null
          is FindUriResult.Error.PermissionDenied -> throw res.cause
          is FindUriResult.Error.Unexpected -> throw res.cause
        }

      val childrenByName =
        if (oldParentUri != null) queryDirectoryChildrenMap(resolver, oldParentUri)
        else mutableMapOf()

      for (row in groupRows) {
        val legacyFilename = row.oldModel.fullRelativePath.last()
        val matchedChild = findAndConsumeSafChild(childrenByName, legacyFilename)
        val matchedFilename = matchedChild?.displayName ?: legacyFilename
        val plannedModel =
          storagePathPolicy.buildMessageFilePath(
            filename = matchedFilename,
            timestamp = row.createdAt,
            tz = tz,
          )

        if (matchedChild == null) {
          if (safTreeUriResolver.exists(rootUri, plannedModel.fullRelativePath)) {
            updateSharedPathInDb(row.oldEncoded, plannedModel)
          } else {
            Timber.w("Legacy SAF file missing, skip: %s", row.oldModel.fullRelativePath)
          }
          processed++
          onProgress(processed, total)
          continue
        }

        val targetParentUri =
          when (
            val ensuredParent =
              safTreeUriResolver.ensureDirectoryUri(
                rootUri,
                plannedModel.fullRelativePath.dropLast(1),
              )
          ) {
            is EnsureUriResult.Success -> ensuredParent.uri
            is EnsureUriResult.Error.PermissionDenied -> throw ensuredParent.cause
            is EnsureUriResult.Error.Unexpected -> throw ensuredParent.cause
          }

        moveOrCopySafMessageFile(
          resolver = resolver,
          srcDocUri = matchedChild.uri,
          oldParentUri = oldParentUri!!,
          rootUri = rootUri,
          targetParentUri = targetParentUri,
          plannedTargetModel = plannedModel,
          mimeType = matchedChild.mimeType ?: "application/octet-stream",
          oldEncodedPath = row.oldEncoded,
        )

        processed++
        onProgress(processed, total)
      }
    }
  }

  private suspend fun moveOrCopySafMessageFile(
    resolver: ContentResolver,
    srcDocUri: Uri,
    oldParentUri: Uri,
    rootUri: Uri,
    targetParentUri: Uri,
    plannedTargetModel: AppManagedPathModel.Shared,
    mimeType: String,
    oldEncodedPath: String,
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && oldParentUri != targetParentUri) {
      val movedUri =
        try {
          DocumentsContract.moveDocument(resolver, srcDocUri, oldParentUri, targetParentUri)
        } catch (e: CancellationException) {
          throw e
        } catch (e: SecurityException) {
          throw e
        } catch (_: Exception) {
          null
        }
      if (movedUri != null) {
        val actualName =
          SafDocumentQueries.queryDisplayName(resolver, movedUri)
            ?: plannedTargetModel.fullRelativePath.last()
        updateSharedPathInDb(
          oldEncodedPath,
          AppManagedPathModel.Shared(plannedTargetModel.fullRelativePath.dropLast(1) + actualName),
        )
        return
      }
    }

    val created =
      safTreeUriResolver.createUniqueFileUri(
        rootTreeUri = rootUri,
        relativePathSegments = plannedTargetModel.fullRelativePath,
        fileMimeType = mimeType,
      )
    val (destUri, actualSegments) =
      when (created) {
        is EnsureUriResult.Success -> created.uri to created.actualRelativeSegments
        is EnsureUriResult.Error.PermissionDenied -> throw created.cause
        is EnsureUriResult.Error.Unexpected -> throw created.cause
      }

    val copied =
      try {
        resolver.openInputStream(srcDocUri)?.use { input ->
          resolver.openOutputStream(destUri, "w")?.use { output ->
            input.copyTo(output, bufferSize = 64 * 1024)
            output.flush()
            true
          }
        } ?: false
      } catch (e: Exception) {
        runCatching { DocumentsContract.deleteDocument(resolver, destUri) }
        throw e
      }

    if (copied) {
      updateSharedPathInDb(oldEncodedPath, AppManagedPathModel.Shared(actualSegments))
      runCatching { DocumentsContract.deleteDocument(resolver, srcDocUri) }
    }
  }

  private fun queryDirectoryChildrenMap(
    resolver: ContentResolver,
    parentUri: Uri,
  ): MutableMap<String, ArrayDeque<SafChildDoc>> {
    val result = mutableMapOf<String, ArrayDeque<SafChildDoc>>()
    val childrenUri =
      DocumentsContract.buildChildDocumentsUriUsingTree(
        parentUri,
        DocumentsContract.getDocumentId(parentUri),
      )
    resolver.query(
      childrenUri,
      arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
      ),
      null,
      null,
      null,
    )?.use { cursor ->
      val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
      val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
      if (idIdx == -1 || nameIdx == -1) return@use

      while (cursor.moveToNext()) {
        val docId = cursor.getString(idIdx) ?: continue
        val name = cursor.getString(nameIdx) ?: continue
        val mime = if (mimeIdx != -1) cursor.getString(mimeIdx) else null
        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
        val docUri = DocumentsContract.buildDocumentUriUsingTree(parentUri, docId)
        result.getOrPut(name) { ArrayDeque() }.addLast(SafChildDoc(docUri, name, mime))
      }
    }
    return result
  }

  private fun findAndConsumeSafChild(
    childrenByName: MutableMap<String, ArrayDeque<SafChildDoc>>,
    expectedFilename: String,
  ): SafChildDoc? {
    fun popExact(name: String): SafChildDoc? {
      val queue = childrenByName[name] ?: return null
      val item = queue.removeFirstOrNull()
      if (queue.isEmpty()) childrenByName.remove(name)
      return item
    }
    popExact(expectedFilename)?.let { return it }
    childrenByName.keys
      .firstOrNull { it.equals(expectedFilename, ignoreCase = true) }
      ?.let { popExact(it)?.let { found -> return found } }

    val dotIndex = expectedFilename.lastIndexOf('.')
    val (base, ext) =
      if (dotIndex > 0) {
        expectedFilename.substring(0, dotIndex) to expectedFilename.substring(dotIndex)
      } else {
        expectedFilename to ""
      }
    for (n in 1..50) {
      popExact("$base ($n)$ext")?.let { return it }
    }
    return null
  }

  private suspend fun cleanupLegacyUserDirectories(
    resolver: ContentResolver,
    rootUri: Uri,
    ownerUserId: String,
  ) {
    val internalUserDir = InternalStorageRootSource.Persistent.toFile(context).resolve(ownerUserId)
    if (internalUserDir.exists()) deleteEmptyLocalDirs(internalUserDir)

    val sharedUserDir =
      (safTreeUriResolver.findUri(rootUri, listOf(ownerUserId)) as? FindUriResult.Success)?.uri
    if (sharedUserDir != null) deleteEmptySafDirs(resolver, sharedUserDir)
  }

  private fun deleteEmptyLocalDirs(dir: File): Boolean {
    val children = dir.listFiles() ?: return false
    var allEmpty = true
    for (child in children) {
      if (child.isDirectory) {
        if (!deleteEmptyLocalDirs(child)) allEmpty = false
      } else {
        allEmpty = false
      }
    }
    if (allEmpty) dir.delete()
    return allEmpty
  }

  private fun deleteEmptySafDirs(resolver: ContentResolver, dirUri: Uri): Boolean {
    val childrenUri =
      DocumentsContract.buildChildDocumentsUriUsingTree(
        dirUri,
        DocumentsContract.getDocumentId(dirUri),
      )
    val subDirs = mutableListOf<Uri>()
    var hasFiles = false

    resolver.query(
      childrenUri,
      arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
      ),
      null,
      null,
      null,
    )?.use { cursor ->
      val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
      while (cursor.moveToNext()) {
        val docId = if (idIdx != -1) cursor.getString(idIdx) else null
        val mime = if (mimeIdx != -1) cursor.getString(mimeIdx) else null
        if (docId != null && mime == DocumentsContract.Document.MIME_TYPE_DIR) {
          subDirs.add(DocumentsContract.buildDocumentUriUsingTree(dirUri, docId))
        } else {
          hasFiles = true
        }
      }
    }

    var allEmpty = true
    for (subDir in subDirs) {
      if (!deleteEmptySafDirs(resolver, subDir)) allEmpty = false
    }
    return if (!hasFiles && allEmpty) {
      runCatching { DocumentsContract.deleteDocument(resolver, dirUri) }.getOrDefault(false)
    } else {
      false
    }
  }

  private fun resolveCollisionFreeLocalFile(planned: File): File {
    if (!planned.exists()) return planned
    val parent = planned.parentFile!!
    val name = planned.name
    val dotIndex = name.lastIndexOf('.')
    val (base, ext) =
      if (dotIndex > 0) name.substring(0, dotIndex) to name.substring(dotIndex) else name to ""
    var n = 1
    while (true) {
      val candidate = File(parent, "$base ($n)$ext")
      if (!candidate.exists()) return candidate
      n++
    }
  }

  private fun moveLocalFile(src: File, dest: File): Boolean {
    if (src.renameTo(dest)) return true
    return try {
      src.inputStream().use { input -> dest.outputStream().use { output -> input.copyTo(output) } }
      src.delete()
      true
    } catch (_: Exception) {
      dest.delete()
      false
    }
  }

  private suspend fun updateSharedPathInDb(oldEncoded: String, newModel: AppManagedPathModel.Shared) {
    dbRunner.writeTransaction {
      db.messagesQueries.updateMigratedFilePath(
        newPath = newModel,
        oldPath = AppManagedSharedPathColumnAdapter.decode(oldEncoded),
      )
    }
  }

  private suspend fun updateThumbnailPathInDb(
    oldEncoded: String,
    newModel: AppManagedPathModel.Internal,
  ) {
    dbRunner.writeTransaction {
      db.messagesQueries.updateMigratedThumbnailPath(
        newPath = newModel,
        oldPath = AppManagedInternalPathColumnAdapter.decode(oldEncoded),
      )
    }
  }

  private fun isLegacySixSegmentPath(segments: List<String>): Boolean =
    segments.size == 6 && segments[4].startsWith("day") && segments[4].endsWith("-utc")

  private data class SafChildDoc(val uri: Uri, val displayName: String, val mimeType: String?)

  private data class LegacyThumbnailRow(
    val createdAt: Instant,
    val oldModel: AppManagedPathModel.Internal,
    val oldEncoded: String,
  )

  private data class LegacySharedFileRow(
    val createdAt: Instant,
    val oldModel: AppManagedPathModel.Shared,
    val oldEncoded: String,
  )
}