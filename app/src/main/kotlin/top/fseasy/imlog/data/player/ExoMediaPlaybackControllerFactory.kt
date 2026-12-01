package top.fseasy.imlog.data.player

import android.content.Context
import androidx.annotation.MainThread
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.data.commonmain.player.AttachmentPlaybackDataSource
import top.fseasy.imlog.data.commonmain.player.MediaFileLeaseManager
import top.fseasy.imlog.data.commonmain.player.MediaUri
import top.fseasy.imlog.data.commonmain.player.PlayableAttachmentSourceResolver
import top.fseasy.imlog.data.commonmain.player.PlayerStateHolderFactory
import top.fseasy.imlog.data.mapper.pathmodel.createUserRootUriProviderWithStorageRepository
import top.fseasy.imlog.data.mapper.pathmodel.toUnexposedUri
import top.fseasy.imlog.data.mapper.pathmodel.toUriOrThrow
import top.fseasy.imlog.di.ApplicationDefaultScope
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.player.MediaPlaybackController
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository

/**
 * 绑定到 [top.fseasy.imlog.domain.player.MediaPlaybackController.Factory], 只把这个 Factory 设置为 singleton,
 * 是因为这个 Controller 本身，我期望它的生命周期和持有它的对象(预期是 viewModel)一致
 */
@MainThread
@Singleton
class ExoMediaPlaybackControllerFactory
@Inject
constructor(
    private val leaseManager: MediaFileLeaseManager,
    private val messageRepository: MessageRepository,
    private val pathToUriResolver: StoragePathUriResolver,
    private val holderFactory: PlayerStateHolderFactory,
    @ApplicationDefaultScope private val appScope: CoroutineScope,
) : MediaPlaybackController.Factory {

  @MainThread
  override fun create(
      signInUserId: UserId,
      topicId: TopicId,
      onResolveFileFailed: () -> Unit,
  ): MediaPlaybackController {

    val dataSource = AttachmentPlaybackDataSource { messageId ->
      messageRepository.getAttachmentPlaybackInfo(
          messageId = messageId,
          topicId = topicId,
          signInUserId = signInUserId,
      )
    }

    val sourceResolver =
        PlayableAttachmentSourceResolver(
            dataSource = dataSource,
            leaseManager = leaseManager,
            appScope = appScope,
        )

    return ExoMediaPlaybackController(
        sourceResolver = sourceResolver,
        holderFactory = holderFactory,
        storagePathToUri = pathToUriResolver::resolve,
        onResolveFileFailed = onResolveFileFailed,
    )
  }
}

@Singleton
class StoragePathUriResolver
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    storageRepository: StorageRepository,
) {
  private val userRootProvider = createUserRootUriProviderWithStorageRepository(storageRepository)

  suspend fun resolve(path: StoragePathModel): MediaUri? {
    val uri =
        when (path) {
          is StoragePathModel.Dual -> resolve(path.toInternal())
          is StoragePathModel.Internal -> path.toUnexposedUri(context)
          is StoragePathModel.Shared ->
              runSuspendCatching { path.toUriOrThrow(userRootProvider, context) }
                  .onFailure { e -> Timber.w(e, "resolve path $path to uri failed") }
                  .getOrNull()
        }
    return uri?.let { MediaUri(it.toString()) }
  }
}
