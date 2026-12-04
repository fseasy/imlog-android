package top.fseasy.imlog.features.home.conversation.composer2

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.common.launchCatching
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageUiModel

private sealed interface TextSyncState {
  /** 正在从 DB 加载草稿；记录加载完成前是否已经发过消息 */
  data class Loading(val sentBeforeLoaded: Boolean = false) : TextSyncState

  /** 加载已完成；记录 DB 中最近一次已持久化的文本 */
  data class Ready(val lastSavedText: String?) : TextSyncState
}

private sealed interface QuoteSyncState {
  val currentId: MessageId?
  val isClosed: Boolean

  /** 正在从 DB 加载草稿；若加载完成前用户已操作过引用，标记 isOverridden 为 true */
  data class Loading(
      override val currentId: MessageId? = null,
      val isOverridden: Boolean = false,
      override val isClosed: Boolean = false,
  ) : QuoteSyncState

  /** 加载已完成；同时保留 DB 初始值用于比对，避免无意义的空写 */
  data class Ready(
      override val currentId: MessageId?,
      val dbInitialId: MessageId?,
      override val isClosed: Boolean = false,
  ) : QuoteSyncState
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class ComposerBasicDraftStateHolder(
    private val userId: UserId,
    private val topicId: TopicId,
    private val topicRepository: TopicRepository,
    private val viewModelScope: CoroutineScope,
    private val appScope: CoroutineScope,
) : AutoCloseable {

  // ---------------- 1. 文本状态 ----------------

  val textFieldState = TextFieldState(initialText = "")
  private var textSyncState: TextSyncState = TextSyncState.Loading()

  val isTextNotEmpty: StateFlow<Boolean> = snapshotFlow {
    textFieldState.text.isNotBlank()
  }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  // ---------------- 2. 引用状态 ----------------

  private val _quoteState = MutableStateFlow<QuoteSyncState>(QuoteSyncState.Loading())

  val quotedMessage: StateFlow<QuotedMessageUiModel?> =
      _quoteState
          .map { it.currentId }
          .distinctUntilChanged()
          .flatMapLatest { messageId ->
            if (messageId == null) flowOf(null)
            else topicRepository.observeQuotedMessage(userId, topicId, messageId)
          }
          .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  val currentQuotedMessageId: MessageId?
    get() = _quoteState.value.currentId

  // ---------------- 3. 初始化恢复与自动保存 ----------------

  init {
    startQuoteAutoSave()

    viewModelScope.launchCatching {
      val draft = topicRepository.getMessageBasicDraft(userId = userId, topicId = topicId)
      val draftText = draft?.text
      val draftQuotedId = draft?.quotedMessageId

      withContext(Dispatchers.Main.immediate) {
        val shouldRestore = (textSyncState as? TextSyncState.Loading)?.sentBeforeLoaded == false
        textSyncState = TextSyncState.Ready(lastSavedText = draftText)

        if (shouldRestore && !draftText.isNullOrEmpty()) {
          textFieldState.edit {
            if (length == 0) {
              append(draftText)
              placeCursorAtEnd()
            }
          }
        }
      }

      _quoteState.update { current ->
        when (current) {
          is QuoteSyncState.Loading -> {
            val resolvedId = if (current.isOverridden) current.currentId else draftQuotedId
            QuoteSyncState.Ready(
                currentId = resolvedId,
                dbInitialId = draftQuotedId,
                isClosed = current.isClosed,
            )
          }
          is QuoteSyncState.Ready -> current
        }
      }

      startTextAutoSave()
    }
  }

  private fun startTextAutoSave() {
    snapshotFlow { textFieldState.text }
        .debounce(500.milliseconds)
        .distinctUntilChanged { old, new -> old.contentEquals(new) }
        .onEach { charSeq ->
          val lastSaved = (textSyncState as? TextSyncState.Ready)?.lastSavedText
          if (charSeq.contentEquals(lastSaved)) return@onEach

          val textToSave = charSeq.toString()
          try {
            topicRepository.setMessageDraftTextContent(
                userId = userId,
                topicId = topicId,
                draft = textToSave,
            )
            textSyncState = TextSyncState.Ready(lastSavedText = textToSave)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Timber.e(e, "Failed to auto-save text draft")
          }
        }
        .launchIn(viewModelScope)
  }

  private fun startQuoteAutoSave() {
    appScope.launch {
      var hasInitializedBaseline = false
      var lastSavedId: MessageId? = null

      _quoteState
          .transformWhile { state ->
            emit(state)
            !state.isClosed
          }
          .conflate()
          .collect { state ->
            when (state) {
              is QuoteSyncState.Loading -> {
                if (state.isClosed && state.isOverridden) {
                  persistQuotedMessageIdSafely(state.currentId)
                }
              }
              is QuoteSyncState.Ready -> {
                if (!hasInitializedBaseline) {
                  hasInitializedBaseline = true
                  lastSavedId = state.dbInitialId
                }
                if (state.currentId != lastSavedId) {
                  if (persistQuotedMessageIdSafely(state.currentId)) {
                    lastSavedId = state.currentId
                  }
                }
              }
            }
          }
    }
  }

  private suspend fun persistQuotedMessageIdSafely(quotedId: MessageId?): Boolean {
    return try {
      topicRepository.setMessageDraftQuotedMessageId(
          userId = userId,
          topicId = topicId,
          quotedMessageId = quotedId,
      )
      true
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Timber.e(e, "Failed to persist quotedMessageId")
      false
    }
  }

  // ---------------- 4. 对外业务操作 ----------------

  fun quoteMessage(messageId: MessageId) {
    _quoteState.update { current ->
      when (current) {
        is QuoteSyncState.Loading -> current.copy(currentId = messageId, isOverridden = true)
        is QuoteSyncState.Ready ->
            if (current.currentId == messageId) current else current.copy(currentId = messageId)
      }
    }
  }

  fun clearQuotedMessage() {
    _quoteState.update { current ->
      when (current) {
        is QuoteSyncState.Loading -> current.copy(currentId = null, isOverridden = true)
        is QuoteSyncState.Ready ->
            if (current.currentId == null) current else current.copy(currentId = null)
      }
    }
  }

  /** 发送文本消息后调用 */
  suspend fun clearAfterTextSent() {
    withContext(Dispatchers.Main.immediate) {
      if (textSyncState is TextSyncState.Loading) {
        textSyncState = TextSyncState.Loading(sentBeforeLoaded = true)
      }
      textFieldState.clearText()
    }
    clearQuotedMessage()
  }

  override fun close() {
    // 1. 通知引用落盘协程消费完当前最新状态后退出
    _quoteState.update { current ->
      when (current) {
        is QuoteSyncState.Loading -> current.copy(isClosed = true)
        is QuoteSyncState.Ready -> current.copy(isClosed = true)
      }
    }

    // 2. 兜底落盘尚未触发防抖的文本草稿
    val currentText = textFieldState.text
    val shouldSkipTextSave =
        when (val state = textSyncState) {
          is TextSyncState.Loading -> currentText.isEmpty() && !state.sentBeforeLoaded
          is TextSyncState.Ready -> currentText.contentEquals(state.lastSavedText)
        }
    if (shouldSkipTextSave) return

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
