package top.fseasy.imlog.domain.service

import top.fseasy.imlog.domain.model.AppManagedPathModel

interface AudioRemuxService {
  /**
   * 将 ADTS AAC 无损重封装为 M4A (MP4 容器)，不重新编码音频帧，以修复拖拽/时间戳精度。 失败时抛出异常。
   *
   * @param srcPath 目前仅支持 app 内部文件
   */
  suspend fun remuxAdtsToM4a(
      srcPath: AppManagedPathModel.Internal,
      targetPath: AppManagedPathModel.Internal,
  ): kotlin.time.Duration
}
