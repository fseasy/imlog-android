package top.fseasy.imlog.features.home.conversation.composer2.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.PersistTarget
import top.fseasy.imlog.common.PersistedStateStore
import top.fseasy.imlog.common.TransitionDecision
import top.fseasy.imlog.common.TransitionResult
import top.fseasy.imlog.domain.model.VoiceDraft

/**
 * 状态转移 && 落盘。
 *
 * 落盘时加锁保串行+读最新状态，保证状态不会时序错乱。
 *
 * 目前抽象成了通用的 [PersistedStateStore], 为了不改之前的代码，再包了一层
 */
internal class VoiceDraftUiStateStore(
    appScope: CoroutineScope,
    persistDraft: suspend (draft: VoiceDraft?) -> Unit,
) {
  private val store =
      PersistedStateStore<VoiceDraftUiState, VoiceDraft>(
          initialState = VoiceDraftUiState.Initializing,
          appScope = appScope,
          extractPersistTarget = { it.toPersistTarget() },
          persist = persistDraft,
          onPersistError = { e -> KermitLoggers.ui.e(e) { "Failed to persist voice draft" } },
      )

  val state: StateFlow<VoiceDraftUiState>
    get() = store.state

  suspend fun markInitialized(
      initialDraft: VoiceDraft.Committed?,
      persistedDraft: VoiceDraft? = initialDraft,
  ) {
    val initUiState =
        if (initialDraft == null) VoiceDraftUiState.Idle
        else VoiceDraftUiState.CommittedDraft(initialDraft)
    store.markInitialized(
        initialState = initUiState,
        initialPersistedValue = persistedDraft,
    )
  }

  // 保存终态时禁止开始下一次录音，避免删除文件前持久化目标被替换。
  private val finalizing = Mutex()

  fun tryTransition(
      decide: (current: VoiceDraftUiState) -> TransitionDecision<VoiceDraftUiState>,
  ): TransitionResult<VoiceDraftUiState> {
    // 录音中的启动和终止事件仍通过原有 CAS 协调，不能因锁竞争丢掉停止事件。
    if (state.value is VoiceDraftUiState.ActiveRecording) {
      return store.tryTransition { current ->
        if (current is VoiceDraftUiState.ActiveRecording) decide(current) else TransitionDecision.Skip
      }
    }
    if (!finalizing.tryLock()) return TransitionResult.Skipped
    return try {
      store.tryTransition(decide)
    } finally {
      finalizing.unlock()
    }
  }

  suspend fun commit(
      expected: VoiceDraftUiState,
      next: VoiceDraftUiState,
      fallback: VoiceDraftUiState,
  ): Boolean = finalizing.withLock {
    // 重复点击排队期间，发送失败可能回到内容相同的新草稿。
    if (state.value !== expected) return@withLock false
    store.updateAndPersist(next, onFailureState = fallback)
    true
  }

  /** 发送事务已清空匹配的草稿。失败时原草稿仍在，两种情况都无需再次写库。 */
  suspend fun settleSend(sending: VoiceDraftUiState.Sending, success: Boolean) {
    val next = sending.nextOnSendResult(success)
    store.markInitialized(next, (next as? VoiceDraftUiState.CommittedDraft)?.draft)
  }

  private fun VoiceDraftUiState.toPersistTarget(): PersistTarget<VoiceDraft> =
      when (this) {
        VoiceDraftUiState.Initializing,
        VoiceDraftUiState.Sending.Ephemeral -> PersistTarget.Skip
        is VoiceDraftUiState.Sending.Draft -> PersistTarget.Value(draft)
        VoiceDraftUiState.Idle,
        is VoiceDraftUiState.ActiveRecording.Holding -> PersistTarget.Value(null)
        is VoiceDraftUiState.ActiveRecording.Locked -> PersistTarget.Value(draft)
        is VoiceDraftUiState.CommittedDraft -> PersistTarget.Value(draft)
      }
}
