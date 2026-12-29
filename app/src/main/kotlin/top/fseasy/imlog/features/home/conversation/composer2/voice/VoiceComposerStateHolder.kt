package top.fseasy.imlog.features.home.conversation.composer2.voice

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.TransitionDecision
import top.fseasy.imlog.common.TransitionResult
import top.fseasy.imlog.common.launchCatching
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.policy.pathpolicy.VoiceDraftPathPolicy
import top.fseasy.imlog.domain.port.audio.AudioRecordError
import top.fseasy.imlog.domain.port.audio.AudioRecordException
import top.fseasy.imlog.domain.port.audio.AudioRecordResult
import top.fseasy.imlog.domain.port.audio.MergeFailureReason
import top.fseasy.imlog.domain.port.audio.RecordingPrompt
import top.fseasy.imlog.domain.port.audio.VoiceDraftAudioProcessor
import top.fseasy.imlog.domain.port.audio.VoiceRecordingCoordinator
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.composer.CommitOnRecordingSuccessResult
import top.fseasy.imlog.domain.usecase.composer.DraftRecoveryNotice
import top.fseasy.imlog.domain.usecase.composer.PreparedVoiceDraft
import top.fseasy.imlog.domain.usecase.composer.VoiceDraftUseCase
import top.fseasy.imlog.features.home.conversation.ConversationUiEvent
import top.fseasy.imlog.features.home.conversation.composer2.ComposerSendFailureNotice
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * manage voice composer state
 *
 * @param viewModelScope viewModelScope 注入
 * @param appScope App level scope, used for launching cancel/stop, saving draft
 */
