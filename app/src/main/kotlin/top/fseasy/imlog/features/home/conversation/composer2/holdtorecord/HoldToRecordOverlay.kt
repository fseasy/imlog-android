package top.fseasy.imlog.features.home.conversation.composer2.holdtorecord

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.fseasy.imlog.R
import top.fseasy.imlog.domain.model.message.LoadedUsername
import top.fseasy.imlog.domain.model.message.MessageId
import top.fseasy.imlog.domain.model.message.QuotedMessageContent
import top.fseasy.imlog.features.home.conversation.components.DeletedQuoteContent
import top.fseasy.imlog.features.home.conversation.components.MatchedQuoteContent
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageSenderUiModel
import top.fseasy.imlog.features.home.conversation.timeline.QuotedMessageUiModel
import top.fseasy.imlog.ui.components.LiveDurationText
import top.fseasy.imlog.ui.components.waveform.RecordingPulseWaveform
import top.fseasy.imlog.ui.theme.ImlogTheme
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@Composable
fun HoldToRecordOverlay(
    geometry: RadialGeometry?,
    evaluationProvider: () -> GestureEvaluation,
    pulseProvider: () -> Float,
    recordingDurationProvider: () -> Duration,
    modifier: Modifier = Modifier,
    quotedMessage: QuotedMessageUiModel? = null,
) {
  if (geometry == null) return

  val density = LocalDensity.current
  val comfortableGapPx = remember(density) { with(density) { 52.dp.toPx() } }
  val maxStretchPx = remember(density) { with(density) { 18.dp.toPx() } }

  // NOTE: 这里不需要震动反馈——已经在事件里面触发了！
  // 达成目标驱动的离散状态更新（低频重组）
  val confirmedTarget by remember {
    derivedStateOf { evaluationProvider().confirmedTarget }
  }

  // 全局状态色彩过渡
  val statusColor by
      animateColorAsState(
          targetValue =
              when (confirmedTarget) {
                HoldToRecordGestureTarget.Cancel -> HoldToRecordOverlayDefaults.CancelColor
                HoldToRecordGestureTarget.Lock -> HoldToRecordOverlayDefaults.LockColor
                HoldToRecordGestureTarget.Normal -> HoldToRecordOverlayDefaults.NormalColor
              },
          label = "StatusColor",
      )

  // 原点单圆弹性入场动画
  var anchorStarted by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { anchorStarted = true }
  val anchorScale by
      animateFloatAsState(
          targetValue = if (anchorStarted) 1f else 0f,
          animationSpec =
              spring(
                  dampingRatio = Spring.DampingRatioMediumBouncy,
                  stiffness = Spring.StiffnessMediumLow,
              ),
          label = "AnchorScale",
      )

  // 向上小箭头微跳
  val chevronTransition = rememberInfiniteTransition(label = "ChevronTransition")
  val chevronBounceY by
      chevronTransition.animateFloat(
          initialValue = 0f,
          targetValue = -6f,
          animationSpec =
              infiniteRepeatable(
                  animation = tween(600, easing = FastOutSlowInEasing),
                  repeatMode = RepeatMode.Reverse,
              ),
          label = "ChevronBounceY",
      )

  val scrimBrush = remember {
    Brush.verticalGradient(
        colors =
            listOf(HoldToRecordOverlayDefaults.ScrimTop, HoldToRecordOverlayDefaults.ScrimBottom),
    )
  }

  Box(modifier = modifier.fillMaxSize().background(scrimBrush)) {
    // 1. 原点底槽、呼吸声波环与牵引核心（全在 drawBehind 阶段采样，零重组）
    Spacer(
        modifier =
            Modifier.fillMaxSize().drawBehind {
              if (anchorScale <= 0.01f) return@drawBehind

              val eval = evaluationProvider()
              val overallProgress = eval.progress
              val pulse = pulseProvider().coerceIn(0f, 1f)

              // 阻尼位移计算
              val rawDrag = eval.dragOffset
              val dragDist = hypot(rawDrag.x, rawDrag.y)
              val clampedDist = (dragDist * 0.22f).coerceAtMost(maxStretchPx)
              val directionUnit = if (dragDist > 0.001f) rawDrag / dragDist else Offset.Zero
              val elasticOffset = directionUnit * clampedDist

              val decay = overallProgress.coerceIn(0f, 1f)
              val dynamicScale = (1f - decay * 0.4f) * anchorScale
              val dynamicAlpha = (1f - decay * 0.72f).coerceIn(0f, 1f)
              val coreCenter = geometry.originPosition + elasticOffset

              // A. 底槽印记
              drawCircle(
                  color =
                      HoldToRecordOverlayDefaults.OriginTrackColor.copy(
                          alpha = HoldToRecordOverlayDefaults.OriginTrackColor.alpha * anchorScale,
                      ),
                  radius = 28.dp.toPx() * anchorScale,
                  center = geometry.originPosition,
              )

              // B. 声波呼吸外环（正常录音原地时随音量扩散）
              val haloRadius = (30.dp.toPx() + pulse * 14.dp.toPx()) * dynamicScale
              val haloAlpha = (0.18f + pulse * 0.28f) * dynamicAlpha
              drawCircle(
                  color = HoldToRecordOverlayDefaults.OriginCoreColor.copy(alpha = haloAlpha),
                  radius = haloRadius,
                  center = coreCenter,
                  style = Stroke(width = 2.dp.toPx()),
              )

              // C. 牵引核心圆
              drawCircle(
                  color = HoldToRecordOverlayDefaults.OriginCoreColor.copy(alpha = dynamicAlpha),
                  radius = 26.dp.toPx() * dynamicScale,
                  center = coreCenter,
              )
            },
    )

    // 原点核心内的麦克风图标（跟随弹性偏移与缩放，不触发重组）
    Icon(
        painter = painterResource(R.drawable.icon_mic_rounded_24),
        contentDescription = null,
        tint = HoldToRecordOverlayDefaults.OriginIconColor,
        modifier =
            Modifier.offset {
                  IntOffset(
                      x = (geometry.originPosition.x - 12.dp.toPx()).roundToInt(),
                      y = (geometry.originPosition.y - 12.dp.toPx()).roundToInt(),
                  )
                }
                .size(24.dp)
                .graphicsLayer {
                  val eval = evaluationProvider()
                  val rawDrag = eval.dragOffset
                  val dragDist = hypot(rawDrag.x, rawDrag.y)
                  val clampedDist = (dragDist * 0.22f).coerceAtMost(maxStretchPx)
                  val ux = if (dragDist > 0.001f) rawDrag.x / dragDist else 0f
                  val uy = if (dragDist > 0.001f) rawDrag.y / dragDist else 0f
                  translationX = ux * clampedDist
                  translationY = uy * clampedDist

                  val decay = eval.progress.coerceIn(0f, 1f)
                  val s = (1f - decay * 0.4f) * anchorScale
                  scaleX = s
                  scaleY = s
                  alpha = (1f - decay * 0.85f).coerceIn(0f, 1f)
                },
    )

    // 安全底边界：Lock 气泡中心往上留出 24.dp(半个气泡) + 28.dp(呼吸间距)
    val safeContentBottomDp =
        with(density) { (geometry.lockTargetPos.y - 52.dp.toPx()).toDp() }.coerceAtLeast(220.dp)

    RecordingCenterStage(
        quotedMessage = quotedMessage,
        recordingDurationProvider = recordingDurationProvider,
        pulseProvider = pulseProvider,
        statusColor = statusColor,
        currentTarget = confirmedTarget,
        modifier =
            Modifier.align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(safeContentBottomDp)
                .statusBarsPadding()
                .padding(horizontal = 24.dp),
    )

    // 3. Lock 目标气泡
    LockTargetComponent(
        lockTargetPos = geometry.lockTargetPos,
        lockProgressProvider = {
          val eval = evaluationProvider()
          if (eval.intent == HoldToRecordGestureIntent.Lock) eval.progress else 0f
        },
        isConfirmed = confirmedTarget == HoldToRecordGestureTarget.Lock,
        suppressProgressProvider = {
          val eval = evaluationProvider()
          if (
              eval.intent == HoldToRecordGestureIntent.CancelLeft ||
                  eval.intent == HoldToRecordGestureIntent.CancelRight
          )
              eval.progress
          else 0f
        },
    )

    // 向上引导小箭头
    val chevronCenterY = (geometry.lockTargetPos.y + geometry.originPosition.y) / 2f
    Icon(
        imageVector = Icons.Rounded.KeyboardArrowUp,
        contentDescription = null,
        tint = HoldToRecordOverlayDefaults.NormalColor.copy(alpha = 0.55f),
        modifier =
            Modifier.offset {
                  IntOffset(
                      x = (geometry.originPosition.x - 12.dp.toPx()).roundToInt(),
                      y = (chevronCenterY - 12.dp.toPx() + chevronBounceY.dp.toPx()).roundToInt(),
                  )
                }
                .size(24.dp)
                .graphicsLayer {
                  val eval = evaluationProvider()
                  val activeProg =
                      if (eval.intent != HoldToRecordGestureIntent.Idle) eval.progress else 0f
                  alpha = (1f - activeProg * 2.5f).coerceIn(0f, 1f)
                },
    )

    // 4. 左/右双翼文字指引
    val cancelText = stringResource(R.string.composer_hold_to_record_cancel)

    GentleShimmerWing(
        displayText = "‹ ‹ $cancelText",
        isRightWing = false,
        originPosition = geometry.originPosition,
        gapPx = comfortableGapPx,
        overallFadeOutProgressProvider = { evaluationProvider().progress },
    )

    GentleShimmerWing(
        displayText = "$cancelText › ›",
        isRightWing = true,
        originPosition = geometry.originPosition,
        gapPx = comfortableGapPx,
        overallFadeOutProgressProvider = { evaluationProvider().progress },
    )

    // 5. 动态响应 Close 气泡
    DynamicCloseTarget(
        targetCenter =
            Offset(
                geometry.originPosition.x - geometry.cancelTargetDistancePx,
                geometry.originPosition.y,
            ),
        activeProgressProvider = {
          val eval = evaluationProvider()
          if (eval.intent == HoldToRecordGestureIntent.CancelLeft) eval.progress else 0f
        },
        isConfirmed =
            confirmedTarget == HoldToRecordGestureTarget.Cancel &&
                evaluationProvider().intent == HoldToRecordGestureIntent.CancelLeft,
    )

    DynamicCloseTarget(
        targetCenter =
            Offset(
                geometry.originPosition.x + geometry.cancelTargetDistancePx,
                geometry.originPosition.y,
            ),
        activeProgressProvider = {
          val eval = evaluationProvider()
          if (eval.intent == HoldToRecordGestureIntent.CancelRight) eval.progress else 0f
        },
        isConfirmed =
            confirmedTarget == HoldToRecordGestureTarget.Cancel &&
                evaluationProvider().intent == HoldToRecordGestureIntent.CancelRight,
    )
  }
}

