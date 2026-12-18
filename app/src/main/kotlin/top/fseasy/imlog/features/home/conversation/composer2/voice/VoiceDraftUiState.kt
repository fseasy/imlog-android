package top.fseasy.imlog.features.home.conversation.composer2.voice

import androidx.compose.runtime.Immutable
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.port.audio.RecordingOsEvent
import top.fseasy.imlog.domain.usecase.composer.CommitDraftOnRecordingFailureResult
import top.fseasy.imlog.domain.usecase.composer.VoiceDraftUseCase
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * State machine lifecycle of [VoiceDraftUiState]:
 * ```text
 * Initializing
 *   ├── (no draft) ───────────────────────────────▶ Idle
 *   └── (recovered draft) ────────────────────────▶ CommittedDraft
 *
 * Idle
 *   ├── (start hold) ─────────────────────────────▶ ActiveRecording.Holding
 *   └── (start lock) ─────────────────────────────▶ ActiveRecording.Locked
 *
 * ActiveRecording  [sub-stages via ActiveRecordingAction]
 *   ├── (discard / fail w/o base) ────────────────▶ Idle
 *   ├── (pause / os-event[Locked] / rollback) ────▶ CommittedDraft
 *   ├── (send[Holding] / os-event[Holding]) ──────▶ Sending.Ephemeral
 *   └── (send[Locked] / TooShort-send w/ base) ───▶ Sending.Draft
 *
 * CommittedDraft
 *   ├── (resume) ─────────────────────────────────▶ ActiveRecording.Locked
 *   ├── (discard) ────────────────────────────────▶ Idle
 *   └── (send) ───────────────────────────────────▶ Sending.Draft
 *
 * Sending  [transient; skipped by DB persistence]
 *   ├── Ephemeral ── (done) ──────────────────────▶ Idle
 *   └── Draft ──────┬─ (success) ─────────────────▶ Idle
 *                   └─ (failure) ─────────────────▶ CommittedDraft
 * ```
 *
 * - [ActiveRecording]: tracks underlying OS recorder stages via [ActiveRecordingAction].
 * - [Sending]: transient state (`PersistTarget.Skip` in DB); [Sending.Draft] rolls back to
 *   [CommittedDraft] on send failure, while [Sending.Ephemeral] always settles to [Idle].
 */
@Immutable
internal sealed interface VoiceDraftUiState {

  @Immutable data object Initializing : VoiceDraftUiState

  @Immutable data object Idle : VoiceDraftUiState

  @Immutable
  sealed interface ActiveRecording : VoiceDraftUiState {

    val draft: VoiceDraft.ActiveRecording

    /** To distinguish the recording session on onOsEvent callback condition */
    val sessionToken: RecordingSessionToken

    val action: ActiveRecordingAction

    // Keep 2 subtypes to explicit the `draft` type.
    @Immutable
    data class Holding(
        override val draft: VoiceDraft.ActiveRecording.Base,
        override val sessionToken: RecordingSessionToken,
        override val action: ActiveRecordingAction,
    ) : ActiveRecording

    @Immutable
    data class Locked(
        override val draft: VoiceDraft.ActiveRecording,
        override val sessionToken: RecordingSessionToken,
        override val action: ActiveRecordingAction,
    ) : ActiveRecording
  }

  @Immutable data class CommittedDraft(val draft: VoiceDraft.Committed) : VoiceDraftUiState

  /**
   * 正在异步提交发送消息的过渡态（不触发 DB 落盘，等待发送结果后决定终态）：
   * - [Ephemeral]：来自 Holding，没有草稿态可退，发送失败清理文件后直接退回 [Idle]
   * - [Draft]：来自 Locked / CommittedDraft，发送失败无损退回 [CommittedDraft]
   */
  @Immutable
  sealed interface Sending : VoiceDraftUiState {
    @Immutable data object Ephemeral : Sending

    @Immutable data class Draft(val draft: VoiceDraft.Committed) : Sending
  }
}

@Immutable
@JvmInline
internal value class RecordingSessionToken(val value: Long) {
  companion object {
    @OptIn(ExperimentalAtomicApi::class) private val generator = AtomicLong(0L)

    @OptIn(ExperimentalAtomicApi::class)
    fun next(): RecordingSessionToken = RecordingSessionToken(generator.incrementAndFetch())
  }
}

/**
 * [VoiceDraftUiState.ActiveRecording] 依赖底层的录音机资源。
 *
 * 录音机的启动、停止、取消等都需要时间， 这导致我们不能将 ActiveRecording 看作一个 单一的状态：不得不将录音机的状态放进来考虑。
 *
 * 这里就以录音机启动状态为界，分成了 3 组：启动中，成功启动，启动失败，再与用户的行为做正交，得到 [ActiveRecordingAction] 枚举。 为了实现分类，将枚举升格为密封类
 */
