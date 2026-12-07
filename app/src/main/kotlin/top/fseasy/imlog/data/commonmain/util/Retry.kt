package top.fseasy.imlog.data.commonmain.util

import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import timber.log.Timber

/**
 * A wrapper to retry.
 *
 * @exception CancellationException Will always rethrow it if occurs.
 */
suspend fun <T> retry(
    maxAttempts: Int,
    delayMs: Long,
    blockLogName: String,
    shouldRetry: (Throwable) -> Boolean,
    block: suspend () -> T,
): T {
  val totalAttempts = maxAttempts.coerceAtLeast(1)
  val actualDelayMs = delayMs.coerceAtLeast(1).milliseconds

  var attempt = 1
  while (true) {
    try {
      return block()
    } catch (e: Throwable) {
      // 1. Must throw CancellationException to ensure coroutine cancellation
      if (e is CancellationException) {
        throw e
      }
      // 2. check exception to see if it can retry.
      if (!shouldRetry(e)) {
        Timber.w(
            e,
            "%s attempt %d/%d reach non-retriable condition. Throw",
            blockLogName,
            attempt,
            totalAttempts,
        )
        throw e
      }
      // 3. if reach max attempts
      if (attempt >= totalAttempts) {
        Timber.w(
            e,
            "%s failed all (%d) attempts, raising last exception",
            blockLogName,
            totalAttempts,
        )
        throw e
      }
      // retry continue, log here and increase counter
      Timber.w(
          e,
          "%s attempt %d/%d failed, retrying in %d ms...",
          blockLogName,
          attempt,
          totalAttempts,
          delayMs,
      )
      attempt++
      delay(actualDelayMs + attempt.milliseconds)
    }
  }
}
