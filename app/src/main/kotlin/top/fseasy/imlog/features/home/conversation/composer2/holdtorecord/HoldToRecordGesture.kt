package top.fseasy.imlog.features.home.conversation.composer2.holdtorecord

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset

/** 业务判定的达成目标 */
enum class HoldToRecordGestureTarget {
  Normal, // 原地录音
  Cancel, // 取消
  Lock, // 向上锁定
}

/** 手势倾向的实时意图（包含 UI 渲染方向） */
enum class HoldToRecordGestureIntent {
  Idle, // 原地/死区内
  Lock, // 向上
  CancelLeft, // 向左取消
  CancelRight, // 向右取消
}

@Immutable
data class GestureEvaluation(
    val intent: HoldToRecordGestureIntent,
    val progress: Float, // 0.0 ~ 1.0 (当前意图达成度)
    val dragOffset: Offset,
) {
  /** 达成目标：progress 达标时映射为对应的业务终态 */
  val confirmedTarget: HoldToRecordGestureTarget
    get() =
        if (progress >= 1f) {
          when (intent) {
            HoldToRecordGestureIntent.Lock -> HoldToRecordGestureTarget.Lock
            HoldToRecordGestureIntent.CancelLeft,
            HoldToRecordGestureIntent.CancelRight -> HoldToRecordGestureTarget.Cancel
            HoldToRecordGestureIntent.Idle -> HoldToRecordGestureTarget.Normal
          }
        } else {
          HoldToRecordGestureTarget.Normal
        }

  companion object {
    val Idle = GestureEvaluation(HoldToRecordGestureIntent.Idle, 0f, Offset.Zero)
  }
}
