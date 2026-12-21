package top.fseasy.imlog.features.home.conversation.timeline.card

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.domain.model.message.MessageContent
import top.fseasy.imlog.features.home.conversation.MediaPlaybackUiBridge
import top.fseasy.imlog.features.home.conversation.OpenFileAction
import top.fseasy.imlog.features.home.conversation.ReadMediaPlaybackStateAndRenderForMessage
import top.fseasy.imlog.features.home.conversation.ShowFullScreenAction
import top.fseasy.imlog.features.home.conversation.timeline.TimelineMessageUiModel
import top.fseasy.imlog.features.home.conversation.timeline.isOwn
import top.fseasy.imlog.features.home.conversation.timeline.toTextString
import top.fseasy.imlog.ui.commonmain.util.LocalImTimeFormatter
import top.fseasy.imlog.ui.components.contextmenu.contextMenuClickable
import kotlin.math.roundToInt
import kotlin.time.Instant

enum class ThreadStackPosition {
  STANDALONE,
  TOP,
  MIDDLE,
  BOTTOM,
}

sealed interface AsrDisplayState {
  data object Loading : AsrDisplayState

  data class Ready(val text: String) : AsrDisplayState
}

@Composable
fun MessageCard(
    messageItem: TimelineMessageUiModel,
    mediaPlaybackUiBridge: MediaPlaybackUiBridge,
    onShowFullScreenMessage: (ShowFullScreenAction) -> Unit,
    onOpenFile: OpenFileAction,
    onShowContextMenu: (IntOffset) -> Unit,
    modifier: Modifier = Modifier,
    threadStackPosition: ThreadStackPosition = ThreadStackPosition.STANDALONE,
    showThreadViewFull: Boolean = false,
    onOpenThread: (() -> Unit)? = null,
    onTagClick: (String) -> Unit = {},
    // TODO: 后续直接从 messageItem / content 读取
    caption: String? = null,
    asrState: AsrDisplayState? = null,
    tags: List<String> = emptyList(),
) {
  val isOwn = messageItem.sender.isOwn()
  val cardShape = remember(threadStackPosition) { resolveCardShape(threadStackPosition) }
  val containerColor = resolveCardContainerColor(isOwn)
  val borderStroke = resolveCardBorder(isOwn)
  val resources = LocalResources.current

  val cardClickAction: (() -> Unit)? =
      when (val content = messageItem.content) {
        is MessageContent.Image -> ({
              onShowFullScreenMessage(ShowFullScreenAction.ShowImage(messageItem.id))
            })
        is MessageContent.Video -> ({
              onShowFullScreenMessage(ShowFullScreenAction.ShowVideo(messageItem.id, content))
            })
        is MessageContent.GenericFile -> ({
              val displayNameText =
                  content.displayFilename.toTextString(
                      content.type,
                      mimeType = content.mimeType,
                      resources = resources,
                  )
              onOpenFile(
                  messageItem.id,
                  displayNameText,
                  content.mimeType,
              )
            })
        else -> null
      }

  Surface(
      shape = cardShape,
      color = containerColor,
      border = borderStroke,
      modifier =
          modifier
              .fillMaxWidth()
              // 保留全卡片长按唤醒菜单；单击未拦截区域可穿透给外层收起键盘
              .contextMenuClickable(
                  onClick = cardClickAction,
                  onLongClickWithPosition = onShowContextMenu,
              ),
  ) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // 1. Header：角色标识（仅 AI Bot）+ 消息发布时间 + ••• 单击菜单入口
      MessageCardHeader(
          createdAt = messageItem.createdAt,
          isOwn = isOwn,
          onMoreClick = onShowContextMenu,
      )

      // 2. Body：各媒体/文本主体
      when (val content = messageItem.content) {
        is MessageContent.Text -> {
          TextMessageContent(text = content.text)
        }

        is MessageContent.Image -> {
          ImageMessageContent(
              messageId = messageItem.id,
              content = content,
              modifier = Modifier.clip(RoundedCornerShape(BUBBLE_MEDIA_INNER_CORNER_DP.dp)),
          )
        }

        is MessageContent.Video -> {
          VideoMessageContent(
              messageId = messageItem.id,
              content = content,
              modifier = Modifier.clip(RoundedCornerShape(BUBBLE_MEDIA_INNER_CORNER_DP.dp)),
          )
        }

        is MessageContent.Voice -> {
          ReadMediaPlaybackStateAndRenderForMessage(
              mediaPlaybackUiBridge = mediaPlaybackUiBridge,
              messageId = messageItem.id,
              totalDuration = content.duration,
          ) { playTarget, currentPlaybackState, playPositionProvider ->
            VoiceMessageContent(
                playTarget = playTarget,
                sender = messageItem.sender,
                content = content,
                isOwnMessage = isOwn,
                playbackState = currentPlaybackState,
                playPositionProvider = playPositionProvider,
                onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(playTarget) },
                onSeek = { ratio -> mediaPlaybackUiBridge.onSeek(playTarget, ratio) },
                onSpeedChange = { mediaPlaybackUiBridge.onCycleSpeed(playTarget) },
                modifier = Modifier.fillMaxWidth(),
            )
          }
        }

        is MessageContent.Audio -> {
          ReadMediaPlaybackStateAndRenderForMessage(
              mediaPlaybackUiBridge = mediaPlaybackUiBridge,
              messageId = messageItem.id,
              totalDuration = content.duration,
          ) { playTarget, currentPlaybackState, playPositionProvider ->
            AudioMessageContent(
                playTarget = playTarget,
                content = content,
                isOwnMessage = isOwn,
                playbackState = currentPlaybackState,
                playPositionProvider = playPositionProvider,
                onTogglePlay = { mediaPlaybackUiBridge.onTogglePlay(playTarget) },
                onSeek = { ratio -> mediaPlaybackUiBridge.onSeek(playTarget, ratio) },
                onSpeedChange = { mediaPlaybackUiBridge.onCycleSpeed(playTarget) },
                modifier = Modifier.fillMaxWidth(),
            )
          }
        }

        is MessageContent.GenericFile -> {
          GenericFileMessageContent(
              content = content,
              modifier =
                  Modifier.fillMaxWidth().clip(RoundedCornerShape(BUBBLE_MEDIA_INNER_CORNER_DP.dp)),
          )
        }
      }

      // 3. 备注 / 描述（Caption，仅非空时渲染）
      if (!caption.isNullOrBlank()) {
        Text(
            text = caption,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
      }

      // 4. ASR 转写结果（次级视觉权重，超长默认折叠）
      if (asrState != null) {
        AsrTranscriptBlock(asrState = asrState)
      }

      // 5. Tags 与 Thread 入口底部行
      if (tags.isNotEmpty() || (showThreadViewFull && onOpenThread != null)) {
        MessageCardFooter(
            tags = tags,
            showThreadViewFull = showThreadViewFull && onOpenThread != null,
            onTagClick = onTagClick,
            onOpenThread = onOpenThread ?: {},
        )
      }
    }
  }
}

