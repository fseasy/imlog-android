package top.fseasy.imlog.data.commonmain.database

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import top.fseasy.imlog.domain.model.DbRetryModel
import top.fseasy.imlog.domain.repository.DbRunner
import top.fseasy.imlog.sqldelight.SqlDelightDb

/**
 * 降 database 的读、写、(读）写 transaction 封装起来：
 *
 * 1. 统一写操作的 dispatcher, 通过在 [CoroutineDispatcher] 层面限制 parallelism 防止写并发导致 sqlite 写并发问题
 *
 * 2. 复用这里的 retry、transaction 逻辑
 *
 * 但是，它不能支持 observer (Flow) 的创建，所以暴露一个 [readDbDispatcher] 供创建 flow 时使用
 */
class SqlDelightRunner(
    private val database: SqlDelightDb,
    private val generalIoDispatcher: CoroutineDispatcher,
    private val dbWriteDispatcher: CoroutineDispatcher,
) : DbRunner {

  /**
   * Used for reading operation in repository that can't be done in this runner => mainly for
   * Observing.
   *
   * NOTE: don't export write dispatcher, so repository can only call here `write`
   */
  val readDbDispatcher = generalIoDispatcher

  /**
   * 注意，只在需要 suspend ——也就是要切换到 io 线程时才调用这个。 如果 repo 要暴露底层的 sync read 接口，就直接用 database 而不是用这个包装。
   * 因为直接暴露后，上层必然是要用再用这里的 read/writeTransaction 包装的！
   *
   * 不能重复包装！
   */
  override suspend fun <T> read(
      retry: DbRetryModel,
      block: () -> T,
  ): T = runWithDispatcher(generalIoDispatcher, retry, block)

  /**
   * 注意，只在需要 suspend ——也就是要切换到 io 线程时才调用这个。 如果 repo 要暴露底层的 sync write 接口，就直接用 database 而不是用这个 包装。
   * 因为直接暴露后，上层必然是要用再用这里的 write/writeTransaction 包装的！
   *
   * 不能重复包装！
   */
  override suspend fun <T> write(
      retry: DbRetryModel,
      block: () -> T,
  ): T = runWithDispatcher(dbWriteDispatcher, retry, block)

  override suspend fun <T> writeTransaction(
      retry: DbRetryModel,
      block: () -> T,
  ): T =
      runWithDispatcher(dbWriteDispatcher, retry) {
        database.transactionWithResult {
          block()
        }
      }

  private suspend fun <T> runWithDispatcher(
      dispatcher: CoroutineDispatcher,
      retry: DbRetryModel,
      block: () -> T,
  ): T =
      withContext(dispatcher) {
        if (retry == DbRetryModel.None) {
          block()
        } else {
          retryWithDbModel(retryModel = retry) { block() }
        }
      }
}
