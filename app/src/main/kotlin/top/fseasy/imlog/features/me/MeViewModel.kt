package top.fseasy.imlog.features.me

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.attafitamim.krop.core.crop.CropResult
import com.attafitamim.krop.core.crop.imageCropper
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import top.fseasy.imlog.common.runSuspendCatching
import top.fseasy.imlog.domain.model.AppImageFormat
import top.fseasy.imlog.domain.model.AvatarModel
import top.fseasy.imlog.domain.model.User
import top.fseasy.imlog.domain.model.UserPresetAvatar
import top.fseasy.imlog.domain.repository.UserRepository
import top.fseasy.imlog.domain.usecase.user.UpdateUserAvatarUseCase
import top.fseasy.imlog.ui.mapper.encodeToByteArray

sealed interface ProfileState {
  data object Loading : ProfileState
  data object Unavailable : ProfileState
  data class Ready(val user: User) : ProfileState
}

enum class AvatarEditState { Idle, Updating, Failed }

@HiltViewModel
class MeViewModel @Inject constructor(
    repository: UserRepository,
    private val updateAvatar: UpdateUserAvatarUseCase,
) : ViewModel() {
  val imageCropper = imageCropper()
  val profile = repository.observeUserOrNull()
      .map { user -> if (user == null) ProfileState.Unavailable else ProfileState.Ready(user) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProfileState.Loading)

  private val edit = MutableStateFlow(AvatarEditState.Idle)
  val editState = edit.asStateFlow()

  fun selectPreset(preset: AvatarModel.Preset<UserPresetAvatar>) =
      update { user -> updateAvatar.updateWithPreset(user, preset) }

  fun cropAvatar(crop: suspend () -> CropResult) = update { user ->
    when (val result = crop()) {
      CropResult.Cancelled -> true
      is CropResult.Success -> {
        val format = AppImageFormat.Webp
        updateAvatar.updateWithBytes(user, result.bitmap.encodeToByteArray(format, 80), format)
      }
      else -> false
    }
  }

  private fun update(action: suspend (User) -> Boolean) {
    val user = (profile.value as? ProfileState.Ready)?.user ?: return
    if (edit.value == AvatarEditState.Updating) return
    edit.value = AvatarEditState.Updating
    viewModelScope.launch {
      val success = runSuspendCatching { action(user) }.getOrDefault(false)
      edit.value = if (success) AvatarEditState.Idle else AvatarEditState.Failed
    }
  }
}
