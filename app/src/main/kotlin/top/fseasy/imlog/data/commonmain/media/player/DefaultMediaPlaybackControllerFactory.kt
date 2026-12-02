package top.fseasy.imlog.data.commonmain.media.player

import androidx.annotation.MainThread
import kotlinx.coroutines.CoroutineScope
import top.fseasy.imlog.data.commonmain.media.MediaFileLeaseManager
import top.fseasy.imlog.domain.media.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.media.MediaUriResolver
import top.fseasy.imlog.domain.media.MessageAttachmentResolver
import top.fseasy.imlog.domain.media.player.MediaPlaybackController
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.MessageRepository

/**
 * 绑定到 [MediaPlaybackController.Factory], 是因为这个 Controller 本身，我期望它的生命周期和持有它的对象(预期是 viewModel)一致。
 *
 * Android 侧由 di 注入具体的 singleton.
 */
class DefaultMediaPlaybackControllerFactory(
    private val leaseManager: MediaFileLeaseManager,
    private val leasedAttachmentResolver: LeasedAttachmentFileResolver,
    private val messageRepository: MessageRepository,
    private val mediaUriResolver: MediaUriResolver,
    private val holderFactory: PlayerStateHolderFactory,
    private val appScope: CoroutineScope,
) : MediaPlaybackController.Factory {

  @MainThread
  override fun create(
      signInUserId: UserId,
      onResolveFileFailed: () -> Unit,
  ): MediaPlaybackController {
    val dataSource = MessageAttachmentResolver { messageId ->
      messageRepository.getAttachmentPlaybackMetaSnapshot(
          messageId = messageId,
          signInUserId = signInUserId,
      )
    }

    // TODO: fix
    return DefaultMediaPlaybackController(
        sourceResolver = sourceResolver,
        playerStateHolderFactory = holderFactory,
        mediaUriResolver = mediaUriResolver,
        onResolveFileFailed = onResolveFileFailed,
    )
  }
}
