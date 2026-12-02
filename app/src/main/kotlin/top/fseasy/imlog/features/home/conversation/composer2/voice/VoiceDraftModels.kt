package top.fseasy.imlog.features.home.conversation.composer2.voice

import androidx.compose.runtime.Immutable
import top.fseasy.imlog.domain.media.audio.RecordingOsEvent
import top.fseasy.imlog.domain.media.audio.Waveform

@Immutable
data class VoicePlayerUiState(
    val durationText: String,
    val waveform: Waveform, // 已经适配当前设备宽度的柱状高度列表
    val playbackProgress: Float,
    val isPlaying: Boolean = false,
)

// 宏观模式：只保留结构性数据，低频：只有切模式时才发射
sealed interface VoiceComposerMode {
  data object Initializing : VoiceComposerMode

  data object Idle : VoiceComposerMode

  data object HoldRecording : VoiceComposerMode

  data class LockedRecording(
      val baseWaveform: Waveform?, // 历史底稿波形，静态数据
  ) : VoiceComposerMode

  data class Draft(val playerUiState: VoicePlayerUiState) : VoiceComposerMode
}

internal data class RecordingOsEventSession(
    val event: RecordingOsEvent,
    val sessionToken: Any,
)