sealed interface ActiveRecordingAction

sealed interface StopSeriesAction : ActiveRecordingAction {
  val source: RecordingStopSource
}

sealed interface DiscardSeriesAction : ActiveRecordingAction

sealed interface BeforeOsNativeStartedAction : ActiveRecordingAction {
  data object StartOsNative : BeforeOsNativeStartedAction

  data object DiscardOnceStarted : BeforeOsNativeStartedAction, DiscardSeriesAction

  data class StopOnceStarted(override val source: RecordingStopSource) :
      BeforeOsNativeStartedAction, StopSeriesAction
}

sealed interface OsNativeStartedAction : ActiveRecordingAction {
  data object Recording : OsNativeStartedAction

  data object Discard : OsNativeStartedAction, DiscardSeriesAction

  data class Stop(override val source: RecordingStopSource) :
      OsNativeStartedAction, StopSeriesAction
}

sealed interface OsNativeStartFailedAction : ActiveRecordingAction {
  data object DiscardOnStartFailed : OsNativeStartFailedAction, DiscardSeriesAction

  data class StopOnStartFailed(override val source: RecordingStopSource) :
      OsNativeStartFailedAction, StopSeriesAction

  data object RollbackOnStartFailed : OsNativeStartFailedAction
}

fun BeforeOsNativeStartedAction.nextOnStartSuccess(): OsNativeStartedAction =
    when (this) {
      BeforeOsNativeStartedAction.StartOsNative -> OsNativeStartedAction.Recording
      BeforeOsNativeStartedAction.DiscardOnceStarted -> OsNativeStartedAction.Discard
      is BeforeOsNativeStartedAction.StopOnceStarted -> OsNativeStartedAction.Stop(source)
    }

fun BeforeOsNativeStartedAction.nextOnStartFailure(): OsNativeStartFailedAction =
    when (this) {
      BeforeOsNativeStartedAction.StartOsNative -> OsNativeStartFailedAction.RollbackOnStartFailed
      BeforeOsNativeStartedAction.DiscardOnceStarted ->
          OsNativeStartFailedAction.DiscardOnStartFailed
      is BeforeOsNativeStartedAction.StopOnceStarted ->
          OsNativeStartFailedAction.StopOnStartFailed(source)
    }

fun BeforeOsNativeStartedAction.nextOnStartResult(startedSuccess: Boolean): ActiveRecordingAction =
    if (startedSuccess) nextOnStartSuccess() else nextOnStartFailure()

/** 触发 Stop 时的事件来源，用来在结束时推断应该执行的动作 */
sealed interface RecordingStopSource {
  /** 暂停保存草稿（用户点暂停 / 页面退出收尾） */
  data object Pause : RecordingStopSource

  /** 发送（用户在 Locked 点发送 / Holding 松手） */
  data object Send : RecordingStopSource

  /** 系统事件打断（来电、音频焦点丢失等） */
  data class OsEvent(val event: RecordingOsEvent) : RecordingStopSource
}

/**
 * When stopped, if we should send draft. The special rule is for OsEvent. If it's in Holding state,
 * we have to send it as it doesn't have draft state, and we don't want to lose data.
 */
internal fun RecordingStopSource.shouldSendWhenStop(state: VoiceDraftUiState.ActiveRecording) =
    when (this) {
      RecordingStopSource.Pause -> false
      RecordingStopSource.Send -> true
      is RecordingStopSource.OsEvent ->
          when (state) {
            is VoiceDraftUiState.ActiveRecording.Holding -> true
            is VoiceDraftUiState.ActiveRecording.Locked -> false
          }
    }

/**
 * discard 后的下一个动作
 *
 * @return null 表示初始状态无效，不能转移
 */
fun ActiveRecordingAction.nextOnDiscard() =
    when (this) {
      BeforeOsNativeStartedAction.StartOsNative -> BeforeOsNativeStartedAction.DiscardOnceStarted
      OsNativeStartedAction.Recording -> OsNativeStartedAction.Discard
      else -> null
    }

/**
 * 用户触发 Stop 后的下一个动作.
 *
 * @return null 表示初始状态无效，不能转移
 */
fun ActiveRecordingAction.nextOnStop(stopSource: RecordingStopSource) =
    when (this) {
      BeforeOsNativeStartedAction.StartOsNative ->
          BeforeOsNativeStartedAction.StopOnceStarted(stopSource)
      OsNativeStartedAction.Recording -> OsNativeStartedAction.Stop(stopSource)
      else -> null
    }