@Composable
internal fun RecordingCenterStage(
    quotedMessage: QuotedMessageUiModel?,
    recordingDurationProvider: () -> Duration,
    pulseProvider: () -> Float,
    statusColor: Color,
    currentTarget: HoldToRecordGestureTarget,
    modifier: Modifier = Modifier,
) {
  Column(
      modifier = modifier,
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (quotedMessage == null) {
      // 无引用时：仪表盘舒适居中在 Lock 上方的安全区域内
      Spacer(modifier = Modifier.weight(1f))
      RecordingDashboard(
          recordingDurationProvider = recordingDurationProvider,
          pulseProvider = pulseProvider,
          statusColor = statusColor,
          currentTarget = currentTarget,
      )
      Spacer(modifier = Modifier.weight(1f))
    } else {
      // 有引用时：上仪表盘 + 中间正位 Quote 卡片
      Spacer(modifier = Modifier.weight(0.55f))

      RecordingDashboard(
          recordingDurationProvider = recordingDurationProvider,
          pulseProvider = pulseProvider,
          statusColor = statusColor,
          currentTarget = currentTarget,
      )

      Spacer(modifier = Modifier.weight(0.75f))

      // 滑动进入取消或锁定时，弱化 Quote 存在感，把视线还给状态提示
      val quoteAlpha by
          animateFloatAsState(
              targetValue = if (currentTarget == HoldToRecordGestureTarget.Normal) 1f else 0.42f,
              animationSpec = tween(160),
              label = "OverlayQuoteDimAlpha",
          )

      OverlayQuoteCard(
          quotedMessage = quotedMessage,
          modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = quoteAlpha },
      )

      Spacer(modifier = Modifier.weight(0.7f))
    }
  }
}

