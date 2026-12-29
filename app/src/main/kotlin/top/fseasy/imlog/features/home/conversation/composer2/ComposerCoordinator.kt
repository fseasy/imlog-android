package top.fseasy.imlog.features.home.conversation.composer2

import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import top.fseasy.imlog.common.CloseableScope
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.launchCatching
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.di.ApplicationDefaultScope
import top.fseasy.imlog.domain.model.MessageBasicDraft
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UriStr
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.model.message.AttachmentHint
import top.fseasy.imlog.domain.model.message.PickedAttachmentInput
import top.fseasy.imlog.domain.policy.pathpolicy.VoiceDraftPathPolicy
import top.fseasy.imlog.domain.port.audio.VoiceDraftAudioProcessor
import top.fseasy.imlog.domain.port.audio.VoiceRecordingCoordinator
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.composer.SendTextMessageUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.SendPickedAttachmentsUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.SendVoiceMessageUseCase
import top.fseasy.imlog.features.home.conversation.ConversationUiEvent
import top.fseasy.imlog.features.home.conversation.composer2.voice.VoiceComposerStateHolder
import kotlin.time.Clock

/**
 * As a dependency aggregator. Collect all the composer holding states, will be injected to the ui
 * side.
 *
 * see [top.fseasy.imlog.features.home.conversation.ConversationViewModel] to know the whole
 * picture.
 *
 * @param topicIdRaw 注意，因为 kotlin 对 value class 的特殊处理，导致 hilt Assisted 注入会失败， 如下报错
 *     - `[ksp] java.lang.IllegalArgumentException: not a valid name: create-6kZWPVc` 需要使用无 value
 *       class 的对象。这里就用底层字符串。
 */
