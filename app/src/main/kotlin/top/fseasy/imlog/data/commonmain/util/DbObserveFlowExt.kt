package top.fseasy.imlog.data.commonmain.util

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import timber.log.Timber

sealed interface ObserveResult<out T> {
  data class Success<T>(val data: T) : ObserveResult<T>

  data class Error(val cause: Throwable) : ObserveResult<Nothing>
}

fun <T> ObserveResult<T>.getOrNull(): T? =
    when (this) {
      is ObserveResult.Success -> data
      is ObserveResult.Error -> null
    }

/**
 * Catch 2 type exceptions:
 * 1. flow construction stage (build db query and flow) by `try-catch`
 * 2. flow execution stage by `Flow.catch`
 */
inline fun <T> safeObserveFlow(
    crossinline logMessage: () -> String,
    crossinline builder: () -> Flow<T>,
): Flow<ObserveResult<T>> =
    object : Flow<ObserveResult<T>> {
          override suspend fun collect(collector: FlowCollector<ObserveResult<T>>) {
            builder().map<T, ObserveResult<T>> { ObserveResult.Success(it) }.collect(collector)
          }
        }
        .catch { e ->
          if (e is CancellationException) throw e
          Timber.e(e, "%s", logMessage())
          emit(ObserveResult.Error(e))
        }

/**
 * Catch 2 type exceptions and map it to null
 * 1. flow construction stage (build db query and flow) by `try-catch`
 * 2. flow execution stage by `Flow.catch`
 */
inline fun <T> safeObserveFlowOrNull(
    crossinline logMessage: () -> String,
    crossinline builder: () -> Flow<T?>,
): Flow<T?> = safeObserveFlow(logMessage, builder).map { it.getOrNull() }
