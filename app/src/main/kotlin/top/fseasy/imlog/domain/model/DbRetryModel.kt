package top.fseasy.imlog.domain.model

/** Used to define the db execution retry policy at the data layer. define in domain for UseCase */
enum class DbRetryModel {
  /** 不重试 */
  None,
  /** 仅针对主键冲突重试（适用于本地随机生成主键，如 UUIDv7，重试时重新生成 ID） */
  PkConflict,
  /** 仅针对数据库瞬态可恢复错误重试（如锁竞争 SQLITE_BUSY/LOCKED、临时 I/O 抖动） */
  TransientError,
  /** 主键冲突 + DB 瞬态错误都重试（仅适用于主键在事务内随机生成的场景） */
  AllRetriable,
}
