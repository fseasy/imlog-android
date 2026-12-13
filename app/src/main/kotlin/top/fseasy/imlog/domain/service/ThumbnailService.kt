package top.fseasy.imlog.domain.service

import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.message.MediaDimension
import top.fseasy.imlog.domain.policy.TimelineMediaSpec
import top.fseasy.imlog.domain.policy.toEvenPx

sealed interface ThumbnailScale {
  fun calculateScaledDimension(inputWidth: Int, inputHeight: Int): MediaDimension

  /**
   * 按原图比例等比缩入 [maxWidth] x [maxHeight]，小图不放大。 对超长/超宽图通过 [minShortEdge] 保底短边清晰度，并由 [maxLongEdge]
   * 兜底内存安全。
   */
  data class ScaleToFit(
      val maxWidth: Int,
      val maxHeight: Int,
      val minShortEdge: Int = 0,
      val maxLongEdge: Int = maxOf(maxWidth, maxHeight),
  ) : ThumbnailScale {
    init {
      require(maxWidth > 0) { "maxWidth must > 0, given $maxWidth" }
      require(maxHeight > 0) { "maxHeight must > 0, given $maxHeight" }
      require(minShortEdge >= 0) { "minShortEdge must >= 0, given $minShortEdge" }
      require(maxLongEdge >= maxOf(maxWidth, maxHeight)) {
        "maxLongEdge must >= max(maxWidth, maxHeight)"
      }
    }

    override fun calculateScaledDimension(inputWidth: Int, inputHeight: Int): MediaDimension {
      require(inputWidth > 0 && inputHeight > 0) {
        "Input w=$inputWidth, h=$inputHeight are not valid"
      }

      val w = inputWidth.toDouble()
      val h = inputHeight.toDouble()

      // 1. 基础适配：不放大，等比缩入目标框
      var scale = minOf(1.0, maxWidth / w, maxHeight / h)

      // 2. 极端长图/宽图短边保底
      if (minShortEdge > 0) {
        val inputShortEdge = minOf(w, h)
        val inputLongEdge = maxOf(w, h)
        val desiredShortEdge = minOf(minShortEdge.toDouble(), inputShortEdge)

        if (inputShortEdge * scale < desiredShortEdge) {
          val minScaleForShortEdge = desiredShortEdge / inputShortEdge
          val maxScaleForLongEdge = maxLongEdge / inputLongEdge
          scale = minOf(1.0, maxScaleForLongEdge, maxOf(scale, minScaleForShortEdge))
        }
      }
      return MediaDimension(width = (w * scale).toEvenPx(), height = (h * scale).toEvenPx())
    }
  }
}

/** @param quality Value between 0 - 100 */
data class ThumbnailGenerateRequest(
    val input: AppManagedPathModel.Internal,
    val inputWidth: Int,
    val inputHeight: Int,
    val scale: ThumbnailScale,
    val quality: Int = TimelineMediaSpec.THUMBNAIL_COMPRESS_QUALITY,
    val format: AppImageFormat = TimelineMediaSpec.thumbnailCompressFormat,
) {
  init {
    require(inputWidth > 0 && inputHeight > 0) {
      "Input w=$inputWidth, h=$inputHeight must be positive"
    }
    require(quality in 0..100) {
      "quality must be in 0..100, given $quality"
    }
  }
}

interface ThumbnailService {
  /** @throws Exception won't catch any exception. */
  suspend fun generateImageThumbnail(request: ThumbnailGenerateRequest): ByteArray

  /** @throws Exception won't catch any exception. */
  suspend fun generateVideoThumbnail(request: ThumbnailGenerateRequest): ByteArray
}
