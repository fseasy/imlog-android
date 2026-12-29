package top.fseasy.imlog.features.share

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.composer.ReceiveShareUseCase

internal sealed interface SaveState {
  data object Ready : SaveState
  data object Saving : SaveState
  data object Failed : SaveState
  data class Saved(val topicToOpen: TopicId?) : SaveState

  val busy: Boolean get() = this == Saving || this is Saved
}

@HiltViewModel
internal class ShareViewModel @Inject constructor(
    private val topics: TopicRepository,
    private val receiveShare: ReceiveShareUseCase,
) : ViewModel() {
  var state by mutableStateOf<SaveState>(SaveState.Ready)
    private set

  fun observeTopics(userId: UserId) = topics.observeHomeTopics(userId)

  fun save(userId: UserId, topicId: TopicId, share: IncomingShare, openTopic: Boolean) {
    if (state.busy) return
    state = SaveState.Saving
    viewModelScope.launch {
      runSuspendCatching { receiveShare(userId, topicId, share.images, share.text) }
          .onSuccess { state = SaveState.Saved(topicId.takeIf { openTopic }) }
          .onFailure {
            KermitLoggers.viewModel.w(it) { "Failed to save incoming share" }
            state = SaveState.Failed
          }
    }
  }
}