@Composable
private fun RecordingDashboard(
    recordingDurationProvider: () -> Duration,
    pulseProvider: () -> Float,
    statusColor: Color,
    currentTarget: HoldToRecordGestureTarget,
    modifier: Modifier = Modifier,
) {
  Column(
      modifier = modifier,
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LiveDurationText(
        durationProvider = recordingDurationProvider,
        style =
            TextStyle(
                fontSize = 38.sp,
                fontWeight = FontWeight.Bold,
            ),
        color = statusColor,
    )
    Spacer(modifier = Modifier.height(10.dp))

    RecordingPulseWaveform(
        pulseProvider = pulseProvider,
        color = statusColor,
    )

    Spacer(modifier = Modifier.height(12.dp))

    val pillBg by
        animateColorAsState(
            targetValue =
                when (currentTarget) {
                  HoldToRecordGestureTarget.Normal -> HoldToRecordOverlayDefaults.GlassSurface
                  HoldToRecordGestureTarget.Cancel ->
                      HoldToRecordOverlayDefaults.CancelColor.copy(alpha = 0.22f)
                  HoldToRecordGestureTarget.Lock ->
                      HoldToRecordOverlayDefaults.LockColor.copy(alpha = 0.22f)
                },
            label = "TipPillBg",
        )
    val pillBorderColor by
        animateColorAsState(
            targetValue =
                when (currentTarget) {
                  HoldToRecordGestureTarget.Normal -> HoldToRecordOverlayDefaults.GlassBorder
                  HoldToRecordGestureTarget.Cancel ->
                      HoldToRecordOverlayDefaults.CancelColor.copy(alpha = 0.5f)
                  HoldToRecordGestureTarget.Lock ->
                      HoldToRecordOverlayDefaults.LockColor.copy(alpha = 0.5f)
                },
            label = "TipPillBorder",
        )

    Surface(
        shape = CircleShape,
        color = pillBg,
        border = BorderStroke(0.8.dp, pillBorderColor),
    ) {
      AnimatedContent(
          targetState = currentTarget,
          transitionSpec = {
            (slideInVertically { it / 2 } + fadeIn()) togetherWith
                (slideOutVertically { -it / 2 } + fadeOut())
          },
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
          label = "StatusTextTransition",
      ) { target ->
        val tipText =
            when (target) {
              HoldToRecordGestureTarget.Normal ->
                  stringResource(R.string.composer_hold_to_record_status_recording)
              HoldToRecordGestureTarget.Cancel ->
                  stringResource(R.string.composer_hold_to_record_status_release_cancel)
              HoldToRecordGestureTarget.Lock ->
                  stringResource(R.string.composer_hold_to_record_status_release_lock)
            }
        Text(
            text = tipText,
            color = statusColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
        )
      }
    }
  }
}

