package top.fseasy.imlog.debugtools

import android.content.Context
import java.util.UUID

internal object FaultInjector {
  suspend fun check(context: Context, point: FaultPoint, workId: UUID? = null) = Unit
}
