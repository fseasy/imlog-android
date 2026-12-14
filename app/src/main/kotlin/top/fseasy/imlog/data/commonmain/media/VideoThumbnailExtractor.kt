package top.fseasy.imlog.data.commonmain.media

import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest

/** delegate to each platform implementation. */
interface VideoThumbnailExtractor {
  suspend fun extractThumbnail(request: ThumbnailGenerateRequest): ByteArray
}
