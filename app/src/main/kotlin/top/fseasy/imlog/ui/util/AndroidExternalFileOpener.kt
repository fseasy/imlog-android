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
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.mapper.toFile
import top.fseasy.imlog.data.storage.AndroidManagedPathUriResolver
import top.fseasy.imlog.data.storage.ioutils.toFileProviderUri
import top.fseasy.imlog.data.storage.metaresolver.AndroidFileMetadataResolver
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.ui.commonmain.ExternalFileActions
import top.fseasy.imlog.ui.commonmain.ExternalFileResult

/**
 * @param managedPathUriResolver we must need this to resolve the Uri
 * @param metadataResolver on uri, we can directly use the data layer resolver
 */
class AndroidExternalFileActions
@Inject
internal constructor(
    @ActivityContext private val context: Context,
    private val managedPathUriResolver: AndroidManagedPathUriResolver,
    private val metadataResolver: AndroidFileMetadataResolver,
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

  private suspend fun resolveShareableUriOrNull(path: AppManagedPathModel): Uri? =
      when (path) {
        is AppManagedPathModel.Internal ->
            withContext(Dispatchers.IO) {
              // NOTE: we need a shareable Uri, so don't use
              // `managedPathUriResolver.resolveExistingOrNull`
              // which will return a file scheme Uri suiting for internal usage
              runSuspendCatching {
                val file = path.toFile(context)
                if (file.isFile) file.toFileProviderUri(context) else null
              }
                  .onFailure { e ->
                    KermitLoggers.storage.w(e) {
                      "Failed to resolve internal $path to uri for sharing"
                    }
                  }
                  .getOrNull()
            }
        is AppManagedPathModel.Shared -> managedPathUriResolver.resolveExistingOrNull(path)
      }

  private suspend fun resolveMetadata(
      uri: Uri,
      mimeType: String?,
      displayName: String?,
  ): FileShareMetadata {
    // Quick return
    if (!mimeType.isNullOrBlank() && !displayName.isNullOrBlank()) {
      return FileShareMetadata(
          mimeType = mimeType,
          displayName = displayName,
      )
    }
    // Check
    return withContext(Dispatchers.IO) {
      val detectedDisplayName =
          displayName?.takeIf { it.isNotBlank() }
              /* can be null, and best keep null when we can't query the real name */
              ?: metadataResolver.queryDisplayNameOrNull(uri)?.takeIf {
                it.isNotBlank()
              }
      val detectedMime =
          mimeType?.takeIf { it.isNotBlank() }
              ?: metadataResolver.readMimeTypeOrNull(uri, knownDisplayName = detectedDisplayName)
              ?: "*/*" // must be a string

      FileShareMetadata(mimeType = detectedMime, displayName = detectedDisplayName)
    }
  }
}

private data class FileShareMetadata(
    val mimeType: String,
    val displayName: String?,
)
