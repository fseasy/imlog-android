package top.fseasy.imlog.data.storage.migration

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.datetime.TimeZone
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.data.commonmain.database.AppManagedInternalPathColumnAdapter
import top.fseasy.imlog.data.commonmain.database.AppManagedSharedPathColumnAdapter
import top.fseasy.imlog.data.commonmain.migration.StorageDataVersionSpec
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.data.storage.saf.EnsureUriResult
import top.fseasy.imlog.data.storage.saf.FindUriResult
import top.fseasy.imlog.data.storage.saf.SafDocumentQueries
import top.fseasy.imlog.data.storage.saf.SafTreeUriResolver
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.InternalStorageRootSource
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.policy.pathpolicy.StoragePathPolicy
import top.fseasy.imlog.domain.port.storage.DataMigrationStep
import top.fseasy.imlog.domain.port.DbRunner
import top.fseasy.imlog.domain.usecase.appinit.PrepareSharedStorageLayoutUseCase
import top.fseasy.imlog.sqldelight.SqlDelightDb
import javax.inject.Inject
import kotlin.time.Instant

/**
 * V1 -> V2: 确保 Marker 与 `user/.nomedia` 就绪，并将 6 段旧附件路径搬迁到新布局（4 段 Shared / 3 段 Internal）。
 *
 * 迁移是一次性的，所以这里的 database 操作没有放到 repository 里，而是在这里原地执行的。
 */
