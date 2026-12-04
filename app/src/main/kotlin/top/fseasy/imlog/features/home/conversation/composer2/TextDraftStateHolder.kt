package top.fseasy.imlog.features.home.conversation.composer2

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.common.launchCatching
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.TopicRepository

private sealed interface TextDraftSyncState {
  data object Initializing : TextDraftSyncState

  data class Ready(val lastSavedText: String?) : TextDraftSyncState
}

@OptIn(FlowPreview::class)
class TextDraftStateHolder(
    private val userId: UserId,
    private val topicId: TopicId,
    private val topicRepository: TopicRepository,
    private val viewModelScope: CoroutineScope,
    private val appScope: CoroutineScope,
) : AutoCloseable {

  val textFieldState = TextFieldState(initialText = "")
  private var syncState: TextDraftSyncState = TextDraftSyncState.Initializing

  private val _isInitialized = MutableStateFlow(false)
  val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

  val hasText: StateFlow<Boolean> = snapshotFlow {
    textFieldState.text.isNotBlank()
  }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  suspend fun markInitialized(initialDraftText: String?) {
    withContext(Dispatchers.Main.immediate) {
      if (_isInitialized.value) return@withContext
      syncState = TextDraftSyncState.Ready(lastSavedText = initialDraftText)

      if (!initialDraftText.isNullOrEmpty()) {
        textFieldState.edit {
          if (length == 0) {
            append(initialDraftText)
            placeCursorAtEnd()
          }
        }
      }

      _isInitialized.value = true
      startAutoSave()
    }
  }

  private fun startAutoSave() {
    snapshotFlow { textFieldState.text }
        .debounce(500.milliseconds)
        .distinctUntilChanged { old, new -> old.contentEquals(new) }
        .onEach { charSeq ->
          val lastSaved = (syncState as? TextDraftSyncState.Ready)?.lastSavedText
          if (charSeq.contentEquals(lastSaved)) return@onEach

          val textToSave = charSeq.toString()
          try {
            topicRepository.setMessageDraftTextContent(
                userId = userId,
                topicId = topicId,
                draft = textToSave,
            )
            syncState = TextDraftSyncState.Ready(lastSavedText = textToSave)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Timber.e(e, "Failed to auto-save text draft")
          }
        }
        .launchIn(viewModelScope)
  }

  suspend fun clearAfterSent() {
    withContext(Dispatchers.Main.immediate) {
      if (!_isInitialized.value) return@withContext
      textFieldState.clearText()
    }
  }

  override fun close() {
    val state = syncState as? TextDraftSyncState.Ready ?: return
    val currentText = textFieldState.text
    if (currentText.contentEquals(state.lastSavedText)) return

    val textToSave = currentText.toString()
    appScope.launchCatching {
      topicRepository.setMessageDraftTextContent(
          userId = userId,
          topicId = topicId,
          draft = textToSave,
      )
    }
  }
}
