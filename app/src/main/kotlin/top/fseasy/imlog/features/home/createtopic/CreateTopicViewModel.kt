package top.fseasy.imlog.features.home.createtopic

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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.KermitLoggers
import top.fseasy.imlog.data.commonmain.storage.TempFileCleaner
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.TopicAvatarModel
import top.fseasy.imlog.domain.model.TopicPresetAvatar
import top.fseasy.imlog.domain.model.UserId
import top.fseasy.imlog.domain.usecase.avatar.AvatarStorageUseCase
import top.fseasy.imlog.domain.usecase.topic.CreateTopicException
import top.fseasy.imlog.domain.usecase.topic.CreateTopicUseCase
import top.fseasy.imlog.ui.mapper.encodeToByteArray
import top.fseasy.imlog.ui.model.TaskExecuteState

@HiltViewModel(assistedFactory = CreateTopicViewModel.Factory::class)
class CreateTopicViewModel
@AssistedInject
constructor(
    @Assisted val userIdRaw: String,
    private val avatarStorageUseCase: AvatarStorageUseCase,
    private val createTopicUseCase: CreateTopicUseCase,
    tempFileCleaner: TempFileCleaner,
) : ViewModel() {

  @AssistedFactory
  interface Factory {
    fun create(@Assisted userIdRaw: String): CreateTopicViewModel
  }

  private val logger: Logger = KermitLoggers.viewModel
  private val userId = UserId(userIdRaw)

  private val _uiStateFlow =
      MutableStateFlow(
          CreateTopicUiState(
              avatar = AvatarModel.Preset.random(),
          ),
      )
  val uiStateFlow = _uiStateFlow.asStateFlow()

  // 作为 ViewModel 的普通成员变量. 内部有 cropState 让 UI 监听
  /** 它是 KMP 的。 放在 viewModel 而不是在 ui 里——以一点内存为代价，让屏幕旋转等页面重载时 crop 状态能保存。 */
  val imageCropper: ImageCropper = imageCropper()

  private val _uiEvent = Channel<CreateTopicUiEvent>(Channel.BUFFERED)
  val uiEvent = _uiEvent.receiveAsFlow()

  val avatarOutputFormat = AppImageFormat.Webp

  private var cropAndStageJob: Job? = null
  private val _tempFileCleaner = tempFileCleaner.also(::addCloseable)

  fun selectPresetAvatar(preset: AvatarModel.Preset<TopicPresetAvatar>) {
    if (_uiStateFlow.value.isCreatingTopic) return
    cropAndStageJob?.cancel()
    val previousAvatar = _uiStateFlow.value.avatar
    _uiStateFlow.update {
      it.copy(
          avatar = preset,
          avatarStageState = TaskExecuteState.Idle,
      )
    }
    deleteTempFileAsync(previousAvatar)
  }

  /**
   * 执行裁剪
   *
   * 为什么要传入一个回调？因为要保持 viewModel 与 platform 无关—— crop 的source，如 Uri 等，是平台无关的。
   *
   * 把回调传进来，将输入等隐藏在 UI 侧了！同时让 execution 跑在 viewModel 层，让旋转等发生时 crop 能保持状态！
   */
  fun selectAndCropAvatar(cropAction: suspend () -> CropResult) {
    if (_uiStateFlow.value.isCreatingTopic) return
    cropAndStageJob?.cancel()

    cropAndStageJob = viewModelScope.launch {
      try {
        when (val cropResult = cropAction()) {
          CropResult.Cancelled -> Unit
          is CropError -> {
            _uiEvent.send(
                CreateTopicUiEvent.ShowError(CreateTopicError.CropAvatarFailed(cropResult)),
            )
          }
          is CropResult.Success -> {
            _uiStateFlow.update { it.copy(avatarStageState = TaskExecuteState.Executing) }

            val imageBytes =
                try {
                  cropResult.bitmap.encodeToByteArray(avatarOutputFormat, AVATAR_COMPRESS_QUALITY)
                } catch (e: CancellationException) {
                  throw e
                } catch (e: Exception) {
                  logger.w(e) { "Encode cropped topic avatar failed" }
                  _uiStateFlow.update {
                    it.copy(avatarStageState = TaskExecuteState.Failure("ENCODE_FAILED"))
                  }
                  _uiEvent.send(CreateTopicUiEvent.ShowError(CreateTopicError.EncodeAvatarFailed))
                  return@launch
                }

            val newTempAvatar =
                avatarStorageUseCase.stageTempAvatar(
                    imageBytes = imageBytes,
                    filenamePrefix = "topic_avatar",
                    outputFormat = avatarOutputFormat,
                )
            _tempFileCleaner.track(newTempAvatar.path)
            val previousAvatar = _uiStateFlow.value.avatar
            _uiStateFlow.update {
              it.copy(
                  avatar = newTempAvatar,
                  avatarStageState = TaskExecuteState.Success(Unit),
              )
            }
            deleteTempFileAsync(previousAvatar)
          }
        }
      } catch (e: CancellationException) {
        _uiStateFlow.update {
          if (it.avatarStageState is TaskExecuteState.Executing) {
            it.copy(avatarStageState = TaskExecuteState.Idle)
          } else {
            it
          }
        }
        throw e
      } catch (e: Exception) {
        logger.w(e) { "Stage topic avatar failed" }
        _uiStateFlow.update {
          it.copy(avatarStageState = TaskExecuteState.Failure("STAGE_FAILED"))
        }
        _uiEvent.send(CreateTopicUiEvent.ShowError(CreateTopicError.StageAvatarFailed))
      }
    }
  }

  fun createTopic(name: String, description: String?) {
    val state = _uiStateFlow.value
    if (state.isCreatingTopic || state.isStagingAvatar || imageCropper.cropState != null) return

    _uiStateFlow.update { it.copy(createTopicState = TaskExecuteState.Executing) }

    viewModelScope.launch {
      try {
        val currentAvatar = state.avatar
        val topicId =
            createTopicUseCase(
                userId = userId,
                name = name.trim(),
                description = description?.trim()?.takeIf { it.isNotEmpty() },
                avatar = currentAvatar,
            )
        if (currentAvatar is AvatarModel.StorageFile) {
          _tempFileCleaner.untrack(currentAvatar.path)
        }
        _uiStateFlow.update { it.copy(createTopicState = TaskExecuteState.Success(topicId)) }
        _uiEvent.send(CreateTopicUiEvent.NavigateToTopicUi(topicId))
      } catch (e: CancellationException) {
        _uiStateFlow.update { it.copy(createTopicState = TaskExecuteState.Idle) }
        throw e
      } catch (e: Exception) {
        logger.w(e) { "Create topic failed" }
        val error =
            when (e) {
              is CreateTopicException.PersistAvatarFailed -> CreateTopicError.CopyAvatarFailed
              is CreateTopicException.SaveTopicFailed -> CreateTopicError.CreateTopicDbFailed
              else -> CreateTopicError.UnexpectedFailure
            }
        _uiStateFlow.update {
          it.copy(createTopicState = TaskExecuteState.Failure("CREATE_TOPIC_FAILED"))
        }
        _uiEvent.send(CreateTopicUiEvent.ShowError(error))
      }
    }
  }

  private fun deleteTempFileAsync(avatar: TopicAvatarModel) {
    if (avatar !is AvatarModel.StorageFile) return
    _tempFileCleaner.delete(avatar.path)
  }

  private companion object {
    const val AVATAR_COMPRESS_QUALITY = 80
  }
}
