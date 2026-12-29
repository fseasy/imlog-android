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
      // REVIEW-IGNORE(R29): 仅文本和引用草稿接受写入抛错后等目标变化再保存；其他调用方单独审查。
      if (next is PersistTarget.Value && prev != next) {
        schedulePersistLatest(next)
      }
    }
    return result
  }

  /** 调用方需阻止并发状态迁移。写入后才发布终态，失败时发布回退状态并向上传播异常。 */
  suspend fun updateAndPersist(nextState: S, onFailureState: S = nextState) {
    withContext(NonCancellable + Dispatchers.IO) {
      dbPersistMutex.withLock {
        try {
          persistIfChanged(extractPersistTarget(nextState))
        } catch (e: Exception) {
          _state.value = onFailureState
          throw e
        }
        _state.value = nextState
      }
    }
  }

  /** 在锁内读取最新状态，跳过 Skip 和已保存的值。写入异常直接传给调用方。 */
  suspend fun persistLatestNow() {
    withContext(NonCancellable + Dispatchers.IO) {
      dbPersistMutex.withLock { persistIfChanged(extractPersistTarget(_state.value)) }
    }
  }

  private suspend fun persistIfChanged(target: PersistTarget<P>) {
    if (target is PersistTarget.Value && target.value != lastPersistedValue) {
      persist(target.value)
      lastPersistedValue = target.value
    }
  }

  private fun schedulePersistLatest(expected: PersistTarget.Value<P>) =
      appScope.launchCatching(onError = onPersistError) {
        withContext(NonCancellable + Dispatchers.IO) {
          dbPersistMutex.withLock {
            // 旧的自动保存任务不能在显式提交回退之后重新写入草稿。
            if (extractPersistTarget(_state.value) == expected) persistIfChanged(expected)
          }
        }
      }
}