@Composable
private fun MessageCardHeader(
    createdAt: Instant,
    isOwn: Boolean,
    onMoreClick: (IntOffset) -> Unit,
) {
  val timeFormatter = LocalImTimeFormatter.current
  val timeText = timeFormatter.formatMessageTime(createdAt)
  var moreBtnCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

  Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (!isOwn) {
        Surface(
            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
            shape = RoundedCornerShape(6.dp),
        ) {
          Text(
              text = "AI",
              style =
                  MaterialTheme.typography.labelSmall.copy(
                      fontWeight = FontWeight.SemiBold,
                      fontSize = 10.sp,
                  ),
              color = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }

      Text(
          text = timeText,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
      )
    }

    // 单击出菜单按钮（视觉克制，热区 32dp+ 易点按）
    // 注：若 MessageContextMenu 使用 window 坐标，可将 localToRoot 替换为 localToWindow
    Box(
        modifier =
            Modifier.size(width = 36.dp, height = 24.dp)
                .clip(RoundedCornerShape(8.dp))
                .onGloballyPositioned { moreBtnCoords = it }
                .clickable(role = Role.Button) {
                  val anchor =
                      moreBtnCoords
                          ?.takeIf { it.isAttached }
                          ?.let { coords ->
                            val pos =
                                coords.localToWindow(
                                    Offset(
                                        x = coords.size.width / 2f,
                                        y = coords.size.height / 2f,
                                    ),
                                )
                            IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
                          } ?: IntOffset.Zero
                  onMoreClick(anchor)
                },
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          // 可按需替换为自定义横向 ••• 图标资源
          imageVector = Icons.Default.MoreVert,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
          modifier = Modifier.size(16.dp),
      )
    }
  }
}

