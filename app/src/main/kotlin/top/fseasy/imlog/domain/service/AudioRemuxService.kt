
package top.fseasy.imlog.domain.service

import top.fseasy.imlog.data.commonmain.model.AbsolutePathModel

interface AudioRemuxService {
  /**
   * 将 ADTS AAC 无损重封装为 M4A (MP4 容器)，不重新编码音频帧，以修复拖拽/时间戳精度。
   * 失败时抛出异常，并由实现层负责清理不完整的 targetPath。
   */
  suspend fun remuxAdtsToM4a(
    srcPath: AbsolutePathModel,
    targetPath: AbsolutePathModel,
  )
}