/** 居中放大版引用卡片：更宽、字号更大、信息层级清晰 */
@Composable
private fun OverlayQuoteCard(
    quotedMessage: QuotedMessageUiModel,
    modifier: Modifier = Modifier,
) {
  val baseTextStyle =
      MaterialTheme.typography.bodyMedium.copy(
          color = HoldToRecordOverlayDefaults.QuoteTextColor,
      )

  Surface(
      modifier = modifier,
      shape = RoundedCornerShape(18.dp),
      color = HoldToRecordOverlayDefaults.GlassSurface,
      border = BorderStroke(0.8.dp, HoldToRecordOverlayDefaults.GlassBorder),
  ) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
          modifier =
              Modifier.width(3.5.dp)
                  .fillMaxHeight()
                  .clip(CircleShape)
                  .background(HoldToRecordOverlayDefaults.QuoteAccentColor),
      )

      Box(
          modifier = Modifier.weight(1f),
          contentAlignment = Alignment.CenterStart,
      ) {
        when (quotedMessage) {
          QuotedMessageUiModel.Deleted ->
              DeletedQuoteContent(
                  textStyle = baseTextStyle.copy(fontStyle = FontStyle.Italic),
              )
          is QuotedMessageUiModel.Matched ->
              MatchedQuoteContent(
                  messageId = quotedMessage.messageId,
                  sender = quotedMessage.sender,
                  content = quotedMessage.content,
                  baseTextStyle = baseTextStyle,
                  accentColor = HoldToRecordOverlayDefaults.QuoteAccentColor,
                  textMaxLines = 4,
                  mediaThumbnailSize = 48.dp,
              )
        }
      }
    }
  }
}