internal class Migration1To2FlattenStorageLayout
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val database: SqlDelightDb,
    private val dbRunner: DbRunner,
    private val safFileOps: SafMigrationFileOps,
    private val safTreeUriResolver: SafTreeUriResolver,
    private val storagePathPolicy: StoragePathPolicy,
    private val prepareSharedStorageLayoutUseCase: PrepareSharedStorageLayoutUseCase,
) : StorageDataMigration {

  override val fromVersion: Int = StorageDataVersionSpec.V1_ROOT_SUBDIR_WRAPPED
  override val toVersion: Int = StorageDataVersionSpec.V2_STORAGE_LAYOUT_FLATTENED

  override suspend fun migrate(
      ownerUserId: UserId,
      activeRootUri: Uri,
      onProgress: (step: DataMigrationStep, completed: Int, total: Int) -> Unit,
  ) {
    onProgress(DataMigrationStep.PreparingTargetRoot, 0, 0)

    // First try to migrate the root marker.
    migrateLegacyRootMarkerIfPresent(
        activeRootUri = activeRootUri,
        ownerUserId = ownerUserId.value,
    )

    prepareSharedStorageLayoutUseCase()

    // REVIEW-IGNORE(R26): V1 → V2 仅迁移开发数据，接受全量读取和分组的内存开销。
    val attachmentRows = dbRunner.read {
      database.messageMigrationQueries.selectMessagesWithAttachments().executeAsList()
    }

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

    val treeIndex = SafLegacyTreeIndex(safFileOps.resolver, activeRootUri)

    if (legacySharedFiles.isNotEmpty()) {
      migrateSharedFiles(
          treeIndex = treeIndex,
          rootUri = activeRootUri,
          rows = legacySharedFiles,
          tz = tz,
      ) { done, total ->
        onProgress(DataMigrationStep.MigratingMessageMedia, done, total)
      }
    }

    onProgress(DataMigrationStep.CleaningUp, 0, 0)
    cleanupLegacyUserDirectories(
        treeIndex = treeIndex,
        ownerUserId = ownerUserId.value,
    )
  }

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
      val finalTargetFile = safFileOps.resolveCollisionFreeLocalFile(plannedFile)
      // REVIEW-IGNORE(R09): V1 → V2 仅迁移开发数据，缩略图移动失败不阻止版本推进。
      if (safFileOps.moveLocalFile(oldFile, finalTargetFile)) {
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

  private suspend fun migrateSharedFiles(
      treeIndex: SafLegacyTreeIndex,
      rootUri: Uri,
      rows: List<LegacySharedFileRow>,
      tz: TimeZone,
      onProgress: (Int, Int) -> Unit,
  ) {
    val total = rows.size
    var processed = 0
    val groupedByParent = rows.groupBy { it.oldModel.fullRelativePath.dropLast(1) }

    for ((oldParentSegments, groupRows) in groupedByParent) {
      val matchedMap =
          treeIndex.matchGroup(
              oldParentSegments = oldParentSegments,
              rows = groupRows,
              filenameOf = { it.oldModel.fullRelativePath.last() },
          )

      for (row in groupRows) {
        val legacyFilename = row.oldModel.fullRelativePath.last()
        val match = matchedMap[row]
        val plannedModel =
            storagePathPolicy.buildMessageFilePath(
                filename = match?.child?.displayName ?: legacyFilename,
                timestamp = row.createdAt,
                tz = tz,
            )

        if (match == null) {
          if (safTreeUriResolver.exists(rootUri, plannedModel.fullRelativePath)) {
            updateSharedPathInDb(row.oldEncoded, plannedModel)
          } else {
            // REVIEW-IGNORE(R09): V1 → V2 仅迁移开发数据，未匹配到旧文件时允许跳过。
            KermitLoggers.storage.w {
              "Legacy SAF file missing, skip: ${row.oldModel.fullRelativePath}"
            }
          }
          processed++
          onProgress(processed, total)
          continue
        }

        val targetParentUri =
            when (
                val ensured =
                    safTreeUriResolver.ensureDirectoryUri(
                        rootUri,
                        plannedModel.fullRelativePath.dropLast(1),
                    )
            ) {
              is EnsureUriResult.Success -> ensured.uri
              is EnsureUriResult.Error.PermissionDenied -> throw ensured.cause
              is EnsureUriResult.Error.Unexpected -> throw ensured.cause
            }

        safFileOps.moveFilePreferZeroCopy(
            srcDocUri = match.child.uri,
            oldParentUri = match.parentDirUri,
            rootUri = rootUri,
            targetParentUri = targetParentUri,
            plannedTargetSegments = plannedModel.fullRelativePath,
            mimeType = match.child.mimeType ?: "application/octet-stream",
        ) { actualSegments ->
          updateSharedPathInDb(row.oldEncoded, AppManagedPathModel.Shared(actualSegments))
        }

        processed++
        onProgress(processed, total)
      }
    }
  }

  private suspend fun updateSharedPathInDb(
      oldEncoded: String,
      newModel: AppManagedPathModel.Shared,
  ) {
    dbRunner.write {
      database.messageMigrationQueries.updateMigratedFilePath(
          newPath = newModel,
          oldPath = AppManagedSharedPathColumnAdapter.decode(oldEncoded),
      )
    }
  }

  private suspend fun updateThumbnailPathInDb(
      oldEncoded: String,
      newModel: AppManagedPathModel.Internal,
  ) {
    dbRunner.write {
      database.messageMigrationQueries.updateMigratedThumbnailPath(
          newPath = newModel,
          oldPath = AppManagedInternalPathColumnAdapter.decode(oldEncoded),
      )
    }
  }

  private suspend fun cleanupLegacyUserDirectories(
      treeIndex: SafLegacyTreeIndex,
      ownerUserId: String,
  ) {
    // 防御性保护：避免测试数据万一用 "user" 当 userId 时误碰新版 `user/` 目录
    if (ownerUserId.equals(StoragePathPolicy.USER_ROOT_DIR_NAME, ignoreCase = true)) return

    // 1. 清理内部缩略图旧目录
    val internalUserDir = InternalStorageRootSource.Persistent.toFile(context).resolve(ownerUserId)
    if (internalUserDir.exists()) {
      safFileOps.deleteEmptyLocalDirs(internalUserDir)
    }

    // 2. 清理共享存储下的 ownerUserId 及所有 ownerUserId (n) 空目录
    for (dirUri in treeIndex.findMatchingDirsAtRoot(ownerUserId)) {
      safFileOps.deleteEmptySafDirs(dirUri)
    }
  }

  private fun isLegacySixSegmentPath(segments: List<String>): Boolean =
      segments.size == 6 && segments[4].startsWith("day") && segments[4].endsWith("-utc")

  /**
   * 之前的版本里，root marker 是放在各 user-id 下面的；但是现在已经定位为单用户，所以先把 user-id 下面的 marker 给迁移到 root
   * 下面，免得后面删旧目录时因为遗留此文件导致目录非空而删不掉
   */
  private suspend fun migrateLegacyRootMarkerIfPresent(
      activeRootUri: Uri,
      ownerUserId: String,
  ) {
    if (ownerUserId.equals(StoragePathPolicy.USER_ROOT_DIR_NAME, ignoreCase = true)) return

    val markerSegments = storagePathPolicy.buildSharedStorageRootMarkerFilePath().fullRelativePath
    val markerName = markerSegments.single()
    val legacyMarkerUri =
        (safTreeUriResolver.findUri(activeRootUri, listOf(ownerUserId, markerName))
                as? FindUriResult.Success)
            ?.uri ?: return

    val targetAlreadyHasMarker = safTreeUriResolver.exists(activeRootUri, markerSegments)
    if (targetAlreadyHasMarker) {
      // 目标已有新 marker（如重试场景），直接清理旧的，防止产生 imlog (1).txt
      runCatching { DocumentsContract.deleteDocument(safFileOps.resolver, legacyMarkerUri) }
    } else {
      safFileOps.moveTopLevelChildIntoDir(
          sourceParentRootUri =
              (safTreeUriResolver.findUri(activeRootUri, listOf(ownerUserId))
                      as? FindUriResult.Success)
                  ?.uri ?: return,
          targetParentDirUri = SafDocumentQueries.toQueryableDocumentUri(activeRootUri),
          childName = markerName,
          isDirectory = false,
      )
    }
  }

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
