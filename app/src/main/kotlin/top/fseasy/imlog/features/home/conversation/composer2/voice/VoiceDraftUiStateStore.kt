package top.fseasy.imlog.features.home.conversation.composer2.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import timber.log.Timber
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
          onPersistError = { e -> Timber.e(e, "Failed to persist voice draft") },
      )

  val state: StateFlow<VoiceDraftUiState>
    get() = store.state

  suspend fun markInitialized(initialDraft: VoiceDraft.Committed?) {
    val initUiState =
        if (initialDraft == null) VoiceDraftUiState.Idle
        else VoiceDraftUiState.CommittedDraft(initialDraft)
    store.markInitialized(
        initialState = initUiState,
        initialPersistedValue = initialDraft,
    )
  }

  fun tryTransition(
      decide: (current: VoiceDraftUiState) -> TransitionDecision<VoiceDraftUiState>,
  ): TransitionResult<VoiceDraftUiState> = store.tryTransition(decide)

  suspend fun updateAndPersist(nextState: VoiceDraftUiState) = store.updateAndPersist(nextState)

  suspend fun persistLatestNow() = store.persistLatestNow()

  private fun VoiceDraftUiState.toPersistTarget(): PersistTarget<VoiceDraft> =
      when (this) {
        VoiceDraftUiState.Initializing,
        is VoiceDraftUiState.Sending -> PersistTarget.Skip // ephemeral state, skip persist
        VoiceDraftUiState.Idle,
        is VoiceDraftUiState.ActiveRecording.Holding -> PersistTarget.Value(null)
        is VoiceDraftUiState.ActiveRecording.Locked -> PersistTarget.Value(draft)
        is VoiceDraftUiState.CommittedDraft -> PersistTarget.Value(draft)
      }
}
