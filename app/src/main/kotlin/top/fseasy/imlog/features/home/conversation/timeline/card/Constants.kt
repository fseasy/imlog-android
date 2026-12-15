package top.fseasy.imlog.features.home.conversation.timeline.card

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

const val BUBBLE_CARD_CORNER_LARGE_DP = 16
const val BUBBLE_CARD_CORNER_SMALL_DP = 4
const val BUBBLE_MEDIA_INNER_CORNER_DP = 12

// 保留原有常量，避免其他模块引用断裂
const val BUBBLE_MAX_WIDTH_IN_DP = 280
const val BUBBLE_MIN_WIDTH_IN_DP = 48
const val BUBBLE_CARD_ROUNDED_CORNER_RADIUS_IN_DP = BUBBLE_CARD_CORNER_LARGE_DP

val TextMessageTypograph
  @Composable get() = MaterialTheme.typography.bodyMedium
