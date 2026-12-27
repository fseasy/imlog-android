package top.fseasy.imlog.domain.port.task

sealed interface BackgroundTaskState {
  data object NotFound : BackgroundTaskState
  data object Enqueued : BackgroundTaskState
  data object Blocked : BackgroundTaskState
  data class Running(val step: String?, val completed: Int, val total: Int) : BackgroundTaskState
  data object Succeeded : BackgroundTaskState
  data class Failed(val message: String?) : BackgroundTaskState
  data object Cancelled : BackgroundTaskState
}
