package top.fseasy.imlog.debugtools

import android.content.Context
import android.util.Log
import androidx.work.WorkManager
import androidx.work.await
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal object FaultInjector {
  const val TAG = "ImlogFault"
  private var instance: FaultStore? = null

  @Synchronized
  fun store(context: Context): FaultStore {
    instance?.let { return it }
    val prefs = context.applicationContext.getSharedPreferences("debug_fault", Context.MODE_PRIVATE)
    return FaultStore(
        read = {
          prefs.getString("point", null)?.let {
            FaultRule(
                FaultPoint.valueOf(it),
                FaultMode.valueOf(checkNotNull(prefs.getString("mode", null))),
                prefs.getLong("duration", 0),
            )
          }
        },
        write = { rule ->
          val edit = prefs.edit().clear()
          if (rule != null) {
            edit.putString("point", rule.point.name)
                .putString("mode", rule.mode.name)
                .putLong("duration", rule.duration)
          }
          check(edit.commit()) { "Cannot persist fault rule" }
        },
    ).also { instance = it }
  }

  suspend fun check(context: Context, point: FaultPoint, workId: UUID? = null) {
    val rule = withContext(Dispatchers.IO) { store(context).take(point) } ?: return
    Log.i(TAG, "Triggered $rule")
    when (rule.mode) {
      FaultMode.THROW_ONCE, FaultMode.THROW_ALWAYS -> error("Injected failure at $point")
      FaultMode.DELAY -> delay(rule.duration)
      FaultMode.CANCEL_WORK -> {
        WorkManager.getInstance(context).cancelWorkById(requireNotNull(workId)).await()
        // Never enter the migration after requesting cancellation of this worker.
        throw CancellationException("Injected cancellation at $point")
      }
    }
  }
}
