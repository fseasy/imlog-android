package top.fseasy.imlog.features.home.conversation.composer2

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.PersistTarget
import top.fseasy.imlog.common.PersistedStateStore
import top.fseasy.imlog.common.TransitionDecision
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.TopicRepository
import kotlin.time.Duration.Companion.milliseconds

private sealed interface TextDraftSyncState {
  data object Initializing : TextDraftSyncState

  data class Ready(val text: String) : TextDraftSyncState
}

@OptIn(FlowPreview::class)
class TextDraftStateHolder(
    private val userId: UserId,
    private val topicId: TopicId,
    private val topicRepository: TopicRepository,
    private val viewModelScope: CoroutineScope,
    appScope: CoroutineScope,
) : AutoCloseable {

  private val store =
      PersistedStateStore<TextDraftSyncState, String>(
          initialState = TextDraftSyncState.Initializing,
          appScope = appScope,
          extractPersistTarget = { state ->
            when (state) {
              TextDraftSyncState.Initializing -> PersistTarget.Skip
              is TextDraftSyncState.Ready -> PersistTarget.Value(state.text)
            }
          },
          persist = { text ->
            topicRepository.setMessageDraftTextContent(
                userId = userId,
                topicId = topicId,
                draft = text.orEmpty(),
            )
          },
          onPersistError = { e -> KermitLoggers.usecase.e(e) { "Failed to persist text draft" } },
      )

  val textFieldState = TextFieldState(initialText = "")

  val isInitialized: StateFlow<Boolean> =
      store.state
          .map { it !is TextDraftSyncState.Initializing }
          .distinctUntilChanged()
          .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  val hasText: StateFlow<Boolean> = snapshotFlow {
    textFieldState.text.isNotBlank()
  }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  suspend fun markInitialized(initialDraftText: String?) {
    withContext(Dispatchers.Main.immediate) {
      if (store.state.value !is TextDraftSyncState.Initializing) return@withContext

      val normalized = initialDraftText.orEmpty()
      if (normalized.isNotEmpty()) {
        textFieldState.edit {
          if (length == 0) {
            append(normalized)
            placeCursorAtEnd()
          }
        }
      }

      store.markInitialized(
          initialState = TextDraftSyncState.Ready(normalized),
          initialPersistedValue = normalized,
      )
      startAutoSave()
    }
  }

  private fun startAutoSave() {
    snapshotFlow { textFieldState.text }
        .debounce(500.milliseconds)
        .distinctUntilChanged { old, new -> old.contentEquals(new) }
        .onEach { charSeq -> updatePersistTarget(charSeq.toString()) }
        .launchIn(viewModelScope)
  }

  /**
   * it's required to call clearText in main thread (as it's bind to UI). If caller was not in Main
   * Thread (like in background coroutine), use this version!
   */
  suspend fun clearTextIfMatchesInMainThread(expectedText: String) {
    withContext(Dispatchers.Main.immediate) { syncClearTextIfMatches(expectedText) }
  }

  fun syncClearTextIfMatches(expectedText: String) {
    if (store.state.value is TextDraftSyncState.Initializing) return
    if (textFieldState.text.contentEquals(expectedText)) {
      textFieldState.clearText()
      updatePersistTarget("")
    }
  }

  override fun close() {
    updatePersistTarget(textFieldState.text.toString())
  }

  private fun updatePersistTarget(text: String) {
    store.tryTransition { current ->
      when (current) {
        TextDraftSyncState.Initializing -> TransitionDecision.Skip
        is TextDraftSyncState.Ready ->
            if (current.text == text) TransitionDecision.Skip
            else TransitionDecision.Next(TextDraftSyncState.Ready(text))
      }
    }
  }
}