class ComposerCoordinator
@AssistedInject
constructor(
    @Assisted("topicId") topicIdRaw: String,
    @Assisted("userId") userIdRaw: String,
    @Assisted private val viewModelScope: CoroutineScope,
    @Assisted private val onSendUiEvent: (ConversationUiEvent) -> Unit,
    private val sendTextMessageUseCase: SendTextMessageUseCase,
    private val sendVoiceMessageUseCase: SendVoiceMessageUseCase,
    private val topicRepository: TopicRepository,
    private val messageRepository: MessageRepository,
    private val sendPickedAttachmentsUseCase: SendPickedAttachmentsUseCase,
    storageRepository: StorageRepository,
    voiceDraftPathPolicy: VoiceDraftPathPolicy,
    voiceDraftAudioProcessor: VoiceDraftAudioProcessor,
    recordingCoordinator: VoiceRecordingCoordinator,
    @ApplicationDefaultScope private val applicationDefaultScope: CoroutineScope,
) : CloseableScope by CloseableScope() // 注意这里是 类委托，不要再去实现 `override fun close()` 方法了！
{

  /** For Hilt injection on assisted param */
  @AssistedFactory
  interface Factory {
    fun create(
        @Assisted("userId") userIdRaw: String,
        @Assisted("topicId") topicIdRaw: String,
        viewModelScope: CoroutineScope,
        onSendUiEvent: (ConversationUiEvent) -> Unit,
    ): ComposerCoordinator
  }

  private val topicId = TopicId(topicIdRaw)
  private val userId = UserId(userIdRaw)

  private var sendTextJob: Job? = null

  val voiceComposerStateHolder =
      VoiceComposerStateHolder(
        viewModelScope = viewModelScope,
        appScope = applicationDefaultScope,
        recordingCoordinator = recordingCoordinator,
        topicId = topicId,
        userId = userId,
        storageRepository = storageRepository,
        topicRepository = topicRepository,
        draftPathUseCase = voiceDraftPathPolicy,
        draftAudioProcessor = voiceDraftAudioProcessor,
        sendVoiceDraft = ::sendVoiceDraft,
        onSendUiEvent = onSendUiEvent,
          )
          .also(::addCloseable)

  val quotedMessageDraftStateHolder =
      QuoteDraftStateHolder(
          userId = userId,
          topicId = topicId,
          topicRepository = topicRepository,
          messageRepository = messageRepository,
          viewModelScope = viewModelScope,
          appScope = applicationDefaultScope,
      )

  val textDraftStateHolder =
      TextDraftStateHolder(
              userId = userId,
              topicId = topicId,
              topicRepository = topicRepository,
              viewModelScope = viewModelScope,
              appScope = applicationDefaultScope,
          )
          .also(::addCloseable)

  val basicDraftLoadState =
      viewModelScope.initializeBasicDraft(
          load = { topicRepository.getMessageBasicDraft(userId = userId, topicId = topicId) },
          initialize = { draft ->
            quotedMessageDraftStateHolder.markInitialized(draft?.quotedMessageId)
            textDraftStateHolder.markInitialized(draft?.text)
          },
      )

  private val isBasicDraftReady: Boolean
    get() = basicDraftLoadState.value == BasicDraftLoadState.Ready

  /** After pressing Navigation Back of parent component, we should always pop back! */
  fun handleNavigationBack() {
    onSendUiEvent(ConversationUiEvent.PopBackStack)
  }

  /**
   * @param messageTypeHint if you know the messageType, set it to avoid get-metadata logic, or set
   *   AutoDetect
   */
  fun sendAttachments(
      uriStrs: List<UriStr>,
      messageTypeHint: AttachmentHint,
  ) {
    if (!isBasicDraftReady || uriStrs.isEmpty()) return
    val quotedMessageId = quotedMessageDraftStateHolder.currentQuotedMessageId
    applicationDefaultScope.launchCatching {
      val inputs = uriStrs.map { uriStr ->
        PickedAttachmentInput(
            uriStr = uriStr,
            hintMessageType = messageTypeHint,
        )
      }
      val sendResult =
          sendPickedAttachmentsUseCase(
              inputs = inputs,
              userId = userId,
              topicId = topicId,
              quotedMessageId = quotedMessageId,
              baseTimestamp = Clock.System.now(),
          )
      sendResult.toFailureNoticeOrNull()?.let {
        onSendUiEvent(ConversationUiEvent.ShowComposerSendFailureNotice(it))
      }
      if (sendResult.acceptedCount > 0) {
        quotedMessageId?.let { quotedMessageDraftStateHolder.clearQuotedMessageIfMatches(it) }
      }
    }
  }

  fun sendTextMessage() {
    if (!isBasicDraftReady || sendTextJob?.isActive == true) return
    val currentText = textDraftStateHolder.textFieldState.text.toString()
    if (currentText.isBlank()) return
    val quotedMessageId = quotedMessageDraftStateHolder.currentQuotedMessageId
    sendTextJob = applicationDefaultScope.launchCatching {
      // 1. save to db
      runSuspendCatching {
        sendTextMessageUseCase(
            topicId = topicId,
            senderId = userId,
            quotedMessageId = quotedMessageId,
            text = currentText,
            createdAt = Clock.System.now(),
        )
      }
          .onFailure { e ->
            KermitLoggers.usecase.w(e) { "Failed to send text, draft will be kept" }
            onSendUiEvent(
                ConversationUiEvent.ShowComposerSendFailureNotice(
                    ComposerSendFailureNotice.TotalFailureWithDraftRollback,
                ),
            )
          }
          .onSuccess {
            // 2. clean the text & quoted only after DB persistence succeeds
            textDraftStateHolder.clearTextIfMatchesInMainThread(currentText)
            quotedMessageId?.let { quotedMessageDraftStateHolder.clearQuotedMessageIfMatches(it) }
          }
    }
  }

  /** expose the sending result to let the downstream decide the next state */
  private suspend fun sendVoiceDraft(draft: VoiceDraft.Committed): Result<Unit> {
    if (!isBasicDraftReady) {
      return Result.failure(IllegalStateException("Basic draft is not ready"))
    }
    val quotedMessageId = quotedMessageDraftStateHolder.currentQuotedMessageId
    // NOTE: here we don't send UiEvent when failure as it'll be processed in downstream for more
    // accurate information about if draft could be saved
    return runSuspendCatching {
      sendVoiceMessageUseCase(
          draft = draft,
          userId = userId,
          topicId = topicId,
          quotedMessageId = quotedMessageId,
          messageTimestamp = Clock.System.now(),
      )
    }
        .onSuccess {
          quotedMessageId?.let { quotedMessageDraftStateHolder.clearQuotedMessageIfMatches(it) }
        }
  }
}

enum class BasicDraftLoadState {
  Loading,
  Ready,
  Failed,
}

// R28：仅成功读取（包括无草稿）后才初始化并启用自动保存。失败时保留原草稿，重新进入会话再读。
internal fun CoroutineScope.initializeBasicDraft(
    load: suspend () -> MessageBasicDraft?,
    initialize: suspend (MessageBasicDraft?) -> Unit,
): StateFlow<BasicDraftLoadState> {
  val state = MutableStateFlow(BasicDraftLoadState.Loading)
  launchCatching(
      onError = { error ->
        state.value = BasicDraftLoadState.Failed
        Timber.e(error, "Failed to initialize basic draft")
      },
  ) {
    initialize(load())
    state.value = BasicDraftLoadState.Ready
  }
  return state.asStateFlow()
}