/**
 * 需要给这个 interface 增加一个 copy 函数，让 copy 调用处更简单。 但因为 draft 类型不同，所以 draft 不能暴露出来，且因为 draft
 * 就是子类型存在的唯一区别，所以不暴露 ok。
 */
internal fun VoiceDraftUiState.ActiveRecording.withMeta(
    sessionToken: RecordingSessionToken = this.sessionToken,
    action: ActiveRecordingAction = this.action,
): VoiceDraftUiState.ActiveRecording =
    when (this) {
      is VoiceDraftUiState.ActiveRecording.Holding ->
          copy(
              sessionToken = sessionToken,
              action = action,
          )
      is VoiceDraftUiState.ActiveRecording.Locked ->
          copy(
              sessionToken = sessionToken,
              action = action,
          )
    }

internal fun VoiceDraftUiState.isActiveRecordingLockedAppending() =
    (this as? VoiceDraftUiState.ActiveRecording.Locked)?.draft is
        VoiceDraft.ActiveRecording.Appending

internal fun VoiceDraftUiState.ActiveRecording.Holding.toLockedIfPossible():
    VoiceDraftUiState.ActiveRecording.Locked? {
  val couldTransit =
      when (this.action) {
        // No mater if it's waiting for recorder starting, draftState can always
        // transit to the Locked State.
        // But if Discard/Stop requested or Start failed, we reject.
        BeforeOsNativeStartedAction.StartOsNative,
        OsNativeStartedAction.Recording -> true
        BeforeOsNativeStartedAction.DiscardOnceStarted,
        is BeforeOsNativeStartedAction.StopOnceStarted,
        is OsNativeStartFailedAction,
        OsNativeStartedAction.Discard,
        is OsNativeStartedAction.Stop -> false
      }
  return if (couldTransit)
      VoiceDraftUiState.ActiveRecording.Locked(
          action = action,
          draft = draft,
          sessionToken = sessionToken,
      )
  else null
}

/**
 * Once OsNative Recorder started, decide the next state
 *
 * @return if null, from state is invalid and can't transit.
 *
 * Safe for main-thread. No exception except CancellationException
 */
internal fun VoiceDraftUiState.ActiveRecording.nextOnceOsNativeStarted(
    startedSuccess: Boolean,
): VoiceDraftUiState.ActiveRecording? {
  val validBaseAction = this.action as? BeforeOsNativeStartedAction ?: return null
  val nextAction = validBaseAction.nextOnStartResult(startedSuccess)
  return this.withMeta(action = nextAction)
}

/**
 * 注意，这里还是在 [VoiceDraftUiState.ActiveRecording] 的范畴，只是计算用户点击 discard 后，当前状态能否转移到 Discard 的状态，若可以， 就将
 * Discard 动作放到 [VoiceDraftUiState.ActiveRecording] 之上。返回的，是转移后的状态。
 */
internal fun VoiceDraftUiState.ActiveRecording.nextOnDiscard(): VoiceDraftUiState.ActiveRecording? {
  val nextAction = this.action.nextOnDiscard() ?: return null
  return this.withMeta(action = nextAction)
}

internal fun VoiceDraftUiState.ActiveRecording.nextOnStop(
    stopSource: RecordingStopSource,
): VoiceDraftUiState.ActiveRecording? {
  val nextAction = this.action.nextOnStop(stopSource) ?: return null
  return this.withMeta(action = nextAction)
}

/** 录音成功提交后，根据来源决定直接保存为草稿还是进入发送中状态 */
internal fun VoiceDraftUiState.ActiveRecording.nextOnRecordingSuccess(
    committedDraft: VoiceDraft.Committed,
    stopSource: RecordingStopSource,
): VoiceDraftUiState =
    if (!stopSource.shouldSendWhenStop(this)) {
      VoiceDraftUiState.CommittedDraft(committedDraft)
    } else {
      when (this) {
        is VoiceDraftUiState.ActiveRecording.Holding -> VoiceDraftUiState.Sending.Ephemeral
        is VoiceDraftUiState.ActiveRecording.Locked ->
            VoiceDraftUiState.Sending.Draft(committedDraft)
      }
    }