@Composable
private fun AsrTranscriptBlock(
    asrState: AsrDisplayState,
    modifier: Modifier = Modifier,
) {
  val accentColor = MaterialTheme.colorScheme.outlineVariant
  var expanded by remember { mutableStateOf(false) }
  var hasOverflow by remember { mutableStateOf(false) }

  Column(
      modifier =
          modifier
              .fillMaxWidth()
              .drawBehind {
                drawLine(
                    color = accentColor,
                    start = Offset(x = 1.dp.toPx(), y = 2.dp.toPx()),
                    end = Offset(x = 1.dp.toPx(), y = size.height - 2.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                )
              }
              .padding(start = 10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    when (asrState) {
      AsrDisplayState.Loading -> {
        Text(
            text = "正在转写语音...",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        )
      }

      is AsrDisplayState.Ready -> {
        Text(
            text = asrState.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
              if (!expanded) {
                hasOverflow = result.hasVisualOverflow
              }
            },
        )
        if (hasOverflow || expanded) {
          Text(
              text = if (expanded) "收起" else "展开全文",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
              color = MaterialTheme.colorScheme.primary,
              modifier =
                  Modifier.clip(RoundedCornerShape(4.dp))
                      .clickable(role = Role.Button) { expanded = !expanded }
                      .padding(vertical = 2.dp),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageCardFooter(
    tags: List<String>,
    showThreadViewFull: Boolean,
    onTagClick: (String) -> Unit,
    onOpenThread: () -> Unit,
) {
  Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    if (tags.isNotEmpty()) {
      FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        tags.forEach { tag ->
          Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
              shape = RoundedCornerShape(8.dp),
              modifier =
                  Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) {
                    onTagClick(tag)
                  },
          ) {
            Text(
                text = "#$tag",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }
    }

    if (showThreadViewFull) {
      Spacer(modifier = Modifier.height(1.dp))
      Surface(
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
          shape = RoundedCornerShape(8.dp),
          modifier =
              Modifier.clip(RoundedCornerShape(8.dp))
                  .clickable(role = Role.Button, onClick = onOpenThread),
      ) {
        Text(
            text = "Thread · 查看完整串 ›",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  }
}

private fun resolveCardShape(position: ThreadStackPosition): Shape {
  val large = BUBBLE_CARD_CORNER_LARGE_DP.dp
  val small = BUBBLE_CARD_CORNER_SMALL_DP.dp
  return when (position) {
    ThreadStackPosition.STANDALONE -> RoundedCornerShape(large)
    ThreadStackPosition.TOP ->
        RoundedCornerShape(topStart = large, topEnd = large, bottomStart = small, bottomEnd = small)
    ThreadStackPosition.MIDDLE -> RoundedCornerShape(small)
    ThreadStackPosition.BOTTOM ->
        RoundedCornerShape(topStart = small, topEnd = small, bottomStart = large, bottomEnd = large)
  }
}

@Composable
private fun resolveCardContainerColor(isOwn: Boolean): Color =
    if (isOwn) {
      MaterialTheme.colorScheme.surfaceContainerLow
    } else {
      MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
    }

@Composable
private fun resolveCardBorder(isOwn: Boolean): BorderStroke =
    if (isOwn) {
      BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    } else {
      BorderStroke(0.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
    }
