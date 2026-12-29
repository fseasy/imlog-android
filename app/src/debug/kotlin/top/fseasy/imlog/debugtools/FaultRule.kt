package top.fseasy.imlog.debugtools

internal enum class FaultMode { THROW_ONCE, THROW_ALWAYS, DELAY, CANCEL_WORK }

internal data class FaultRule(val point: FaultPoint, val mode: FaultMode, val duration: Long = 0) {
  init {
    require(if (mode == FaultMode.DELAY) duration in 1L..120_000L else duration == 0L)
    if (mode == FaultMode.CANCEL_WORK) {
      require(point == FaultPoint.WORK_FOREGROUND || point == FaultPoint.MIGRATION_EXECUTION)
    }
  }

  val persistent get() = mode == FaultMode.THROW_ALWAYS
}

/** Replace the single armed rule atomically. Consume before executing, even across restarts. */
internal class FaultStore(
    private val read: () -> FaultRule?,
    private val write: (FaultRule?) -> Unit,
) {
  @Synchronized fun arm(rule: FaultRule?) = write(rule)

  @Synchronized fun peek() = read()

  @Synchronized fun take(point: FaultPoint): FaultRule? {
    val rule = read()?.takeIf { it.point == point } ?: return null
    if (!rule.persistent) write(null)
    return rule
  }
}
