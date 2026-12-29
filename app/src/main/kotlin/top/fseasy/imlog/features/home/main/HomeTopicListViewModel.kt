package top.fseasy.imlog.features.home.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.topic.DeleteTopicUseCase

@HiltViewModel(assistedFactory = HomeTopicListViewModel.Factory::class)
class HomeTopicListViewModel
@AssistedInject
constructor(
    @Assisted("userId") userIdRaw: String,
    private val topicRepository: TopicRepository,
    private val deleteTopicUseCase: DeleteTopicUseCase,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(
        @Assisted("userId") userIdRaw: String,
    ): HomeTopicListViewModel
  }

  private val logger: Logger = KermitLoggers.viewModel
  val userId = UserId(userIdRaw)

  private val _uiEvent = Channel<HomeTopicUiEvent>(Channel.BUFFERED)
  val uiEvent = _uiEvent.receiveAsFlow()

  val topicListUiStateFlow: StateFlow<HomeTopicListUiState> =
      topicRepository
          .observeHomeTopics(userId)
          .map { topics ->
            HomeTopicListUiState(
                loading = false,
                topics = topics.map { it.toUiModel(currentUserId = userId) },
            )
          }
          .flowOn(Dispatchers.Default)
          .stateIn(
              scope = viewModelScope,
              started = SharingStarted.WhileSubscribed(5000),
              initialValue = HomeTopicListUiState(loading = true),
          )

  fun pinTopic(topicId: TopicId, currentPinState: Boolean) {
    viewModelScope.launch {
      runSuspendCatching {
        // REVIEW-IGNORE(R05): V1 删除话题会级联删除偏好，列表刷新前发出的置顶请求可忽略零行。
        topicRepository.pinTopic(
            userId = userId,
            topicId = topicId,
            pinned = !currentPinState,
        )
      }
          .onFailure { e ->
            logger.w(e) { "Failed to toggle pin for $topicId" }
            _uiEvent.send(HomeTopicUiEvent.ShowError(HomeTopicActionError.TogglePinFailed))
          }
    }
  }

  fun archiveTopic(topicId: TopicId, currentArchivedState: Boolean) {
    viewModelScope.launch {
      runSuspendCatching {
        topicRepository.archiveTopic(
            userId = userId,
            topicId = topicId,
            archived = !currentArchivedState,
        )
      }
          .onFailure { e ->
            logger.w(e) { "Failed to toggle archive for $topicId" }
            _uiEvent.send(HomeTopicUiEvent.ShowError(HomeTopicActionError.ToggleArchiveFailed))
          }
    }
  }

  fun deleteTopic(topicId: TopicId) {
    viewModelScope.launch {
      runSuspendCatching { deleteTopicUseCase(userId = userId, topicId = topicId) }
          .onFailure { e ->
            logger.w(e) { "Failed to delete topic $topicId" }
            _uiEvent.send(HomeTopicUiEvent.ShowError(HomeTopicActionError.DeleteTopicFailed))
          }
    }
  }
}