/** 录音失败回滚后，根据是否存在 base 草稿及触发源决定下一状态 */
internal fun VoiceDraftUiState.ActiveRecording.nextOnRecordingFailure(
    committedBaseDraft: VoiceDraft.Committed?,
    stopSource: RecordingStopSource,
    isTooShortError: Boolean,
): VoiceDraftUiState =
    when {
      committedBaseDraft == null -> VoiceDraftUiState.Idle
      stopSource is RecordingStopSource.Send && isTooShortError ->
          // 只有 Locked Appending 才会存在 committedBaseDraft，可直接走可回退发送态
          VoiceDraftUiState.Sending.Draft(committedBaseDraft)
      else -> VoiceDraftUiState.CommittedDraft(committedBaseDraft)
    }

internal sealed interface AbortActiveRecordingAction {
  val state: VoiceDraftUiState
  val filesToDelete: List<AppManagedPathModel.Internal>

  data class DiscardAll(
      override val state: VoiceDraftUiState,
      override val filesToDelete: List<AppManagedPathModel.Internal>,
  ) : AbortActiveRecordingAction

  data class SendBaseDraft(
      override val state: VoiceDraftUiState.Sending.Draft,
      override val filesToDelete: List<AppManagedPathModel.Internal>,
  ) : AbortActiveRecordingAction

  data class Rollback(
      override val state: VoiceDraftUiState,
      override val filesToDelete: List<AppManagedPathModel.Internal>,
  ) : AbortActiveRecordingAction
}

internal fun resolveAbortActiveRecordingAction(
    currentState: VoiceDraftUiState.ActiveRecording,
): AbortActiveRecordingAction {

  fun buildRollback(
      commitResult: CommitDraftOnRecordingFailureResult,
  ): AbortActiveRecordingAction.Rollback {
    val resultState =
        if (commitResult.draft != null) {
          VoiceDraftUiState.CommittedDraft(commitResult.draft)
        } else {
          VoiceDraftUiState.Idle
        }
    return AbortActiveRecordingAction.Rollback(
        state = resultState,
        filesToDelete = commitResult.filesToDelete,
    )
  }

  return when (val action = currentState.action) {
    is DiscardSeriesAction -> {
      AbortActiveRecordingAction.DiscardAll(
          state = VoiceDraftUiState.Idle,
          filesToDelete = VoiceDraftUseCase.getFilesToDeleteWhenDiscard(currentState.draft),
      )
    }
    is StopSeriesAction -> {
      // draft will always roll back. state is based on if we should send.
      val committedResult = VoiceDraftUseCase.commitByRollbackOnRecordingFailure(currentState.draft)
      val committedDraft = committedResult.draft
      val shouldSendBase = action.source.shouldSendWhenStop(currentState) && committedDraft != null
      if (shouldSendBase) {
        AbortActiveRecordingAction.SendBaseDraft(
            state = VoiceDraftUiState.Sending.Draft(committedDraft),
            filesToDelete = committedResult.filesToDelete,
        )
      } else {
        // rollback
        buildRollback(committedResult)
      }
    }
    BeforeOsNativeStartedAction.StartOsNative,
    OsNativeStartFailedAction.RollbackOnStartFailed,
    OsNativeStartedAction.Recording -> {
      // Rollback
      val committedResult = VoiceDraftUseCase.commitByRollbackOnRecordingFailure(currentState.draft)
      buildRollback(committedResult)
    }
  }
}

/** 当终止 (discard/stop) ActiveRecording 时，具体执行什么动作。 */
sealed interface ActiveRecordingTerminationAction {
  data object Discard : ActiveRecordingTerminationAction

  data class Stop(val source: RecordingStopSource) : ActiveRecordingTerminationAction
}

/** 结束 CommittedDraft 状态时的行为，刨去了 Appending, 因为统一在 StartXXX 中处理 */
internal enum class CommittedDraftFinalizeAction {
  Discard,
  Send,
}

internal fun VoiceDraftUiState.CommittedDraft.next(
    finalizeAction: CommittedDraftFinalizeAction,
): VoiceDraftUiState =
    when (finalizeAction) {
      CommittedDraftFinalizeAction.Discard -> VoiceDraftUiState.Idle
      CommittedDraftFinalizeAction.Send -> VoiceDraftUiState.Sending.Draft(draft)
    }

/** Sending 状态在发送完成后的终态收敛规则 */
internal fun VoiceDraftUiState.Sending.nextOnSendResult(
    isSuccess: Boolean,
): VoiceDraftUiState =
    if (isSuccess) {
      VoiceDraftUiState.Idle
    } else {
      when (this) {
        VoiceDraftUiState.Sending.Ephemeral -> VoiceDraftUiState.Idle
        is VoiceDraftUiState.Sending.Draft -> VoiceDraftUiState.CommittedDraft(draft)
      }
    }