@Composable
private fun LockTargetComponent(
    lockTargetPos: Offset,
    lockProgressProvider: () -> Float,
    isConfirmed: Boolean,
    suppressProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
  val scaleFactor by
      animateFloatAsState(
          targetValue = if (isConfirmed) 1.24f else 1f,
          animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
          label = "LockScale",
      )

  val bgColor by
      animateColorAsState(
          targetValue =
              if (isConfirmed) HoldToRecordOverlayDefaults.LockColor
              else HoldToRecordOverlayDefaults.GlassSurface,
          animationSpec = tween(durationMillis = 150),
          label = "LockBgColor",
      )

  Box(
      modifier =
          modifier
              .offset {
                IntOffset(
                    x = (lockTargetPos.x - 24.dp.toPx()).roundToInt(),
                    y = (lockTargetPos.y - 24.dp.toPx()).roundToInt(),
                )
              }
              .size(48.dp)
              .graphicsLayer {
                val suppress = (suppressProgressProvider() * 2.5f).coerceIn(0f, 1f)
                val lockProg = lockProgressProvider()
                val dragScale = if (isConfirmed) 1f else (1f + 0.12f * lockProg)
                alpha = 1f - suppress
                scaleX = scaleFactor * dragScale
                scaleY = scaleFactor * dragScale
              }
              .drawBehind {
                // 静止时也有柔和磨砂环，拉动时渐变高亮填充
                val lockProg = if (isConfirmed) 1f else lockProgressProvider()
                drawCircle(
                    color = bgColor.copy(alpha = 0.45f + 0.55f * lockProg),
                )
                if (!isConfirmed) {
                  drawCircle(
                      color =
                          HoldToRecordOverlayDefaults.LockRestBorderColor.copy(
                              alpha = 0.22f + 0.35f * lockProg,
                          ),
                      style = Stroke(width = 1.dp.toPx()),
                  )
                }
              },
      contentAlignment = Alignment.Center,
  ) {
    Icon(
        imageVector = Icons.Rounded.Lock,
        contentDescription = stringResource(R.string.composer_hold_to_record_lock),
        modifier = Modifier.size(21.dp),
        tint =
            if (isConfirmed) HoldToRecordOverlayDefaults.LockContentColor
            else HoldToRecordOverlayDefaults.NormalColor,
    )
  }
}

@Composable
private fun DynamicCloseTarget(
    targetCenter: Offset,
    activeProgressProvider: () -> Float,
    isConfirmed: Boolean,
    modifier: Modifier = Modifier,
) {
  val isVisible by remember { derivedStateOf { activeProgressProvider() > 0.01f } }
  if (!isVisible) return

  val confirmedScale by
      animateFloatAsState(
          targetValue = if (isConfirmed) 1.24f else 1f,
          animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
          label = "CloseConfirmedScale",
      )

  val bgColor by
      animateColorAsState(
          targetValue =
              if (isConfirmed) HoldToRecordOverlayDefaults.CancelColor
              else HoldToRecordOverlayDefaults.GlassSurface,
          animationSpec = tween(durationMillis = 150),
          label = "CloseTargetBgColor",
      )

  Box(
      modifier =
          modifier
              .offset {
                IntOffset(
                    x = (targetCenter.x - 24.dp.toPx()).roundToInt(),
                    y = (targetCenter.y - 24.dp.toPx()).roundToInt(),
                )
              }
              .size(48.dp)
              .graphicsLayer {
                val p = activeProgressProvider()
                val s = (if (isConfirmed) 1f else (0.65f + 0.35f * p)) * confirmedScale
                alpha = (p * 2f).coerceIn(0f, 1f)
                scaleX = s
                scaleY = s
              }
              .background(bgColor, CircleShape)
              .then(
                  if (!isConfirmed)
                      Modifier.border(1.dp, HoldToRecordOverlayDefaults.GlassBorder, CircleShape)
                  else Modifier,
              ),
      contentAlignment = Alignment.Center,
  ) {
    Icon(
        imageVector = Icons.Rounded.Close,
        contentDescription = stringResource(R.string.composer_hold_to_record_cancel),
        tint =
            if (isConfirmed) HoldToRecordOverlayDefaults.CancelContentColor
            else HoldToRecordOverlayDefaults.NormalColor,
        modifier = Modifier.size(22.dp),
    )
  }
}

