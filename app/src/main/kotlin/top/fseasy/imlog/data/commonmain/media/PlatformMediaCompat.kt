package top.fseasy.imlog.data.commonmain.media

// TODO: enable when KMP
/// ** 禁用 Android Hardware Bitmap（非 Android 平台为 no-op） */
// expect fun ImageRequest.Builder.disableHardwareBitmap(): ImageRequest.Builder
//
/// ** 跨平台 Bitmap 编码压缩（内部切至 Dispatchers.Default） */
// expect suspend fun Bitmap.encodeToImageBytes(
//  quality: Int,
//  format: AppImageFormat,
// ): ByteArray
