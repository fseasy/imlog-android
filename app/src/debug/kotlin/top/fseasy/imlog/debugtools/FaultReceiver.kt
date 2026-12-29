package top.fseasy.imlog.debugtools

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlin.concurrent.thread

class FaultReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != "top.fseasy.imlog.DEBUG_FAULT") return
    val pending = goAsync()
    thread(name = "debug-fault") {
      try {
        val store = FaultInjector.store(context)
        when (val mode = intent.getStringExtra("mode")) {
          "STATUS" -> Unit
          "OFF" -> store.arm(null)
          else -> store.arm(
              FaultRule(
                  FaultPoint.valueOf(requireNotNull(intent.getStringExtra("point"))),
                  FaultMode.valueOf(requireNotNull(mode)),
                  intent.getLongExtra("duration", 0),
              )
          )
        }
        val status = store.peek()?.toString() ?: "OFF"
        Log.i(FaultInjector.TAG, status)
        pending.setResult(-1, status, null)
      } catch (e: Exception) {
        Log.w(FaultInjector.TAG, "Rejected fault command", e)
        pending.setResult(0, "Rejected: ${e.message}", null)
      } finally {
        pending.finish()
      }
    }
  }
}
