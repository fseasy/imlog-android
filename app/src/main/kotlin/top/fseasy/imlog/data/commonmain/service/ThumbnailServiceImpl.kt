package top.fseasy.imlog.data.commonmain.service

// TODO: use this when KMP
// import top.fseasy.imlog.data.commonmain.media.disableHardwareBitmap
// import top.fseasy.imlog.data.commonmain.media.encodeToImageBytes
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import top.fseasy.imlog.data.commonmain.media.VideoThumbnailExtractor
import top.fseasy.imlog.data.media.disableHardwareBitmap
import top.fseasy.imlog.data.media.encodeToImageBytes
import top.fseasy.imlog.domain.service.ThumbnailGenerateRequest
import top.fseasy.imlog.domain.service.ThumbnailService

class ThumbnailServiceImpl(
    private val platformContext: PlatformContext,
    private val globalImageLoader: ImageLoader,
    private val videoExtractor: VideoThumbnailExtractor,
) : ThumbnailService {

  // 限制后台图片缩略图并发，避免占满 globalImageLoader 解码槽位影响 UI 刷图
  private val imageSemaphore = Semaphore(permits = MAX_IMAGE_CONCURRENCY)

  override suspend fun generateImageThumbnail(request: ThumbnailGenerateRequest): ByteArray =
      imageSemaphore.withPermit {
        val (targetW, targetH) =
            request.scale.calculateScaledDimension(
                request.inputWidth,
                request.inputHeight,
            )
        val imageRequest =
            ImageRequest.Builder(platformContext)
                .data(request.input)
                .disableHardwareBitmap()
                .precision(Precision.EXACT)
                .scale(Scale.FIT)
                .size(targetW, targetH)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.DISABLED)
                .crossfade(false)
                .build()

        when (val result = globalImageLoader.execute(imageRequest)) {
          is SuccessResult ->
              result.image
                  .toBitmap() // 注意：Coil 管理的 bitmap 不要手动 recycle
                  .encodeToImageBytes(
                      quality = request.quality,
                      format = request.format,
                  )
          is ErrorResult ->
              throw RuntimeException(
                  "Coil failed to generate image thumbnail: $request",
                  result.throwable,
              )
        }
      }

  override suspend fun generateVideoThumbnail(request: ThumbnailGenerateRequest): ByteArray =
      videoExtractor.extractThumbnail(request)

  private companion object {
    const val MAX_IMAGE_CONCURRENCY = 2
  }
}
