package top.fseasy.imlog.features.home.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.domain.model.message.TimelineMessage
import top.fseasy.imlog.domain.player.MediaPlaybackController
import top.fseasy.imlog.domain.player.MediaPlaybackTarget
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.domain.usecase.pathpolicy.AttachmentPathUseCase
import top.fseasy.imlog.domain.usecase.pathpolicy.StoragePathUseCase

/**
 * Conversation view model.
 *
 * It holds
 * 1. media-play (ExoPlayer) interface, used in timeline(message bubble) & fullscreen part
 *    play/pause, playing state. => Unstable Api annotation source, propagated from the lower
 *    ExoPlayer.
 * 2. FullScreen model building
 * 3. UiEffect, especially showing-snackbar, which will be used in children components
 * 4. uiState: topic model.
 *
 * Special Logic:
 * - mark topic read when init
 */
@UnstableApi
@HiltViewModel(assistedFactory = ConversationViewModel.Factory::class)
class ConversationViewModel
@Inject
constructor(
    @Assisted val userId: UserId,
    @Assisted val topicId: TopicId,
    topicRepository: TopicRepository,
    private val attachmentPathUseCase: AttachmentPathUseCase,
    mediaPlaybackControllerFactory: MediaPlaybackController.Factory,
) : ViewModel() {

  /** For Hilt injection on assisted param */
  @AssistedFactory
  interface Factory {
    fun create(userId: UserId, topicId: TopicId): ConversationViewModel
  }

  private val _uiEvents = Channel<ConversationUiEvent>(Channel.BUFFERED)
  val uiEvents = _uiEvents.receiveAsFlow()

  private val mediaPlaybackController: MediaPlaybackController =
      mediaPlaybackControllerFactory
          .create(
              onResolveFileFailed = {
                _uiEvents.trySend(
                    ConversationUiEvent.ShowGeneralNotice(GeneralNotice.FailedToResolveFile),
                )
              },
          )
          .also(::addCloseable)

  // For audio/voice message playing position cache
  val activeMediaPlaybackState = mediaPlaybackController.playbackState
  val activeMediaPlayPosition = mediaPlaybackController.playPositionState
  val videoSurfaceSource = mediaPlaybackController.videoSurfaceSource

  val basicUiStateFlow =
      topicRepository
          .observeTopicOrNull(topicId)
          .map { topic ->
            if (topic == null) {
              ConversationBasicUiState.Error("topic is null for $topicId")
            } else {
              ConversationBasicUiState.Success(topic = topic)
            }
          }
          .stateIn(
              scope = viewModelScope,
              started = SharingStarted.WhileSubscribed(5.seconds),
              initialValue = ConversationBasicUiState.Loading,
          )

  init {
    viewModelScope.launch {
      runSuspendCatching { topicRepository.markTopicAsRead(userId = userId, topicId = topicId) }
          .onFailure { e ->
            Timber.w(e, "Failed to mark topic [$topicId] as read")
          }
    }
  }

  fun getMediaCachedPlayPosition(target: MediaPlaybackTarget): Duration =
      mediaPlaybackController.getCachedPlayPosition(target)

  fun toggleMediaPlay(target: MediaPlaybackTarget) {
    mediaPlaybackController.togglePlayPause(target)
  }

  fun seekMedia(target: MediaPlaybackTarget, ratio: Float) {
    mediaPlaybackController.seekToRatio(target, ratio)
  }

  /** Cycle Playback Speed in range of {1, 1.5, 2}. Only work when trigger id == playing id */
  fun cycleMediaPlaybackSpeed(triggerTarget: MediaPlaybackTarget) {
    mediaPlaybackController.cyclePlaybackSpeed(triggerTarget)
  }

  fun stopMediaIfActive(target: MediaPlaybackTarget) {
    mediaPlaybackController.stopIfActive(target)
  }

  fun stopAllMedia() {
    mediaPlaybackController.stopAndReset()
  }

  /** Create the OpenFileChoose intent for GenericFile Message. Send UI Effect when success */
  fun createOpenFileIntentForGenericFileMessage(
      message: TimelineMessage,
  ) {
    // limit the message type
    val content = (message.content as? MessageContent.GenericFile)
    if (content == null) {
      Timber.w("call createOpenFileIntentForGenericFileMessage while content = ${message.content}")
      return
    }
    viewModelScope.launch {
      val storagePath =
          attachmentPathUseCase.queryStoredRawFilePath(
              message.id,
              userId = userId,
              topicId = topicId,
          )
      if (storagePath == null) {
        _uiEvents.send(
            ConversationUiEvent.ShowGeneralNotice(
                GeneralNotice.FailedToResolveFileWithName(content.displayFilename),
            ),
        )
      } else {
        _uiEvents.send(ConversationUiEvent.OpenFileWithChooser(storagePath))
      }
    }
  }

  fun onSendUiEvent(event: ConversationUiEvent) = viewModelScope.launch { _uiEvents.send(event) }
}
