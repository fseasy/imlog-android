package top.fseasy.imlog.features.home.conversation.composer2.voice

import top.fseasy.imlog.domain.media.audio.Waveform
import top.fseasy.imlog.domain.model.VoiceDraft

// 宏观模式：只保留结构性数据，低频：只有切模式时才发射
sealed interface VoiceComposerMode {
  data object Initializing : VoiceComposerMode

  data object Idle : VoiceComposerMode

  data object HoldRecording : VoiceComposerMode

  data class LockedRecording(
      val baseWaveform: Waveform?, // 历史底稿波形，静态数据
  ) : VoiceComposerMode

  data class Draft(val draft: VoiceDraft.Committed) : VoiceComposerMode
}
