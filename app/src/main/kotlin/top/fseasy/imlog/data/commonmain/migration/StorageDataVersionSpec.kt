package top.fseasy.imlog.data.commonmain.migration

/**
 * Storage data version
 *
 * will be used in [top.fseasy.imlog.domain.port.storage.StorageDataMigrationRunner],
 * [top.fseasy.imlog.domain.model.UserInitData]
 */
internal object StorageDataVersionSpec {
  /**
   * VERSION 0
   *
   * ==> database 1.sqm
   * 1. `!` bug: 未能正确创建 $appName-storage subdir as root dir
   * 2. db only save filename
   * 3. storage data has deeper hierarchy, like `/2026-12/day-01-10-utc/`
   */
  const val V0_LEGACY: Int = 0

  /** 已修复 SharedRoot `!` bug（数据已收拢至 `imlog-storage/`） */
  const val V1_ROOT_SUBDIR_WRAPPED: Int = 1

  /** flat storage layout */
  const val V2_STORAGE_LAYOUT_FLATTENED: Int = 2

  const val CURRENT_VERSION: Int = V2_STORAGE_LAYOUT_FLATTENED
}
