package top.fseasy.imlog.data.commonmain.util

import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import top.fseasy.imlog.common.KermitLoggers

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
        KermitLoggers.common.w(e) {
          "$blockLogName attempt $attempt/$totalAttempts reach non-retriable condition. Throw"
        }
        throw e
      }
      // 3. if reach max attempts
      if (attempt >= totalAttempts) {
        KermitLoggers.common.w(e) {
          "$blockLogName failed all ($totalAttempts) attempts, raising last exception"
        }
        throw e
      }
      // retry continue, log here and increase counter
      KermitLoggers.common.w(e) {
        "$blockLogName attempt $attempt/$totalAttempts failed, retrying in $delayMs ms..."
      }
      attempt++
      delay(actualDelayMs + attempt.milliseconds)
    }
  }
}
