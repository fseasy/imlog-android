package top.fseasy.imlog.ui.commonmain

import androidx.compose.runtime.staticCompositionLocalOf
import top.fseasy.imlog.domain.model.StoragePathModel

sealed interface ExternalFileResult {
  /** 成功拉起外部应用或系统选择器 */
  data object Launched : ExternalFileResult

  /** 文件不存在或无法解析为可访问的 Uri */
  data object FileNotFound : ExternalFileResult

  /** 未找到可处理该类型文件的外部应用 */
  data object NoAppFound : ExternalFileResult

  /** 其他拉起失败（如权限异常等） */
  data class Failed(val cause: Throwable? = null) : ExternalFileResult
}

interface ExternalFileOpener {
  suspend fun openFile(
      path: StoragePathModel,
      mimeType: String? = null,
      displayName: String? = null,
  ): ExternalFileResult

  suspend fun openAudio(path: StoragePathModel): ExternalFileResult =
      openFile(path, mimeType = "audio/*")
}

interface ExternalFileSharer {
  suspend fun shareFile(
      path: StoragePathModel,
      mimeType: String? = null,
      displayName: String? = null,
  ): ExternalFileResult

  /** 后续如果需要多文件分享，也很容易直接在这里扩展 */
  // suspend fun shareFiles(paths: List<StoragePathModel>): ExternalFileResult
}

/** 同时需要打开和分享 */
interface ExternalFileActions : ExternalFileOpener, ExternalFileSharer

val LocalExternalFileActions =
    staticCompositionLocalOf<ExternalFileActions> {
      error("ExternalFileOpener not provided")
    }
