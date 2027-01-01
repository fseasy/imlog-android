package top.fseasy.imlog.features.home.conversation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.port.player.MediaPlaybackController
import top.fseasy.imlog.domain.port.player.MediaPlaybackTarget
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.features.home.conversation.composer2.ComposerCoordinator
import top.fseasy.imlog.features.home.conversation.composer2.simplestyle.SimpleComposerUiStateHolder
import top.fseasy.imlog.features.home.conversation.composer2.voice.VoiceComposerMode
import top.fseasy.imlog.features.home.conversation.messagepresentation.MessageSession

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
 *
 * Organization:
 * ```
 * |          ViewModel                       |
 * | • mediaPlaybackController                |
 * └             |                           ─┘
 * ┌──────────────────────────────────────────┐
 * │ ComposerCoordinator (共享内核)            │
 * │ • textFieldState / isTextNotEmpty        │
 * │ • quotedMessage / quote / clearQuote     │
 * │ • voiceComposerStateHolder               │
 * │ • sendText / sendAttachments             │
 * └────────────────────┬─────────────────────┘
 *                      │ (只暴露 UI 无关能力)
 *     ┌────────────────┴──-──────────────┐
 *     ▼                                  ▼
 *   ┌─────────────────────────────┐ ┌───────────────────────────┐
 *   │ composer2/classic/          │ │ composer2/modern/ (未来)   │
 *   │ ClassicComposerUiStateHolder│ │ ModernComposerUiStateHolder│
 *   │ ClassicComposer             │ │ ModernComposer            │
 *   └─────────────────────────────┘ └───────────────────────────┘
 * ```
 *
 * @param userIdRaw 因为 value class 阻碍了 hilt @AssitedInject，会报错 (ksp
 *   java.lang.IllegalArgumentException: not a valid name: create-6kZWPVc)，只能用非 value class.
 *   这里用的原生串。
 */
@UnstableApi
@HiltViewModel(assistedFactory = ConversationViewModel.Factory::class)
class ConversationViewModel
@AssistedInject
constructor(
    @Assisted("userId") userIdRaw: String,
    @Assisted("topicId") topicIdRaw: String,
    savedStateHandle: SavedStateHandle,
    topicRepository: TopicRepository,
    private val messageRepository: MessageRepository,
    mediaPlaybackControllerFactory: MediaPlaybackController.Factory,
    composerCoordinatorFactory: ComposerCoordinator.Factory,
) : ViewModel() {

  /** For Hilt injection on assisted param */
  @AssistedFactory
  interface Factory {
    fun create(
        @Assisted("userId") userIdRaw: String,
        @Assisted("topicId") topicIdRaw: String,
    ): ConversationViewModel
  }

  val userId: UserId = UserId(userIdRaw)
  val topicId: TopicId = TopicId(topicIdRaw)

  internal val messages = MessageSession(savedStateHandle, viewModelScope, messageRepository, topicId, userId)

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

  // 共享内核
  val composerCoordinator: ComposerCoordinator =
      composerCoordinatorFactory
          .create(
              userIdRaw = userIdRaw,
              topicIdRaw = topicIdRaw,
              viewModelScope = viewModelScope,
              onSendUiEvent = _uiEvents::trySend,
          )
          .also(::addCloseable)

  private val classicUiStateHolder by lazy {
    SimpleComposerUiStateHolder(
        topicId = topicId,
        mediaPlaybackController = mediaPlaybackController,
        composerCoordinator = composerCoordinator,
        viewModelScope = viewModelScope,
    )
  }

  // 未来有多个配置时，是用下面的方式来实现基于配置的切换
  //  val composerPresentation: StateFlow<ComposerPresentation> =
  //    composerStyleFlow // 从配置仓库读取
  //      .map { style ->
  //        when (style) {
  //          ComposerStyle.Classic ->
  //            ComposerPresentation.Classic(composerCoordinator, classicUiStateHolder)
  //          // ComposerStyle.Modern -> ...
  //        }
  //      }
  //      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ...)
  // 现在直接赋值
  val composerPresentation = ComposerPresentation.Simple(composerCoordinator, classicUiStateHolder)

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
            KermitLoggers.viewModel.w(e) { "Failed to mark topic [$topicId] as read" }
          }
    }
  }

  fun getMediaCachedPlayPosition(target: MediaPlaybackTarget): Duration =
      mediaPlaybackController.getCachedPlayPosition(target)

  private val recording: Boolean
    get() = when (composerCoordinator.voiceComposerStateHolder.composerMode.value) {
      VoiceComposerMode.HoldRecording, is VoiceComposerMode.LockedRecording -> true
      else -> false
    }

  fun openMessage(target: MessagePresentation) {
    if (messages.target != null) return
    messages.open(target)
    if (target.destination == Destination.Video && !recording) {
      mediaPlaybackController.play(MediaPlaybackTarget.fromMessageId(target.id))
    }
  }

  fun pauseMedia() = mediaPlaybackController.pauseAll()

  fun leaveConversation() {
    pauseMedia()
    messages.target?.takeIf { it.destination == Destination.Video }?.let(messages::close)
  }

  fun onMessageDismissStarted(target: MessagePresentation) {
    if (messages.target !== target) return
    if (target.destination == Destination.Playback || target.destination == Destination.Video) {
      mediaPlaybackController.pauseIfActive(MediaPlaybackTarget.fromMessageId(target.id))
    }
  }

  fun toggleMediaPlay(target: MediaPlaybackTarget) {
    if (!recording) mediaPlaybackController.togglePlayPause(target)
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

  /** query storage path, if not null then sending UI Effect */
  fun requestOpenGenericFile(messageId: MessageId, displayName: String, mimeType: String?) {
    viewModelScope.launch {
      val attachmentFile =
          messageRepository.getAttachmentFilePath(
              messageId = messageId,
          )
      val persistedPath = attachmentFile?.paths?.persistedPath
      // Only open when persisted file is ready, to skip the leased cache file condition
      if (persistedPath == null) {
        _uiEvents.trySend(
            ConversationUiEvent.ShowGeneralNotice(GeneralNotice.AttachmentFileIsProcessing),
        )
      } else {
        _uiEvents.trySend(
            ConversationUiEvent.OpenFileWithChooser(
                persistedPath,
                displayName = displayName,
                mimeType = mimeType,
            ),
        )
      }
    }
  }
}