class VoiceComposerStateHolder(
    private val topicId: TopicId,
    private val userId: UserId,
    storageRepository: StorageRepository,
    private val topicRepository: TopicRepository,
    private val draftPathUseCase: VoiceDraftPathPolicy,
    draftAudioProcessor: VoiceDraftAudioProcessor,
    private val recordingCoordinator: VoiceRecordingCoordinator,
    private val sendVoiceDraft: suspend (VoiceDraft.Committed) -> Result<Unit>,
    private val onSendUiEvent: (ConversationUiEvent) -> Unit,
    private val viewModelScope: CoroutineScope,
    private val appScope: CoroutineScope,
) : AutoCloseable {
  private val draftUseCase =
      VoiceDraftUseCase(
          storageRepository = storageRepository,
          topicRepository = topicRepository,
          outputAudioFileExtension = recordingCoordinator.outputAudioFileExtension,
          draftPathUseCase = draftPathUseCase,
          audioProcessor = draftAudioProcessor,
      )

  private val draftStateStore =
      VoiceDraftUiStateStore(
          appScope = appScope,
          persistDraft = { draft ->
            draftUseCase.saveDraftToDbOrThrow(
                userId = userId,
                topicId = topicId,
                draft = draft,
            )
          },
      )
  private val draftState: StateFlow<VoiceDraftUiState>
    get() = draftStateStore.state

  // 低频状态
  // 注意：这里 holding/locked 只响应 UI 状态——并不代表底层录音机已经启动！
  val composerMode: StateFlow<VoiceComposerMode> =
      draftState
          .map { currentDraftState ->
            when (currentDraftState) {
              is VoiceDraftUiState.ActiveRecording.Holding -> VoiceComposerMode.HoldRecording
              is VoiceDraftUiState.ActiveRecording.Locked -> {
                val baseWaveform =
                    (currentDraftState.draft as? VoiceDraft.ActiveRecording.Appending)
                        ?.base
                        ?.waveform
                VoiceComposerMode.LockedRecording(baseWaveform)
              }
              is VoiceDraftUiState.CommittedDraft ->
                  VoiceComposerMode.Draft(currentDraftState.draft)
              is VoiceDraftUiState.Sending.Draft -> VoiceComposerMode.Draft(currentDraftState.draft)
              VoiceDraftUiState.Sending.Ephemeral,
              VoiceDraftUiState.Idle -> VoiceComposerMode.Idle
              VoiceDraftUiState.Initializing -> VoiceComposerMode.Initializing
            }
          }
          .distinctUntilChanged()
          .stateIn(
              viewModelScope,
              started = SharingStarted.WhileSubscribed(5000),
              initialValue = VoiceComposerMode.Initializing,
          )

  // 实时脉冲流（高频 30~60Hz：直接透传 coordinator 的 pulse）. 使用冷流，按需创建；底层已经是 StateFlow
  val currentPulse: Flow<Float> =
      recordingCoordinator.recordingSnapshot.map { it.currentPulse }.distinctUntilChanged()

  //  录音中的时长流：不管静态时的时间展示；冷流，按需创建
  //  - 中频 1Hz：按秒节流，避免毫秒级重组
  //  - 因为底层 recorder 只管当前录音片段，所以这里要加上 draft base 的时间偏移
  val currentRecordingDuration: Flow<Duration> =
      combine(
              recordingCoordinator.recordingSnapshot,
              draftState,
          ) { snapshot, currentDraftState ->
            val baseDuration =
                when (currentDraftState) {
                  is VoiceDraftUiState.ActiveRecording.Locked ->
                      when (val draft = currentDraftState.draft) {
                        is VoiceDraft.ActiveRecording.Appending -> draft.base.duration
                        is VoiceDraft.ActiveRecording.Base -> Duration.ZERO
                      }
                  else -> Duration.ZERO
                }
            baseDuration + snapshot.duration
          }
          .map { it.inWholeSeconds } // 只精确到秒，一秒只发射一次！
          .distinctUntilChanged()
          .map { it.seconds } // 再转成 Duration

  // 无法确认旧草稿时，继续允许文字输入，但不能用新录音覆盖未知的数据库记录。
  @Volatile private var draftRestoreFailed = false

  init {
    viewModelScope.launch {
      val preparedVoiceDraft =
          runSuspendCatching { draftUseCase.prepareVoiceDraftOnEnter(userId, topicId) }
              .getOrElse {
                KermitLoggers.ui.e(it) { "Could not restore voice draft" }
                draftRestoreFailed = true
                PreparedVoiceDraft(null, DraftRecoveryNotice.RestoreFailed)
              }
      draftStateStore.markInitialized(preparedVoiceDraft.draft, preparedVoiceDraft.persistedDraft)
      preparedVoiceDraft.recoveryNotice?.let {
        onSendUiEvent(ConversationUiEvent.ShowVoiceDraftRecoveryNotice(it))
      }
    }
    observeRecordingStartVibrate()
  }

  fun onStartDirectLock() {
    startActiveRecordingOrRollback(
        sourceActionName = "DirectLock",
        canStartRecordingFrom = { current -> current is VoiceDraftUiState.Idle },
        nextStateProvider = { _ ->
          val draft = draftUseCase.createBaseVoiceDraft()
          VoiceDraftUiState.ActiveRecording.Locked(
              draft = draft,
              sessionToken = RecordingSessionToken.next(),
              action = BeforeOsNativeStartedAction.StartOsNative,
          )
        },
        startRecordingExecutor = ::executeDirectLockRecording,
    )
  }

  fun onPauseLocked() {
    terminateActiveRecording(
        requiredSessionToken = null,
        terminationActionDecide = { s ->
          if (s is VoiceDraftUiState.ActiveRecording.Locked)
              ActiveRecordingTerminationAction.Stop(RecordingStopSource.Pause)
          else null
        },
    )
  }

  fun onResumeLocked() {
    startActiveRecordingOrRollback(
        sourceActionName = "ResumeLocked",
        canStartRecordingFrom = { current -> current is VoiceDraftUiState.CommittedDraft },
        nextStateProvider = { currentState ->
          // Just build object in Memory, no side effects
          val draft = (currentState as VoiceDraftUiState.CommittedDraft).draft
          val appendingDraft = draftUseCase.createAppendingVoiceDraft(baseDraft = draft)
          VoiceDraftUiState.ActiveRecording.Locked(
              draft = appendingDraft,
              sessionToken = RecordingSessionToken.next(),
              action = BeforeOsNativeStartedAction.StartOsNative,
          )
        },
        startRecordingExecutor = ::executeDirectLockRecording,
    )
  }

  /** Locked 面板下，点击【发送】（无论是正在录音中点发送，还是在草稿态点发送） */
  fun onSendLocked() {
    if (finalizeCommittedDraftState(CommittedDraftFinalizeAction.Send)) return
    terminateActiveRecording(
        requiredSessionToken = null,
        terminationActionDecide = { s ->
          if (s is VoiceDraftUiState.ActiveRecording.Locked)
              ActiveRecordingTerminationAction.Stop(RecordingStopSource.Send)
          else null
        },
    )
  }

  fun onDiscardLocked() {
    if (finalizeCommittedDraftState(CommittedDraftFinalizeAction.Discard)) return
    terminateActiveRecording(
        requiredSessionToken = null,
        terminationActionDecide = { s ->
          if (s is VoiceDraftUiState.ActiveRecording.Locked)
              ActiveRecordingTerminationAction.Discard
          else null
        },
    )
  }

  fun onStartHolding() {
    startActiveRecordingOrRollback(
        "hold",
        canStartRecordingFrom = { current -> current is VoiceDraftUiState.Idle },
        nextStateProvider = { _ ->
          val draft = draftUseCase.createBaseVoiceDraft()
          VoiceDraftUiState.ActiveRecording.Holding(
              draft = draft,
              sessionToken = RecordingSessionToken.next(),
              action = BeforeOsNativeStartedAction.StartOsNative,
          )
        },
        startRecordingExecutor = { destinationPath, sessionToken ->
          recordingCoordinator.start(
              destinationPath = destinationPath,
              onOsEvent = { event ->
                terminateActiveRecording(
                    requiredSessionToken = sessionToken,
                    terminationActionDecide = {
                      ActiveRecordingTerminationAction.Stop(RecordingStopSource.OsEvent(event))
                    },
                )
              },
          )
        },
    )
  }

  /** Holding -> Locked */
  fun onLockHolding() {
    val transitionResult = draftStateStore.tryTransition { current ->
      if (current is VoiceDraftUiState.ActiveRecording.Holding) {
        val nextState = current.toLockedIfPossible() ?: return@tryTransition TransitionDecision.Skip
        return@tryTransition TransitionDecision.Next(nextState)
      }
      return@tryTransition TransitionDecision.Skip
    }
    if (transitionResult !is TransitionResult.Done) {
      KermitLoggers.ui.d { "holdToLock was blocked on state = ${draftState.value}" }
      return
    }
    // NOTE: it's a sync fun
    recordingCoordinator.guarding(RecordingPrompt.Default)
  }

  fun onDiscardHolding() {
    terminateActiveRecording(
        requiredSessionToken = null,
        terminationActionDecide = { s ->
          if (s is VoiceDraftUiState.ActiveRecording.Holding)
              ActiveRecordingTerminationAction.Discard
          else null
        },
    )
  }

  fun onStopHolding() {
    terminateActiveRecording(
        requiredSessionToken = null,
        terminationActionDecide = { s ->
          if (s is VoiceDraftUiState.ActiveRecording.Holding)
              ActiveRecordingTerminationAction.Stop(RecordingStopSource.Send)
          else null
        },
    )
  }

  private suspend fun executeDirectLockRecording(
      destinationPath: AppManagedPathModel.Internal,
      sessionToken: RecordingSessionToken,
  ) =
      recordingCoordinator.startAndGuarding(
          prompt = RecordingPrompt.Default,
          destinationPath = destinationPath,
          onOsEvent = { event ->
            terminateActiveRecording(
                requiredSessionToken = sessionToken,
                terminationActionDecide = { s ->
                  if (s is VoiceDraftUiState.ActiveRecording.Locked)
                      ActiveRecordingTerminationAction.Stop(RecordingStopSource.OsEvent(event))
                  else null
                },
            )
          },
      )

  /** @param nextStateProvider param `currentState` is a state that meets [canStartRecordingFrom] */
  private fun startActiveRecordingOrRollback(
      sourceActionName: String,
      canStartRecordingFrom: (VoiceDraftUiState) -> Boolean,
      nextStateProvider: (currentState: VoiceDraftUiState) -> VoiceDraftUiState.ActiveRecording,
      startRecordingExecutor:
          suspend (
              destinationPath: AppManagedPathModel.Internal,
              sessionToken: RecordingSessionToken,
          ) -> Result<Unit>,
  ) {
    // Avoid transit if viewModel was already cleared.
    if (!viewModelScope.isActive) return
    if (draftRestoreFailed) {
      onSendUiEvent(ConversationUiEvent.ShowVoiceDraftRecoveryNotice(DraftRecoveryNotice.RestoreFailed))
      return
    }

    val transition = draftStateStore.tryTransition { current ->
      if (canStartRecordingFrom(current)) {
        val nextState = nextStateProvider(current)
        TransitionDecision.Next(nextState)
      } else {
        TransitionDecision.Skip
      }
    }
    if (transition !is TransitionResult.Done) {
      KermitLoggers.ui.d {
        "$sourceActionName call is blocked as current state = ${draftState.value}"
      }
      return
    }
    val triggerStartingState = transition.current as VoiceDraftUiState.ActiveRecording
    val sessionToken = triggerStartingState.sessionToken
    val recordingFilePath = triggerStartingState.draft.recordingFilePath

    viewModelScope.launchCatching {
      var startResult: Result<Unit>? = null
      try {
        startResult = startRecordingExecutor(recordingFilePath, sessionToken)
      } finally {
        // Currently there is no suspend, but add the NonCancellable just in case, as we are in
        // finally.
        withContext(NonCancellable) {
          val startedSuccess = startResult?.isSuccess == true
          val resultTransitionResult = draftStateStore.tryTransition { current ->
            if (
                current is VoiceDraftUiState.ActiveRecording &&
                    current.sessionToken == triggerStartingState.sessionToken
            ) {
              val nextState =
                  current.nextOnceOsNativeStarted(startedSuccess)
                      ?: return@tryTransition TransitionDecision.Skip
              return@tryTransition TransitionDecision.Next(nextState)
            }
            TransitionDecision.Skip
          }

          if (resultTransitionResult !is TransitionResult.Done) {
            KermitLoggers.ui.e {
              "$sourceActionName skipped start-result transition, state = ${draftState.value}"
            }
          } else {
            val resultState = resultTransitionResult.current as VoiceDraftUiState.ActiveRecording
            val audioRecordErrorOnStart =
                (startResult?.exceptionOrNull() as? AudioRecordException)?.error
            when (resultState.action) {
              OsNativeStartedAction.Recording -> Unit // the best result. do nothing
              is BeforeOsNativeStartedAction -> {
                KermitLoggers.ui.e {
                  "$sourceActionName still get ${resultState.action} after starting"
                }
                launchAbortActiveRecording(resultState, audioRecordErrorOnStart)
              }
              OsNativeStartedAction.Discard, // From [DiscardUntileStarted] to [Discard]
              is OsNativeStartedAction.Stop, // From [StopUntileStarted] to [Stop]
              OsNativeStartFailedAction.RollbackOnStartFailed,
              OsNativeStartFailedAction.DiscardOnStartFailed,
              is OsNativeStartFailedAction.StopOnStartFailed ->
                  launchAbortActiveRecording(resultState, audioRecordErrorOnStart)
            }
          }
        }
      }
    }
  }

  /**
   * 尝试终止当前 [VoiceDraftUiState.ActiveRecording]：
   * - 若底层录音机尚未启动完成（[BeforeOsNativeStartedAction]），仅完成状态标记，后续由 [startActiveRecordingOrRollback]
   *   接管收尾；
   * - 若已启动，根据 [terminationActionDecide] 决定执行的终止动作: Abort / Stop
   *
   * @return if the termination works.
   */
  private fun terminateActiveRecording(
      requiredSessionToken: RecordingSessionToken? = null,
      terminationActionDecide:
          (currentState: VoiceDraftUiState.ActiveRecording) -> ActiveRecordingTerminationAction?,
  ): Boolean {
    var decidedTerminationAction: ActiveRecordingTerminationAction? = null
    val transitionResult = draftStateStore.tryTransition { current ->
      if (
          current is VoiceDraftUiState.ActiveRecording &&
              (requiredSessionToken == null || requiredSessionToken == current.sessionToken)
      ) {
        val terminationAction = terminationActionDecide(current)
        decidedTerminationAction = terminationAction
        val nextState =
            when (terminationAction) {
              null -> null
              ActiveRecordingTerminationAction.Discard -> current.nextOnDiscard()
              is ActiveRecordingTerminationAction.Stop ->
                  current.nextOnStop(terminationAction.source)
            }
        if (nextState != null) TransitionDecision.Next(nextState) else TransitionDecision.Skip
      } else {
        TransitionDecision.Skip
      }
    }
    if (transitionResult !is TransitionResult.Done) {
      KermitLoggers.ui.d { "Transit termination was blocked, state = ${draftState.value}" }
      return false
    }
    val transitedState = transitionResult.current as VoiceDraftUiState.ActiveRecording
    if (transitedState.action is BeforeOsNativeStartedAction) {
      // On race. We already transited the state. Let the [startActiveRecordingOrRollback] handle
      // it.
      return true
    }
    // terminate now!
    when (checkNotNull(decidedTerminationAction)) {
      ActiveRecordingTerminationAction.Discard -> launchAbortActiveRecording(transitedState)
      is ActiveRecordingTerminationAction.Stop -> launchStopActiveRecording(transitedState)
    }
    return true
  }

  /**
   * Abort ActiveRecording on given current state, transit to Idle(discard all)/Committed(rollback)
   * or Sending(send base draft) state based on the [VoiceDraftUiState.ActiveRecording.action]
   *
   * Use [appScope] to make sure it can always be canceled.
   */
  private fun launchAbortActiveRecording(
      currentState: VoiceDraftUiState.ActiveRecording,
      audioRecordErrorOnStart: AudioRecordError? = null,
  ) = appScope.launchCatching {
    // `Try` to handle CancellationException.
    try {
      if (currentState.action is OsNativeStartedAction) {
        recordingCoordinator.cancel()
      } else {
        recordingCoordinator.stopGuarding()
      }
    } finally {
      val abortAction = resolveAbortActiveRecordingAction(currentState)
      // 用 NonCancellable 确保即使协程被取消，文件清理和状态复位也不会漏掉
      withContext(NonCancellable + Dispatchers.IO) {
        if (!commitDraft(currentState, abortAction.state)) return@withContext
        draftUseCase.cleanupAfterCommit(abortAction.filesToDelete)
        when (abortAction) {
          is AbortActiveRecordingAction.DiscardAll -> Unit // already cleared. do nothing
          is AbortActiveRecordingAction.SendBaseDraft ->
              executeSendAndResolveState(
                  draft = abortAction.state.draft,
                  sendingState = abortAction.state,
              )
          is AbortActiveRecordingAction.Rollback -> {
            val stopSource = (currentState.action as? StopSeriesAction)?.source
            val isAppending = currentState.isActiveRecordingLockedAppending()
            when {
              // 1. 因为底层启动失败导致的回滚 -> StartFailure
              audioRecordErrorOnStart != null -> {
                onSendUiEvent(
                    ConversationUiEvent.ShowVoiceRecordingNotice(
                        VoiceRecordingNotice.StartFailure(
                            audioRecordErrorOnStart,
                            isAppending = isAppending,
                        ),
                    ),
                )
              }
              // 2. 启动没报错，但是因为 Pause / Send / OsEvent 过早中止而回滚（到这里时不在 send action） ->
              // StopFailure(TooShort)
              stopSource != null -> {
                onSendUiEvent(
                    ConversationUiEvent.ShowVoiceRecordingNotice(
                        VoiceRecordingNotice.StopFailure(
                            recordError = AudioRecordError.TooShort,
                            mergeFailureReason = null,
                            osEvent = (stopSource as? RecordingStopSource.OsEvent)?.event,
                            couldRollback = isAppending,
                        ),
                    ),
                )
              }
              // 3. 既无 startError 也无 stopSource（例如未触发 Stop 时协程直接被取消）-> 静默回滚
              else -> Unit
            }
          }
        }
      }
    }
  }

  /**
   * A stop function for active-recording. You need first transit the action to
   * [OsNativeStartedAction.Stop], then call this.
   *
   * Once entering this, we assume the `draftState` can't be updated anymore due to Guarding! So no
   * more check and directly update!
   */
  private fun launchStopActiveRecording(
      currentState: VoiceDraftUiState.ActiveRecording,
  ): Job {
    /** if it's not [OsNativeStartedAction.Stop], redirect to abort. */
    val stopAction =
        currentState.action as? OsNativeStartedAction.Stop
            ?: return launchAbortActiveRecording(currentState)
    val osEvent = (stopAction.source as? RecordingStopSource.OsEvent)?.event
    val draft = currentState.draft
    return appScope.launchCatching {
      suspend fun executeOnFailure(
          recordError: AudioRecordError?,
          mergeFailureReason: MergeFailureReason? = null,
      ) {
        val committedResult = VoiceDraftUseCase.commitByRollbackOnRecordingFailure(draft)
        val committedDraft = committedResult.draft
        val nextState =
            currentState.nextOnRecordingFailure(
                committedBaseDraft = committedDraft,
                stopSource = stopAction.source,
                isTooShortError = recordError == AudioRecordError.TooShort,
            )
        withContext(Dispatchers.IO + NonCancellable) {
          if (!commitDraft(currentState, nextState)) return@withContext
          draftUseCase.cleanupAfterCommit(committedResult.filesToDelete)
          if (nextState is VoiceDraftUiState.Sending.Draft) {
            executeSendAndResolveState(
                draft = nextState.draft,
                sendingState = nextState,
            )
          } else {
            onSendUiEvent(
                ConversationUiEvent.ShowVoiceRecordingNotice(
                    VoiceRecordingNotice.StopFailure(
                        recordError = recordError,
                        mergeFailureReason = mergeFailureReason,
                        osEvent = osEvent,
                        couldRollback = committedDraft != null,
                    ),
                ),
            )
          }
        }
      }

      suspend fun executeOnSuccess(committedResult: CommitOnRecordingSuccessResult.Success) {
        val committedDraft = committedResult.draft
        val nextState =
            currentState.nextOnRecordingSuccess(
                committedDraft = committedDraft,
                stopSource = stopAction.source,
            )
        val sendSuccess =
            withContext(Dispatchers.IO + NonCancellable) {
              if (!commitDraft(currentState, nextState, committedDraft)) return@withContext false
              draftUseCase.cleanupAfterCommit(committedResult.filesToDelete)
              if (nextState is VoiceDraftUiState.Sending) {
                executeSendAndResolveState(
                    draft = committedDraft,
                    sendingState = nextState,
                )
              } else {
                true
              }
            }
        if (sendSuccess) {
          osEvent?.let { event ->
            onSendUiEvent(
                ConversationUiEvent.ShowVoiceRecordingNotice(
                    VoiceRecordingNotice.StopSuccessOnOsEvent(event),
                ),
            )
          }
        }
      }

      val stopResult =
          try {
            recordingCoordinator.stop()
          } catch (e: CancellationException) {
            // Have to rollback
            executeOnFailure(null)
            throw e
          }
      stopResult
          .onFailure { e ->
            // This happened on invalid state.
            KermitLoggers.ui.w(e) {
              "StopRecording failed, possibly AudioRecorder internal got Invalid State"
            }
            executeOnFailure(null)
          }
          .onSuccess { audioRecordResult ->
            when (audioRecordResult) {
              is AudioRecordResult.Failure -> {
                executeOnFailure(audioRecordResult.error)
              }
              is AudioRecordResult.Success -> {
                withContext(NonCancellable) {
                  val committedResult =
                      draftUseCase.commitOnRecordingSuccess(
                          draft = draft,
                          audioRecordResult = audioRecordResult,
                      )
                  when (committedResult) {
                    is CommitOnRecordingSuccessResult.Success -> executeOnSuccess(committedResult)
                    is CommitOnRecordingSuccessResult.Failure -> {
                      KermitLoggers.ui.e {
                        "Failed to commit on recording success, merge failed: ${committedResult.reason}"
                      }
                      executeOnFailure(null, committedResult.reason)
                    }
                  }
                }
              }
            }
          }
    }
  }

  /** 只有新录音提交失败才备份。回滚和用户主动删除不产生额外副本。 */
  private suspend fun commitDraft(
      current: VoiceDraftUiState,
      next: VoiceDraftUiState,
      newRecording: VoiceDraft.Committed? = null,
  ): Boolean {
    val active = (current as? VoiceDraftUiState.ActiveRecording)?.draft
    val base = (active as? VoiceDraft.ActiveRecording.Appending)?.base
    val fallback =
        when {
          current is VoiceDraftUiState.CommittedDraft -> current
          base != null -> VoiceDraftUiState.CommittedDraft(VoiceDraft.Committed(base))
          else -> VoiceDraftUiState.Idle
        }
    return runSuspendCatching { draftStateStore.commit(current, next, fallback) }
        .getOrElse { error ->
          KermitLoggers.ui.e(error) { "Could not commit voice draft" }
          val notice =
              if (newRecording != null) {
                draftUseCase.backupUnsavedRecording(newRecording.detail.filePath)
              } else {
                DraftRecoveryNotice.UpdateFailed
              }
          onSendUiEvent(ConversationUiEvent.ShowVoiceDraftRecoveryNotice(notice))
          false
        }
  }

  private fun finalizeCommittedDraftState(finalizeAction: CommittedDraftFinalizeAction): Boolean {
    val current = draftState.value as? VoiceDraftUiState.CommittedDraft ?: return false
    val next = current.next(finalizeAction)
    appScope.launchCatching {
      withContext(NonCancellable + Dispatchers.IO) {
        if (!commitDraft(current, next)) return@withContext
        when (finalizeAction) {
          CommittedDraftFinalizeAction.Discard ->
              draftUseCase.cleanupAfterCommit(listOf(current.draft.detail.filePath))
          CommittedDraftFinalizeAction.Send ->
              executeSendAndResolveState(current.draft, next as VoiceDraftUiState.Sending.Draft)
        }
      }
    }
    return true
  }

  /**
   * 统一执行语音发送并根据结果收敛 [VoiceDraftUiState.Sending] 终态（进入前必须已完成向 [sendingState] 的状态转移）。
   *
   * @return 是否发送成功
   */
  private suspend fun executeSendAndResolveState(
      draft: VoiceDraft.Committed,
      sendingState: VoiceDraftUiState.Sending,
  ): Boolean {
    val sendResult = runSuspendCatching {
      sendVoiceDraft(draft).getOrThrow()
    }
        .onFailure { e -> KermitLoggers.ui.w(e) { "Send voice draft failed." } }
    val isSuccess = sendResult.isSuccess
    withContext(Dispatchers.IO + NonCancellable) {
      draftStateStore.settleSend(sendingState, isSuccess)
    }
    if (!isSuccess) {
      if (sendingState is VoiceDraftUiState.Sending.Ephemeral) {
        val notice = draftUseCase.backupUnsavedRecording(draft.detail.filePath)
        onSendUiEvent(ConversationUiEvent.ShowVoiceDraftRecoveryNotice(notice))
        if (notice is DraftRecoveryNotice.SaveFailedWithBackup) {
          draftUseCase.cleanupAfterCommit(listOf(draft.detail.filePath))
        }
      } else {
        onSendUiEvent(
            ConversationUiEvent.ShowComposerSendFailureNotice(
                ComposerSendFailureNotice.TotalFailureWithDraftRollback,
            ),
        )
      }
    }
    return isSuccess
  }

  override fun close() {
    // here, we just need to cancel/stop the active-recording.
    terminateActiveRecording(
        requiredSessionToken = null,
        terminationActionDecide = { s ->
          when (s) {
            is VoiceDraftUiState.ActiveRecording.Holding -> ActiveRecordingTerminationAction.Discard
            is VoiceDraftUiState.ActiveRecording.Locked ->
                ActiveRecordingTerminationAction.Stop(RecordingStopSource.Pause)
          }
        },
    )
  }

  private fun observeRecordingStartVibrate() {
    viewModelScope.launch {
      draftState
          .map { state ->
            state is VoiceDraftUiState.ActiveRecording &&
                state.action is OsNativeStartedAction.Recording
          }
          .distinctUntilChanged()
          .filter { it }
          .collect {
            onSendUiEvent(ConversationUiEvent.RecordingStartedVibrate)
          }
    }
  }
}
