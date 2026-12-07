package top.fseasy.imlog.domain.repository

import top.fseasy.imlog.domain.model.DbRetryModel

interface DbRunner {

  /**
   * 并发只读操作（WAL 模式下多线程安全并发，不开启事务）。 适用于所有 SELECT 查询。
   *
   * rule: 内部操作都在 Dispacters.IO 下操作
   */
  suspend fun <T> read(
      retry: DbRetryModel = DbRetryModel.None,
      block: () -> T,
  ): T

  /**
   * 单条写操作（走单写队列串行执行，不显式开启事务）。 适用于单条 insert / update / delete。
   *
   * rule: 内部操作都在 Dispacters.IO 下操作
   */
  suspend fun <T> write(
      retry: DbRetryModel = DbRetryModel.AllRetriable,
      block: () -> T,
  ): T

  /**
   * 事务写操作（走单写队列串行执行 + 开启 SQLDelight 事务）。 适用于批量插入、多表联动修改等需要原子性的写操作。
   *
   * rule: 内部操作都在 Dispacters.IO 下操作
   */
  suspend fun <T> writeTransaction(
      retry: DbRetryModel = DbRetryModel.AllRetriable,
      block: () -> T,
  ): T
}