@Composable
private fun GentleShimmerWing(
    displayText: String,
    isRightWing: Boolean,
    originPosition: Offset,
    gapPx: Float,
    overallFadeOutProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
  var textWidthPx by remember { mutableIntStateOf(0) }
  var textHeightPx by remember { mutableIntStateOf(0) }

  val shimmerTransition = rememberInfiniteTransition(label = "GentleWingShimmer")
  val shimmerProgress by
      shimmerTransition.animateFloat(
          initialValue = 0f,
          targetValue = 1f,
          animationSpec =
              infiniteRepeatable(
                  animation =
                      keyframes {
                        durationMillis = 2600
                        0.0f at 0
                        1.0f at 800 using FastOutSlowInEasing
                        1.0f at 2600
                      },
                  repeatMode = RepeatMode.Restart,
              ),
          label = "ShimmerFraction",
      )

  val currentWidth = if (textWidthPx > 0) textWidthPx.toFloat() else 100f
  val bandWidthPx = currentWidth * 0.8f

  val (startOffset, endOffset) =
      if (isRightWing) {
        val sweepStart = (currentWidth + bandWidthPx) * shimmerProgress - bandWidthPx
        Offset(sweepStart, 0f) to Offset(sweepStart + bandWidthPx, 0f)
      } else {
        val sweepStart = (currentWidth + bandWidthPx) * (1f - shimmerProgress)
        Offset(sweepStart, 0f) to Offset(sweepStart - bandWidthPx, 0f)
      }

  val shimmerBrush =
      Brush.linearGradient(
          colors =
              listOf(
                  HoldToRecordOverlayDefaults.ShimmerBase,
                  HoldToRecordOverlayDefaults.ShimmerHighlight,
                  HoldToRecordOverlayDefaults.ShimmerBase,
              ),
          start = startOffset,
          end = endOffset,
      )

  Text(
      text = displayText,
      style =
          TextStyle(
              brush = shimmerBrush,
              fontSize = 13.sp,
              fontWeight = FontWeight.Medium,
              letterSpacing = 0.8.sp,
          ),
      modifier =
          modifier
              .onSizeChanged {
                textWidthPx = it.width
                textHeightPx = it.height
              }
              .offset {
                val x =
                    if (isRightWing) {
                      (originPosition.x + gapPx).roundToInt()
                    } else {
                      (originPosition.x - gapPx - textWidthPx).roundToInt()
                    }
                val y = (originPosition.y - textHeightPx / 2f).roundToInt()
                IntOffset(x, y)
              }
              .graphicsLayer {
                val overallProgress = overallFadeOutProgressProvider()
                val fadeOut = (overallProgress * 3.3f).coerceIn(0f, 1f)
                alpha = if (textWidthPx == 0) 0f else (1f - fadeOut)
              },
  )
}

@Preview(name = "Normal Rest State", showBackground = true)
@Preview(name = "Dark Mode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LocalRadialHoldToRecordWithQuotedMessagePreview() {
  ImlogTheme {
    Surface {
      val density = LocalDensity.current
      val geometry =
          RadialGeometry.create(
              originPosition = Offset(500f, 2000f),
              density = density,
          )
      HoldToRecordOverlay(
          geometry = geometry,
          evaluationProvider = { GestureEvaluation.Idle },
          pulseProvider = { 0.45f },
          recordingDurationProvider = { 30.seconds },
          quotedMessage =
              QuotedMessageUiModel.Matched(
                  messageId = MessageId.random(),
                  sender = QuotedMessageSenderUiModel.Other(LoadedUsername.Found("Jim")),
                  content = QuotedMessageContent.Text("下午的架构评审记得把 Composer2 的状态图带上。"),
              ),
      )
    }
  }
}

@Preview(name = "Normal Rest State", showBackground = true)
@Preview(name = "Dark Mode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LocalRadialHoldToRecordWithoutQuotedMessagePreview() {
  ImlogTheme {
    Surface {
      val density = LocalDensity.current
      val geometry =
          RadialGeometry.create(
              originPosition = Offset(500f, 2000f),
              density = density,
          )
      HoldToRecordOverlay(
          geometry = geometry,
          evaluationProvider = { GestureEvaluation.Idle },
          pulseProvider = { 0.45f },
          recordingDurationProvider = { 10.seconds },
          quotedMessage = null,
      )
    }
  }
}
