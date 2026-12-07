package top.fseasy.imlog.data.commonmain.model

import top.fseasy.imlog.domain.model.CopyFileError

sealed interface FileCopyResult {
  data class Success(val bytesCopied: Long) : FileCopyResult

  data class Failure(val error: CopyFileError) : FileCopyResult
}
