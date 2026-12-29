package top.fseasy.imlog.features.home.topicsettings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.attafitamim.krop.core.crop.CropError
import com.attafitamim.krop.core.crop.CropResult
import com.attafitamim.krop.core.crop.ImageCropper
import com.attafitamim.krop.core.crop.imageCropper
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicId
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.repository.TopicRepository
import top.fseasy.imlog.domain.usecase.topic.DeleteTopicUseCase
import top.fseasy.imlog.domain.usecase.topic.UpdateTopicAvatarException
import top.fseasy.imlog.domain.usecase.topic.UpdateTopicAvatarUseCase
import top.fseasy.imlog.ui.mapper.encodeToByteArray

@HiltViewModel(assistedFactory = TopicSettingsViewModel.Factory::class)
class TopicSettingsViewModel
@AssistedInject
constructor(
    @Assisted("userId") userIdRaw: String,
    @Assisted("topicId") topicIdRaw: String,
    private val topicRepository: TopicRepository,
    private val updateTopicAvatarUseCase: UpdateTopicAvatarUseCase,
    private val deleteTopicUseCase: DeleteTopicUseCase,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(
        @Assisted("userId") userIdRaw: String,
        @Assisted("topicId") topicIdRaw: String,
    ): TopicSettingsViewModel
  }

  private val logger: Logger = KermitLoggers.viewModel

  private val userId = UserId(userIdRaw)
  private val topicId = TopicId(topicIdRaw)

  val imageCropper: ImageCropper = imageCropper()
  private val avatarOutputFormat = AppImageFormat.Webp

  private val isUpdatingAvatarFlow = MutableStateFlow(false)
  private val isDeletingFlow = MutableStateFlow(false)
  private var updateAvatarJob: Job? = null

  private val _uiEvent = Channel<TopicSettingsUiEvent>(Channel.BUFFERED)
  val uiEvent = _uiEvent.receiveAsFlow()
  val uiStateFlow: StateFlow<TopicSettingsUiState> =
      combine(
              topicRepository.observeTopicOrNull(topicId),
              topicRepository.observeTopicPreferenceOrNull(userId = userId, topicId = topicId),
              isUpdatingAvatarFlow,
              isDeletingFlow,
          ) { topic, preference, isUpdatingAvatar, isDeleting ->
            if (topic == null || preference == null) {
              if (isDeleting) {
                null // 交给下面的 runningFold 沿用上一次 Success 快照
              } else {
                TopicSettingsUiState.Error(TopicSettingsLoadError.TopicNotFound)
              }
            } else {
              TopicSettingsUiState.Success(
                  topic = buildSettingsTopicUiModel(topic = topic, preference = preference),
                  isUpdatingAvatar = isUpdatingAvatar,
                  isDeleting = isDeleting,
              )
            }
          }
          .runningFold<TopicSettingsUiState?, TopicSettingsUiState>(TopicSettingsUiState.Loading) {
              previous,
              current,
            ->
            when {
              current != null -> current
              previous is TopicSettingsUiState.Success -> previous.copy(isDeleting = true)
              else -> TopicSettingsUiState.Loading
            }
          }
          .stateIn(
              scope = viewModelScope,
              started = SharingStarted.WhileSubscribed(5000),
              initialValue = TopicSettingsUiState.Loading,
          )

  // REVIEW-IGNORE(R05): V1 创建话题时同时写入管理员和偏好，且不支持变更权限。
  // 话题已删除时，改名、修改描述和置顶无需再提示失败。开放归档或多人协作时重新评估。
  fun updateTopicName(rawName: String) {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return

    val current = uiStateFlow.value as? TopicSettingsUiState.Success ?: return
    if (current.isDeleting || trimmed == current.topic.name) return

    viewModelScope.launch {
      runSuspendCatching {
        topicRepository.updateTopicName(
            userId = userId,
            topicId = topicId,
            newName = trimmed,
        )
      }
          .onFailure { e ->
            logger.w(e) { "Failed to update topic name for $topicId" }
            _uiEvent.send(TopicSettingsUiEvent.ShowError(TopicSettingsActionError.UpdateNameFailed))
          }
    }
  }

  fun updateTopicDescription(rawDescription: String) {
    val normalized = rawDescription.trim().takeIf { it.isNotEmpty() }

    val current = uiStateFlow.value as? TopicSettingsUiState.Success ?: return
    if (current.isDeleting || normalized == current.topic.description) return

    viewModelScope.launch {
      runSuspendCatching {
        topicRepository.updateTopicDescription(
            userId = userId,
            topicId = topicId,
            newDescription = normalized,
        )
      }
          .onFailure { e ->
            logger.w(e) { "Failed to update topic description for $topicId" }
            _uiEvent.send(
                TopicSettingsUiEvent.ShowError(TopicSettingsActionError.UpdateDescriptionFailed),
            )
          }
    }
  }

  fun selectPresetAvatar(preset: AvatarModel.Preset<TopicPresetAvatar>) {
    val current = uiStateFlow.value as? TopicSettingsUiState.Success ?: return
    if (current.isDeleting || current.topic.avatarModel == preset) return

    updateAvatarJob?.cancel()
    updateAvatarJob = viewModelScope.launch {
      isUpdatingAvatarFlow.value = true
      try {
        updateTopicAvatarUseCase.updateWithPreset(
            userId = userId,
            topicId = topicId,
            preset = preset,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        logger.w(e) { "Failed to update topic preset avatar for $topicId" }
        _uiEvent.send(TopicSettingsUiEvent.ShowError(TopicSettingsActionError.UpdateAvatarDbFailed))
      } finally {
        isUpdatingAvatarFlow.value = false
      }
    }
  }

  fun selectAndCropAvatar(cropAction: suspend () -> CropResult) {
    val current = uiStateFlow.value as? TopicSettingsUiState.Success ?: return
    if (current.isDeleting) return

    updateAvatarJob?.cancel()
    updateAvatarJob = viewModelScope.launch {
      try {
        when (val cropResult = cropAction()) {
          CropResult.Cancelled -> Unit
          is CropError -> {
            _uiEvent.send(
                TopicSettingsUiEvent.ShowError(
                    TopicSettingsActionError.CropAvatarFailed(cropResult),
                ),
            )
          }
          is CropResult.Success -> {
            isUpdatingAvatarFlow.value = true
            val bytes =
                try {
                  cropResult.bitmap.encodeToByteArray(avatarOutputFormat, AVATAR_COMPRESS_QUALITY)
                } catch (e: CancellationException) {
                  throw e
                } catch (e: Exception) {
                  logger.w(e) { "Encode cropped topic avatar failed" }
                  _uiEvent.send(
                      TopicSettingsUiEvent.ShowError(TopicSettingsActionError.EncodeAvatarFailed),
                  )
                  return@launch
                }

            updateTopicAvatarUseCase.updateWithBytes(
                userId = userId,
                topicId = topicId,
                imageBytes = bytes,
                outputFormat = avatarOutputFormat,
            )
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: UpdateTopicAvatarException) {
        logger.w(e) { "Failed to update topic avatar for $topicId" }
        val error =
            when (e) {
              is UpdateTopicAvatarException.SaveAvatarFileFailed ->
                  TopicSettingsActionError.SaveAvatarFileFailed
              is UpdateTopicAvatarException.UpdateDatabaseFailed ->
                  TopicSettingsActionError.UpdateAvatarDbFailed
            }
        _uiEvent.send(TopicSettingsUiEvent.ShowError(error))
      } catch (e: Exception) {
        logger.w(e) { "Unexpected error updating topic avatar for $topicId" }
        _uiEvent.send(TopicSettingsUiEvent.ShowError(TopicSettingsActionError.UpdateAvatarDbFailed))
      } finally {
        isUpdatingAvatarFlow.value = false
      }
    }
  }

  fun togglePin() {
    val current = uiStateFlow.value as? TopicSettingsUiState.Success ?: return
    if (current.isDeleting) return
    val targetPinned = !current.topic.isPinned

    viewModelScope.launch {
      runSuspendCatching {
        topicRepository.pinTopic(userId = userId, topicId = topicId, pinned = targetPinned)
      }
          .onFailure { e ->
            logger.w(e) { "Failed to toggle pin for $topicId" }
            _uiEvent.send(
                TopicSettingsUiEvent.ShowError(TopicSettingsActionError.UpdatePreferenceFailed),
            )
          }
    }
  }

  fun toggleArchive() {
    val current = uiStateFlow.value as? TopicSettingsUiState.Success ?: return
    if (current.isDeleting) return
    val targetArchived = !current.topic.isArchived

    viewModelScope.launch {
      runSuspendCatching {
        topicRepository.archiveTopic(
            userId = userId,
            topicId = topicId,
            archived = targetArchived,
        )
      }
          .onFailure { e ->
            logger.w(e) { "Failed to toggle archive for $topicId" }
            _uiEvent.send(
                TopicSettingsUiEvent.ShowError(TopicSettingsActionError.UpdatePreferenceFailed),
            )
          }
    }
  }

  fun deleteTopic() {
    val current = uiStateFlow.value as? TopicSettingsUiState.Success ?: return
    if (current.isDeleting || isDeletingFlow.value || imageCropper.cropState != null) return

    if (isUpdatingAvatarFlow.value) return
    updateAvatarJob?.cancel()
    isDeletingFlow.value = true
    viewModelScope.launch {
      runSuspendCatching { deleteTopicUseCase(userId = userId, topicId = topicId) }
          .onSuccess { _uiEvent.send(TopicSettingsUiEvent.NavigateAfterDelete) }
          .onFailure { e ->
            isDeletingFlow.value = false
            logger.w(e) { "Failed to delete topic $topicId" }
            _uiEvent.send(
                TopicSettingsUiEvent.ShowError(TopicSettingsActionError.DeleteTopicFailed),
            )
          }
    }
  }

  private companion object {
    const val AVATAR_COMPRESS_QUALITY = 80
  }
}
