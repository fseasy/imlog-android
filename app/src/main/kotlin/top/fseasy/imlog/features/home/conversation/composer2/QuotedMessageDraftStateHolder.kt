package top.fseasy.imlog.features.home.conversation.composer2

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import timber.log.Timber
import top.fseasy.imlog.common.ObserveResult
import top.fseasy.imlog.common.PersistTarget
import top.fseasy.imlog.common.PersistedStateStore
import top.fseasy.imlog.common.TransitionDecision
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.MessageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.toUiModel

sealed interface QuoteDraftUiState {
  data object Initializing : QuoteDraftUiState

  data class Ready(val quotedMessageId: MessageId? = null) : QuoteDraftUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class QuoteDraftStateHolder(
    private val userId: UserId,
    private val topicId: TopicId,
    private val topicRepository: TopicRepository,
    private val messageRepository: MessageRepository,
    viewModelScope: CoroutineScope,
    appScope: CoroutineScope,
) {
  private val store =
      QuotedMessageIdStateStore(
          appScope = appScope,
          persistQuotedMessageId = { quotedId ->
            topicRepository.setMessageDraftQuotedMessageId(
                userId = userId,
                topicId = topicId,
                quotedMessageId = quotedId,
            )
          },
      )

  val isInitialized: StateFlow<Boolean> =
      store.state
          .map { it !is QuoteDraftUiState.Initializing }
          .distinctUntilChanged()
          .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  val quotedMessage: StateFlow<QuotedMessageUiModel?> =
      store.state
          .map { (it as? QuoteDraftUiState.Ready)?.quotedMessageId }
          .distinctUntilChanged()
          .flatMapLatest { messageId ->
            if (messageId == null) flowOf(null)
            else
                messageRepository.observeQuotedMessage(messageId).map {
                  when (it) {
                    is ObserveResult.Error -> null
                    is ObserveResult.Success -> it.data.toUiModel(signInUserId = userId)
                  }
                }
          }
          .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  val currentQuotedMessageId: MessageId?
    get() = (store.state.value as? QuoteDraftUiState.Ready)?.quotedMessageId

  suspend fun markInitialized(initialQuotedMessageId: MessageId?) =
      store.markInitialized(initialQuotedMessageId)

  fun quoteMessage(messageId: MessageId) = store.quote(messageId)

  /** Clear without any checking. intended for UI callback */
  fun clearQuotedMessage() = store.clear()

  /** Clear with checking if it matched. intended for ViewModel race condition. */
  fun clearQuotedMessageIfMatches(expectedId: MessageId) = store.clearIfMatches(expectedId)
}

private class QuotedMessageIdStateStore(
    appScope: CoroutineScope,
    persistQuotedMessageId: suspend (MessageId?) -> Unit,
) {
  private val store =
      PersistedStateStore<QuoteDraftUiState, MessageId>(
          initialState = QuoteDraftUiState.Initializing,
          appScope = appScope,
          extractPersistTarget = { state ->
            when (state) {
              QuoteDraftUiState.Initializing -> PersistTarget.Skip
              is QuoteDraftUiState.Ready -> PersistTarget.Value(state.quotedMessageId)
            }
          },
          persist = persistQuotedMessageId,
          onPersistError = { e -> Timber.e(e, "Failed to persist quotedMessageId") },
      )

  val state: StateFlow<QuoteDraftUiState>
    get() = store.state

  suspend fun markInitialized(initialQuotedMessageId: MessageId?) {
    store.markInitialized(
        initialState = QuoteDraftUiState.Ready(initialQuotedMessageId),
        initialPersistedValue = initialQuotedMessageId,
    )
  }

  fun quote(messageId: MessageId) {
    store.tryTransition { current ->
      when (current) {
        QuoteDraftUiState.Initializing -> TransitionDecision.Skip
        is QuoteDraftUiState.Ready ->
            if (current.quotedMessageId == messageId) TransitionDecision.Skip
            else TransitionDecision.Next(QuoteDraftUiState.Ready(messageId))
      }
    }
  }

  fun clear() = clearInternal(expectedId = null)

  fun clearIfMatches(expectedId: MessageId) = clearInternal(expectedId = expectedId)

  private fun clearInternal(expectedId: MessageId?) {
    store.tryTransition { current ->
      when (current) {
        QuoteDraftUiState.Initializing -> TransitionDecision.Skip
        is QuoteDraftUiState.Ready ->
            if (
                current.quotedMessageId == null ||
                    (expectedId != null && current.quotedMessageId != expectedId)
            ) {
              TransitionDecision.Skip
            } else {
              TransitionDecision.Next(QuoteDraftUiState.Ready(null))
            }
      }
    }
  }
}
