package top.fseasy.imlog.data.commonmain.player

import androidx.annotation.MainThread
import top.fseasy.imlog.domain.port.storage.LeasedAttachmentFileResolver
import top.fseasy.imlog.domain.media.MediaUriResolver
import top.fseasy.imlog.domain.port.storage.MessageAttachmentResolver
import top.fseasy.imlog.domain.port.player.MediaPlaybackController
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.MessageRepository

/**
 * 绑定到 [MediaPlaybackController.Factory], 是因为这个 Controller 本身，我期望它的生命周期和持有它的对象(预期是 viewModel)一致。
 *
 * Android 侧由 di 注入具体的 singleton.
 */
class DefaultMediaPlaybackControllerFactory(
    private val leasedAttachmentResolver: LeasedAttachmentFileResolver,
    private val messageRepository: MessageRepository,
    private val mediaUriResolver: MediaUriResolver,
    private val holderFactory: PlayerStateHolderFactory,
) : MediaPlaybackController.Factory {

  @MainThread
  override fun create(
      signInUserId: UserId,
      onResolveFileFailed: () -> Unit,
  ): MediaPlaybackController {
    val messageAttachmentResolver = MessageAttachmentResolver { messageId ->
      messageRepository.getAttachmentFileWithPlaybackMeta(
          messageId = messageId,
          signInUserId = signInUserId,
      )
    }

    return DefaultMediaPlaybackController(
        leasedAttachmentFileResolver = leasedAttachmentResolver,
        playerStateHolderFactory = holderFactory,
        mediaUriResolver = mediaUriResolver,
        onResolveFileFailed = onResolveFileFailed,
        messageAttachmentResolver = messageAttachmentResolver,
    )
  }
}
