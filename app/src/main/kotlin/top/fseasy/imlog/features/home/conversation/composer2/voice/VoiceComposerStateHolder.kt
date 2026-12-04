package top.fseasy.imlog.features.home.conversation.composer2.voice

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import top.fseasy.imlog.common.TransitionDecision
import top.fseasy.imlog.common.TransitionResult
import top.fseasy.imlog.common.launchCatching
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.media.audio.AudioRecordError
import top.fseasy.imlog.domain.media.audio.AudioRecordException
import top.fseasy.imlog.domain.media.audio.AudioRecordResult
import top.fseasy.imlog.domain.media.audio.MergeFailureReason
import top.fseasy.imlog.domain.media.audio.RecordingPrompt
import top.fseasy.imlog.domain.media.audio.VoiceDraftAudioProcessor
import top.fseasy.imlog.domain.media.audio.VoiceRecordingCoordinator
import top.fseasy.imlog.domain.model.StoragePathModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.VoiceDraft
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.composer.CommitOnRecordingSuccessResult
import top.fseasy.imlog.domain.usecase.composer.VoiceDraftUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.SendVoiceMessageUseCase
import top.fseasy.imlog.domain.usecase.pathpolicy.VoiceDraftPathUseCase
import top.fseasy.imlog.features.home.conversation.ConversationUiEvent

