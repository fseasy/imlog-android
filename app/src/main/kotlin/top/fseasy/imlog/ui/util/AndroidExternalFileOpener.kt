package top.fseasy.imlog.ui.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ActivityContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.R
import top.fseasy.imlog.data.mapper.pathmodel.createUserRootUriProviderWithStorageRepository
import top.fseasy.imlog.data.mapper.pathmodel.toAbsolutePathOrThrow
import top.fseasy.imlog.data.mapper.pathmodel.toJavaIoFile
import top.fseasy.imlog.data.mapper.toUri
import top.fseasy.imlog.data.storage.metaresolver.FileMetadataResolver
import top.fseasy.imlog.data.storage.metaresolver.MimeTypeUtils
import top.fseasy.imlog.data.storage.ioutils.toFileProviderUriOrThrow
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.ui.commonmain.ExternalFileActions
import top.fseasy.imlog.ui.commonmain.ExternalFileResult

class AndroidExternalFileActions
@Inject
constructor(
    @ActivityContext private val context: Context,
    private val storageRepository: StorageRepository,
) : ExternalFileActions {

  override suspend fun openFile(
    path: AppManagedPathModel,
    mimeType: String?,
    displayName: String?,
  ): ExternalFileResult {
    val uri = resolveShareableUriOrNull(path) ?: return ExternalFileResult.FileNotFound
    val metadata = resolveMetadata(uri, mimeType, displayName)

    val viewIntent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(uri, metadata.mimeType)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    val chooserTitle =
        metadata.displayName?.let {
          context.getString(R.string.prefix_open_file_by_chooser_with_name, it)
        }

    return launchChooser(viewIntent, chooserTitle)
  }

  override suspend fun shareFile(
    path: AppManagedPathModel,
    mimeType: String?,
    displayName: String?,
  ): ExternalFileResult {
    val uri = resolveShareableUriOrNull(path) ?: return ExternalFileResult.FileNotFound
    val metadata = resolveMetadata(uri, mimeType, displayName)

    val shareIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = metadata.mimeType
          putExtra(Intent.EXTRA_STREAM, uri)
          metadata.displayName?.let { putExtra(Intent.EXTRA_TITLE, it) }
          clipData = ClipData.newRawUri(metadata.displayName ?: "", uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    val chooserTitle =
        metadata.displayName?.let {
          context.getString(R.string.prefix_share_file_by_chooser_with_name, it)
        }

    return launchChooser(shareIntent, chooserTitle)
  }

  private suspend fun launchChooser(
      targetIntent: Intent,
      chooserTitle: CharSequence?,
  ): ExternalFileResult {
    val chooserIntent =
        Intent.createChooser(targetIntent, chooserTitle).apply {
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        }

    return try {
      withContext(Dispatchers.Main.immediate) {
        context.startActivity(chooserIntent)
      }
      ExternalFileResult.Launched
    } catch (e: CancellationException) {
      throw e
    } catch (e: ActivityNotFoundException) {
      Timber.w(
          e,
          "No app found for intent action=${targetIntent.action}, type=${targetIntent.type}",
      )
      ExternalFileResult.NoAppFound
    } catch (e: Exception) {
      Timber.w(e, "Failed to launch chooser for intent action=${targetIntent.action}")
      ExternalFileResult.Failed(e)
    }
  }

  private suspend fun resolveShareableUriOrNull(path: AppManagedPathModel): Uri? {
    return try {
      when (path) {
        is AppManagedPathModel.Dual ->
            resolveShareableUriOrNull(path.toShared())
                ?: resolveShareableUriOrNull(path.toInternal())
        is AppManagedPathModel.Internal ->
            withContext(Dispatchers.IO) {
              val file = path.toJavaIoFile(context)
              if (file.isFile) file.toFileProviderUriOrThrow(context) else null
            }
        is AppManagedPathModel.Shared ->
            withContext(Dispatchers.IO) {
              path
                  .toAbsolutePathOrThrow(
                      createUserRootUriProviderWithStorageRepository(storageRepository),
                      context,
                  )
                  .toUri(context)
            }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.w(e, "Failed to resolve storage path: $path")
      null
    }
  }

  private suspend fun resolveMetadata(
      uri: Uri,
      mimeType: String?,
      displayName: String?,
  ): FileShareMetadata =
      withContext(Dispatchers.IO) {
        val detectedMime =
            mimeType?.takeIf { it.isNotBlank() }
                ?: MimeTypeUtils.getMimeTypeOrNull(context, uri)
                ?: "*/*"

        val detectedDisplayName =
            FileMetadataResolver.getDisplayNameOrDefault(
                    context = context,
                    uri = uri,
                    defaultName = displayName ?: "",
                )
                .takeIf { it.isNotBlank() }
        FileShareMetadata(mimeType = detectedMime, displayName = detectedDisplayName)
      }

  private data class FileShareMetadata(
      val mimeType: String,
      val displayName: String?,
  )
}
