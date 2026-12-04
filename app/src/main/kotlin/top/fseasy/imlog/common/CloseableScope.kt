package top.fseasy.imlog.common

import timber.log.Timber

/**
 * 实现类似 ViewModel ::addCloseable 的自动清理调用。使用示例：
 *
 * ```
 * class ComposerCoordinator
 * constructor(
 *    // ... 构造参数不变
 * ) : CloseableScope by CloseableScope() {
 *
 *  // 如果以后某天需要额外执行一段自定义释放逻辑，在 init 里写一行即可：
 *  // init { onClose { ... } }
 * }
 * ```
 */
interface CloseableScope : AutoCloseable {
  fun addCloseable(closeable: AutoCloseable)

  /** 链式注册语法糖，等价于 .also(::addCloseable) */
  fun <T : AutoCloseable> T.autoClose(): T = apply { addCloseable(this) }

  /** 注册一段自定义清理逻辑，避免子类去 override close(). 需要自定义清理时，在 init 里调用此方法即可！ */
  fun onClose(block: () -> Unit) {
    addCloseable { block() }
  }
}

fun CloseableScope(
    onCloseError: (Throwable) -> Unit = { Timber.e(it, "Failed to close resource") },
): CloseableScope = DefaultCloseableScope(onCloseError)

private class DefaultCloseableScope(
    private val onCloseError: (Throwable) -> Unit,
) : CloseableScope {

  private val lock = Any()
  private val closeables = LinkedHashSet<AutoCloseable>()
  private var isClosed = false

  override fun addCloseable(closeable: AutoCloseable) {
    val shouldCloseImmediately =
        synchronized(lock) {
          if (isClosed) {
            true
          } else {
            closeables.add(closeable)
            false
          }
        }
    if (shouldCloseImmediately) {
      closeSafely(closeable)
    }
  }

  override fun close() {
    val snapshot =
        synchronized(lock) {
          if (isClosed) return
          isClosed = true
          closeables.toList().also { closeables.clear() }
        }

    // 按注册逆序释放（后创建的先释放，更安全）
    for (i in snapshot.lastIndex downTo 0) {
      closeSafely(snapshot[i])
    }
  }

  private fun closeSafely(closeable: AutoCloseable) {
    try {
      closeable.close()
    } catch (t: Throwable) {
      onCloseError(t)
    }
  }
}
