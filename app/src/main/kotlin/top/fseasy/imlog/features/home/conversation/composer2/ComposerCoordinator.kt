package top.fseasy.imlog.features.home.conversation.composer2

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import timber.log.Timber
import top.fseasy.imlog.common.CloseableScope
import top.fseasy.imlog.common.launchCatching
import top.fseasy.imlog.data.mapper.toUriStr
import top.fseasy.imlog.data.util.MimeTypeUtils
import top.fseasy.imlog.di.ApplicationDefaultScope
import top.fseasy.imlog.domain.media.audio.VoiceDraftAudioProcessor
import top.fseasy.imlog.domain.media.audio.VoiceRecordingCoordinator
import top.fseasy.imlog.domain.media.player.MediaPlaybackController
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.model.message.MessageType
import top.fseasy.imlog.domain.repository.StorageRepository
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.composer.SendTextMessageUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.ResolveMetadataResult
import top.fseasy.imlog.domain.usecase.composer.sendattachment.SendAttachmentUseCaseBase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.SendVoiceMessageUseCase
import top.fseasy.imlog.domain.usecase.composer.sendattachment.fileMimeTypeToMessageType
import top.fseasy.imlog.domain.usecase.pathpolicy.StoragePathUseCase
import top.fseasy.imlog.domain.usecase.pathpolicy.VoiceDraftPathUseCase
import top.fseasy.imlog.features.home.conversation.ConversationUiEvent
import top.fseasy.imlog.features.home.conversation.composer2.voice.VoiceComposerStateHolder

// SQLite writing is single thread, so it is useless that set it higher
private const val ATTACHMENT_RESOLVE_METADATA_CONCURRENCY = 6
private const val ATTACHMENT_COPY_CONCURRENCY = 3

/**
 * As a dependency aggregator. Collect all the composer holding states, will be injected to the ui
 * side.
 *
 * see [top.fseasy.imlog.features.home.conversation.ConversationViewModel] to know the whole
 * picture.
 */