/** manage voice composer state */
class VoiceComposerStateHolder(
    private val topicId: TopicId,
    private val userId: UserId,
    private val storageRepository: StorageRepository,
    private val topicRepository: TopicRepository,
    private val sendVoiceMessageUseCase: SendVoiceMessageUseCase,
    private val draftPathUseCase: VoiceDraftPathUseCase,
    draftAudioProcessor: VoiceDraftAudioProcessor,
    private val coordinator: VoiceRecordingCoordinator,
    private val onSendUiEvent: (ConversationUiEvent) -> Unit,
    private val viewModelScope: CoroutineScope, // 由 ComposerViewModel 的 viewModelScope 注入
    private val appScope:
        CoroutineScope, // App level scope, used for launching cancel/stop, saving draft
) : AutoCloseable {
  private val draftUseCase =
      VoiceDraftUseCase(
          storageRepository = storageRepository,
          topicRepository = topicRepository,
          outputAudioFileExtension = coordinator.outputAudioFileExtension,
          draftPathUseCase = draftPathUseCase,
          audioProcessor = draftAudioProcessor,
      )

  private val draftStateStore =
      VoiceDraftUiStateStore(
          appScope = appScope,
          persistDraft = { draft ->
            draftUseCase.saveDraftToDb(
                userId = userId,
                topicId = topicId,
                draft = draft,
            )
          },
      )
  private val draftState: StateFlow<VoiceDraftUiState>
    get() = draftStateStore.state

  // 低频状态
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

  // 实时脉冲流（高频 30~60Hz：直接透传 coordinator 的 pulse）
  val currentPulse: Flow<Float> =
      coordinator.recordingSnapshot.map { it.currentPulse }.distinctUntilChanged()

  //  录音中的时长流：不管静态时的时间展示
  //  - 中频 1Hz：按秒节流，避免毫秒级重组
  //  - 因为底层 recorder 只管当前录音片段，所以这里要加上 draft base 的时间偏移
  val currentRecordingDuration: Flow<Duration> =
      combine(
              coordinator.recordingSnapshot,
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

  init {
    viewModelScope.launch {
      val preparedVoiceDraft =
          draftUseCase.prepareVoiceDraftOnEnter(
              userId = userId,
              topicId = topicId,
          )
      draftStateStore.markInitialized(initialDraft = preparedVoiceDraft.draft)
      preparedVoiceDraft.recoveryNotice?.let {
        onSendUiEvent(ConversationUiEvent.ShowVoiceDraftRecoveryNotice(it))
      }
    }
  }

  fun onStartDirectLock() {
    startActiveRecordingOrRollback(
        sourceActionName = "DirectLock",
        canStartRecordingFrom = { current -> current is VoiceDraftUiState.Idle },
        nextStateProvider = { userId, _ ->
          val draft = draftUseCase.createBaseVoiceDraft(userId)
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
        nextStateProvider = { userId, currentState ->
          // Just build object in Memory, no side effects
          val draft = (currentState as VoiceDraftUiState.CommittedDraft).draft
          val appendingDraft =
              draftUseCase.createAppendingVoiceDraft(baseDraft = draft, userId = userId)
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
    // 2 condition: 1. in committed state 2. in ActiveRecording state.
    // Generally, we should transit in one [tryTransition], but to resue the tryStop, let's check it
    // in sequential.
    // It should be ok.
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
    /**
     * SAME as [onSendLocked], 2 condition: 1. in committed state 2. in ActiveRecording state.
     *
     * We still reuse the [launchAbortActiveRecording]
     */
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
        nextStateProvider = { userId, _ ->
          val draft = draftUseCase.createBaseVoiceDraft(userId)
          VoiceDraftUiState.ActiveRecording.Holding(
              draft = draft,
              sessionToken = RecordingSessionToken.next(),
              action = BeforeOsNativeStartedAction.StartOsNative,
          )
        },
        startRecordingExecutor = { destinationPath, sessionToken ->
          coordinator.start(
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
      Timber.d("holdToLock was blocked on state = ${draftState.value}")
      return
    }
    // NOTE: it's a sync fun
    coordinator.guarding(RecordingPrompt.Default)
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
      destinationPath: StoragePathModel.Internal,
      sessionToken: RecordingSessionToken,
  ) =
      coordinator.startAndGuarding(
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
      nextStateProvider:
          (userId: UserId, currentState: VoiceDraftUiState) -> VoiceDraftUiState.ActiveRecording,
      startRecordingExecutor:
          suspend (
              destinationPath: StoragePathModel.Internal,
              sessionToken: RecordingSessionToken,
          ) -> Result<Unit>,
  ) {
    // Avoid transit if viewModel was already cleared.
    if (!viewModelScope.isActive) return

    val transition = draftStateStore.tryTransition { current ->
      if (canStartRecordingFrom(current)) {
        val nextState = nextStateProvider(userId, current)
        TransitionDecision.Next(nextState)
      } else {
        TransitionDecision.Skip
      }
    }
    if (transition !is TransitionResult.Done) {
      Timber.d("$sourceActionName call is blocked as current state = ${draftState.value}")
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
                    // Generally, we don't need to verify the sessionToken as we can't start a new
                    // session
                    // before native started.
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
            Timber.e(
                "$sourceActionName skipped start-result transition, state = ${draftState.value}",
            )
          } else {

            val resultState = resultTransitionResult.current as VoiceDraftUiState.ActiveRecording
            val audioRecordErrorOnStart =
                (startResult?.exceptionOrNull() as? AudioRecordException)?.error
            when (resultState.action) {
              OsNativeStartedAction.Recording -> Unit // the best result. do nothing
              is BeforeOsNativeStartedAction -> {
                Timber.e("$sourceActionName still get ${resultState.action} after starting")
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
      Timber.d("Transit termination was blocked, state = ${draftState.value}")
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
   * state based on the [VoiceDraftUiState.ActiveRecording.action]
   *
   * This is called when:
   * 1. The user intentionally cancels the recording.
   * 2. A stop is requested (by the user or by an OS event), but the underlying recorder has not
   *    started or has failed, so it cannot be stopped normally.
   *
   * When entering this Discard step, we assume draftState had be frozen so we'll directly update
   * the state here.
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
        coordinator.cancel()
      } else {
        coordinator.stopGuarding()
      }
    } finally {
      val abortAction = resolveAbortActiveRecordingAction(currentState)
      // 用 NonCancellable 确保即使协程被取消，文件清理和状态复位也不会漏掉
      withContext(NonCancellable + Dispatchers.IO) {
        draftStateStore.updateAndPersist(abortAction.state) // rollback state first
        storageRepository.deleteFiles(abortAction.filesToDelete) // delete files
        // extra side effects: send draft / show rollback notice
        when (abortAction) {
          is AbortActiveRecordingAction.DiscardAll -> Unit // already cleared. do nothing
          is AbortActiveRecordingAction.SendBaseDraft -> sendCommittedDraft(abortAction.draftToSend)
          is AbortActiveRecordingAction.Rollback -> {
            // Show notice when rollback.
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
   * it'll stop the ActiveRecording and transit to Idle/Committed state based on the given nextState
   * provider.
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
      /**
       * When failure, there should be 2 conditions:
       * 1. send-base: if stop source is send, recorder stop failed with TooShort, and draft has
       *    base!
       * 2. rollback: other conditions.
       */
      suspend fun executeOnFailure(
          recordError: AudioRecordError?,
          mergeFailureReason: MergeFailureReason? = null,
      ) {
        val committedResult = VoiceDraftUseCase.commitByRollbackOnRecordingFailure(draft)
        val committedDraft = committedResult.draft
        val shouldSendBase =
            stopAction.source is RecordingStopSource.Send &&
                recordError == AudioRecordError.TooShort &&
                committedDraft != null
        if (shouldSendBase) {
          val nextState = VoiceDraftUiState.Idle
          withContext(Dispatchers.IO + NonCancellable) {
            draftStateStore.updateAndPersist(nextState)
            sendCommittedDraft(committedDraft)
            storageRepository.deleteFiles(committedResult.filesToDelete)
          }
        } else {
          // rollback
          val nextState =
              if (committedDraft != null) VoiceDraftUiState.CommittedDraft(committedDraft)
              else VoiceDraftUiState.Idle
          withContext(Dispatchers.IO + NonCancellable) {
            // transit & persist first, then delete file
            draftStateStore.updateAndPersist(nextState)
            storageRepository.deleteFiles(committedResult.filesToDelete)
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

      /** When all success, decide the next state based on the stop source */
      suspend fun executeOnSuccess(committedResult: CommitOnRecordingSuccessResult.Success) {
        // transit & persist first, then delete files.
        val committedDraft = committedResult.draft
        val shouldSendDraft = stopAction.source.shouldSendWhenStop(currentState)
        val nextState =
            if (shouldSendDraft) VoiceDraftUiState.Idle
            else VoiceDraftUiState.CommittedDraft(committedDraft)
        withContext(Dispatchers.IO + NonCancellable) {
          draftStateStore.updateAndPersist(nextState)
          storageRepository.deleteFiles(committedResult.filesToDelete)
          if (shouldSendDraft) {
            sendCommittedDraft(committedDraft)
          }
        }
        osEvent?.let { event ->
          onSendUiEvent(
              ConversationUiEvent.ShowVoiceRecordingNotice(
                  VoiceRecordingNotice.StopSuccessOnOsEvent(event),
              ),
          )
        }
      }

      val stopResult =
          try {
            coordinator.stop()
          } catch (e: CancellationException) {
            // Have to rollback
            executeOnFailure(null)
            throw e
          }
      // Following Step should be safe for sate-transition and resource releasing without any
      // try-catch
      stopResult
          .onFailure { e ->
            // This happened on invalid state.
            Timber.w(e, "StopRecording failed, possibly AudioRecorder internal got Invalid State")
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
                          userId = userId,
                          draft = draft,
                          audioRecordResult = audioRecordResult,
                      )
                  when (committedResult) {
                    is CommitOnRecordingSuccessResult.Success -> executeOnSuccess(committedResult)
                    is CommitOnRecordingSuccessResult.Failure -> {
                      Timber.e(
                          "Failed to commit on recording success, merge failed: ${committedResult.reason}",
                      )
                      executeOnFailure(null, committedResult.reason)
                    }
                  }
                }
              }
            }
          }
    }
  }

  /** @return if the state has transited */
  private fun finalizeCommittedDraftState(finalizeAction: CommittedDraftFinalizeAction): Boolean {
    val transitionResult = draftStateStore.tryTransition { current ->
      if (current is VoiceDraftUiState.CommittedDraft) TransitionDecision.Next(current.next())
      else TransitionDecision.Skip
    }
    if (transitionResult !is TransitionResult.Done) {
      return false
    }
    val recordingState = transitionResult.previous as VoiceDraftUiState.CommittedDraft
    when (finalizeAction) {
      CommittedDraftFinalizeAction.Discard ->
          appScope.launchCatching {
            draftStateStore.persistLatestNow()
            storageRepository.deleteFiles(
                VoiceDraftUseCase.getFilesToDeleteWhenDiscard(recordingState.draft),
            )
          }
      CommittedDraftFinalizeAction.Send ->
          appScope.launchCatching { sendCommittedDraft(recordingState.draft) }
    }
    return true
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

  /**
   * NO exception will be thrown!
   *
   * Main-thread safe
   */
  private suspend fun sendCommittedDraft(draft: VoiceDraft.Committed) {
    // TODO: change the api to pass the draft direct, or add waveform...
    runSuspendCatching {
      sendVoiceMessageUseCase(
          srcPath = draft.detail.filePath,
          userId = userId,
          topicId = topicId,
          messageTimestamp = Clock.System.now(),
      )
    }
        .onFailure { e -> Timber.w(e, "Send Committed draft failed.") }
  }
}
