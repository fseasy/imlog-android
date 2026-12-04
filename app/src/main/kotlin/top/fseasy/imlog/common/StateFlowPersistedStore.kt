package top.fseasy.imlog.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

sealed interface PersistTarget<out P> {
  /** 尚未就绪（如 Initializing）的状态——状态正恢复中，不应该落盘 */
  data object Skip : PersistTarget<Nothing>

  /** 需要落盘的目标值（value 为 null 表示清空 DB 中的记录） */
  data class Value<P>(val value: P?) : PersistTarget<P>
}

class PersistedStateStore<S, P>(
    initialState: S,
    private val appScope: CoroutineScope,
    private val extractPersistTarget: (S) -> PersistTarget<P>,
    private val persist: suspend (P?) -> Unit,
    private val onPersistError: (Throwable) -> Unit = { Timber.e(it, "Failed to persist state") },
) {
  private val _state = MutableStateFlow(initialState)
  val state: StateFlow<S> = _state.asStateFlow()

  private val dbPersistMutex = Mutex()
  private var lastPersistedValue: P? = null

  /** init 加载完成后调用一次，建立落盘基准并离开 Initializing，不触发写库 */
  suspend fun markInitialized(
      initialState: S,
      initialPersistedValue: P?,
  ) {
    dbPersistMutex.withLock {
      lastPersistedValue = initialPersistedValue
      _state.update { initialState }
    }
  }

  /** 原子 CAS 状态迁移；若待持久化目标发生变化，自动异步触发最新值写库 */
  fun tryTransition(
      decide: (current: S) -> TransitionDecision<S>,
  ): TransitionResult<S> {
    val result = _state.tryTransition(decide)
    if (result is TransitionResult.Done) {
      val prev = extractPersistTarget(result.previous)
      val next = extractPersistTarget(result.current)
      if (next is PersistTarget.Value && prev != next) {
        schedulePersistLatest()
      }
    }
    return result
  }

  /** 适用于已经在 appScope + NonCancellable 内的挂起迁移（阻塞至落库完成） */
  suspend fun updateAndPersist(nextState: S) {
    _state.update { nextState }
    persistLatestNow()
  }

  /** 显式等待当前最新状态完成落库，锁内总是读取最新 _state.value 并跳过重复状态 */
  suspend fun persistLatestNow() {
    withContext(NonCancellable + Dispatchers.IO) {
      dbPersistMutex.withLock {
        val target = extractPersistTarget(_state.value)
        if (target !is PersistTarget.Value) return@withLock
        if (target.value != lastPersistedValue) {
          runSuspendCatching { persist(target.value) }
              .onSuccess { lastPersistedValue = target.value }
              .onFailure(onPersistError)
        }
      }
    }
  }

  private fun schedulePersistLatest() = appScope.launchCatching { persistLatestNow() }
}
