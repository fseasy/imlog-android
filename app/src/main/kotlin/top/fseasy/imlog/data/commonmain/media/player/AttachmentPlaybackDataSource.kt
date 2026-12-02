package top.fseasy.imlog.data.commonmain.media.player

import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.AttachmentPlaybackInfo

/**
 * 定义一个用于 messageId -> PlaybackInfo 的 interface, 这个没法直接注入，因为接口 [getPlaybackInfo] 其实无法单单由 messageId
 * 就计算出 path 信息；当前设置下，它必须要有 (signInUserId, topicId) 的信息；
 *
 * 所以，它没有被定义成 di, 而是在 factory 里闭包引入上述信息后直接构建。它本身很轻量，所以这没问题。
 */
fun interface AttachmentPlaybackDataSource {
  suspend fun getPlaybackInfo(
      messageId: MessageId,
  ): AttachmentPlaybackInfo?
}