class ComposerCoordinator
@AssistedInject
constructor(
    @Assisted private val topicId: TopicId,
    @Assisted private val userId: UserId,
    @Assisted private val viewModelScope: CoroutineScope,
    @Assisted private val mediaPlaybackController: MediaPlaybackController,
    @Assisted private val onSendUiEvent: (ConversationUiEvent) -> Unit,
    storagePathUseCase: StoragePathUseCase,
    private val sendTextMessageUseCase: SendTextMessageUseCase,
    sendVoiceMessageUseCase: SendVoiceMessageUseCase,
    private val topicRepository: TopicRepository,
    private val sendUriUseCaseFactory: SendAttachmentUseCaseBase,
    storageRepository: StorageRepository,
    voiceDraftPathUseCase: VoiceDraftPathUseCase,
    voiceDraftAudioProcessor: VoiceDraftAudioProcessor,
    recordingCoordinator: VoiceRecordingCoordinator,
    @param:ApplicationContext private val context: Context,
    @ApplicationDefaultScope private val applicationDefaultScope: CoroutineScope,
) : CloseableScope by CloseableScope() // 注意这里是 类委托，不要再去实现 `override fun close()` 方法了！
{

  /** For Hilt injection on assisted param */
  @AssistedFactory
  interface Factory {
    fun create(
        userId: UserId,
        topicId: TopicId,
        scope: CoroutineScope,
        mediaPlaybackController: MediaPlaybackController,
        onSendUiEvent: (ConversationUiEvent) -> Unit,
    ): ComposerCoordinator
  }

  val voiceComposerStateHolder =
      VoiceComposerStateHolder(
              viewModelScope = viewModelScope,
              appScope = applicationDefaultScope,
              coordinator = recordingCoordinator,
              topicId = topicId,
              userId = userId,
              storageRepository = storageRepository,
              topicRepository = topicRepository,
              sendVoiceMessageUseCase = sendVoiceMessageUseCase,
              draftPathUseCase = voiceDraftPathUseCase,
              draftAudioProcessor = voiceDraftAudioProcessor,
              onSendUiEvent = onSendUiEvent,
          )
          .also(::addCloseable)

  val quotedMessageDraftStateHolder =
      QuoteDraftStateHolder(
          userId = userId,
          topicId = topicId,
          topicRepository = topicRepository,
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

  init {
    // Load draft from db.
    viewModelScope.launchCatching {
      // Here we only load basic draft(quoted-message-id & text), voice draft will load it by
      // itself.
      val draft = topicRepository.getMessageBasicDraft(userId = userId, topicId = topicId)
      quotedMessageDraftStateHolder.markInitialized(
          initialQuotedMessageId = draft?.quotedMessageId,
      )
      textDraftStateHolder.markInitialized(draft?.text)
    }
  }

  /** After pressing Navigation Back of parent component, we should always pop back! */
  fun handleNavigationBack() {
    onSendUiEvent(ConversationUiEvent.PopBackStack)
  }

  /**
   * @param unifiedMessageType if it has the same messageType, set it to avoid get-metadata logic,
   *   else leave it null
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun sendMultipleAttachments(uris: List<Uri>, unifiedMessageType: MessageType? = null) {
    /**
     * @return the usecase instance is used for further processing. because the usecase is decided
     *   by the inputMessageType, while it's not available in the ResolveMetadataResult, so it's
     *   necessary to return it
     */
    suspend fun resolveMetadata(
        uri: Uri,
        userId: UserId,
        topicId: TopicId,
        instant: Instant,
    ): Pair<SendUriUseCaseBase, ResolveMetadataResult?> {
      val inputMessageType =
          unifiedMessageType
              ?: fileMimeTypeToMessageType(
                  MimeTypeUtils.getMimeType(
                      context,
                      uri = uri,
                  ),
              )
      val usecase = sendUriUseCaseFactory.get(inputMessageType)
      val result =
          usecase.resolveMetadata(
              srcUriStr = uri.toUriStr(),
              userId = userId,
              topicId = topicId,
              messageTimestamp = instant,
          )
      return usecase to result
    }

    applicationDefaultScope.launchCatching {
      val now = Clock.System.now()
      // make a dummy ASC timestamps for each uri, step = 10ms
      val ascTimestamps = List(uris.size) { now + (it * 10).milliseconds }
      // 1. resolve metadata parallel
      // - because it's pair, so it's very hard to eliminate the null from ResolveMetadataResult?
      // - So will filter it in the later step
      val usecaseToMetadataResults =
          uris
              .zip(ascTimestamps)
              .asFlow()
              .flatMapMerge(ATTACHMENT_RESOLVE_METADATA_CONCURRENCY) { (uri, instant) ->
                flow {
                  val pairResult =
                      resolveMetadata(
                          uri = uri,
                          userId = userId,
                          topicId = topicId,
                          instant = instant,
                      )
                  emit(pairResult)
                }
              }
              .toList()
              .sortedBy {
                // null replacement can be any value as it will be filtered
                it.second?.messageTimestamp ?: now
              }
      // 2. insert to db in sequence
      val insertDbResult = usecaseToMetadataResults.mapNotNull { (usecase, metadataResult) ->
        metadataResult?.let { nonnullMetadata ->
          usecase.insertInitialMessage(nonnullMetadata)?.let { messageId ->
            Triple(usecase, nonnullMetadata, messageId)
          }
        }
      }
      // 3. copy & start background
      val successCount =
          insertDbResult
              .asFlow()
              .flatMapMerge(ATTACHMENT_COPY_CONCURRENCY) { (usecase, metadataResult, messageId) ->
                flow {
                  val isSuccess =
                      usecase.copyToInternalAndStartBackgroundTask(metadataResult, messageId)
                  emit(isSuccess)
                }
              }
              .toList()
              .count { it }
      if (successCount < uris.size) {
        Timber.w(
            "sendMultipleAttachments failed on some cases: input=%d, resolveMetadata=%d, insertDb=%d, final=%s",
            uris.size,
            usecaseToMetadataResults.count { it.second != null },
            insertDbResult.size,
            successCount,
        )
      } else {
        Timber.d("sendMultipleAttachments success on all %d cases", successCount)
      }
    }
  }

  fun sendTextMessage() {
    val currentText = textFieldState.text.toString()
    applicationDefaultScope.launchCatching {
      // 1. save to db
      sendTextMessageUseCase(
          topicId = topicId,
          senderId = userId,
          quotedMessageId = null,
          text = currentText,
          createdAt = Clock.System.now(),
      )

      // 2. clean the inputText
      textFieldState.setTextAndPlaceCursorAtEnd("")
    }
  }
}
