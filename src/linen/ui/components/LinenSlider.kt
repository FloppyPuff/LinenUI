package linen.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenMotion
import linen.ui.theme.DisplayFontFamily
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion
import kotlin.math.abs
import kotlin.math.roundToInt

/** 计算滑块当前值在 `valueRange` 内的归一化位置（`0f..1f`），非法跨度安全退化。 */
internal fun sliderFractionOf(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
): Float {
    if (value.isNaN()) return 0f
    val rawSpan = valueRange.endInclusive - valueRange.start
    val span = if (rawSpan.isNaN()) 0.0001f else rawSpan.coerceAtLeast(0.0001f)
    val fraction = (value - valueRange.start) / span
    if (fraction.isNaN()) return 0f
    return fraction.coerceIn(0f, 1f)
}

/**
 * 相对位移增量累加并逐帧钳位：拖过端点时立即贴边而不累计「越界欠账」，
 * 反向拖动第一像素即跟手；可用宽度非法时安全退化不产生 NaN。
 */
internal fun sliderAdvanceValue(
    currentValue: Float,
    deltaPx: Float,
    usableWidthPx: Float,
    valueRange: ClosedFloatingPointRange<Float>,
): Float {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val safeWidth = usableWidthPx.coerceAtLeast(1f)
    val deltaFraction = deltaPx / safeWidth
    val advanced = currentValue + deltaFraction * span
    if (advanced.isNaN()) return currentValue.coerceIn(valueRange.start, valueRange.endInclusive)
    return advanced.coerceIn(valueRange.start, valueRange.endInclusive)
}

/** 根据归一化位置计算触感分桶；桶数非法时返回 0 桶（不触发任何触感）。 */
internal fun sliderHapticBucketOf(fraction: Float, bucketCount: Int): Int {
    if (bucketCount <= 0) return 0
    val safeFraction = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
    return (safeFraction * bucketCount).roundToInt()
}

/** 圆钮左上角像素偏移：始终把圆钮（含放大态）限制在控件宽度内，不画出卡片边缘。 */
internal fun sliderThumbLeftPx(
    widthPx: Float,
    edgeInsetPx: Float,
    thumbRadiusPx: Float,
    fraction: Float,
): Float {
    val safeWidth = widthPx.coerceAtLeast(0f)
    val trackWidthPx = (safeWidth - edgeInsetPx * 2f).coerceAtLeast(0f)
    val raw = edgeInsetPx + trackWidthPx * fraction.coerceIn(0f, 1f) - thumbRadiusPx
    val maxLeft = (safeWidth - thumbRadiusPx * 2f).coerceAtLeast(0f)
    return raw.coerceIn(0f, maxLeft)
}

/**
 * Linen Cobalt 防误触胶囊轨道滑块：
 * - **竖向滚动优先**：按下不立即消费事件、不跳变数值；仅当水平位移明确超过 `touchSlop` 且横向占比显著大于纵向时才锁定拖拽；
 * - **相对位移拖调**：锁定横拖后从当前值平滑微调，杜绝手指轻碰轨道导致数值突变；
 * - **可选 `− / +` 步进微调**：传入 [stepAmount] 时在数值两侧展示紧凑步进钮，支持零误触精准微调。
 */
@Composable
fun LinenSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    hapticBucketCount: Int = 20,
    stepAmount: Float? = null,
) {
    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val reducedMotion = rememberReducedMotion()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = sliderFractionOf(value, valueRange)
    var lastBucket by remember { mutableIntStateOf(sliderHapticBucketOf(fraction, hapticBucketCount)) }
    var isDragging by remember { mutableStateOf(false) }

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.10f else 1f,
        // 临界阻尼（dampingRatio = 1）无过冲：圆钮放大/复位不会在端点处冲出轨道
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)
        },
        label = "sliderThumbScale",
    )
    val trackHeightDp by animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 7.5f else 6f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "sliderTrackHeight",
    )

    val isDark = colors.isDark
    val trackBg = colors.sliderTrackBg
    val activeColors = listOf(colors.sliderActiveStart, colors.sliderActiveEnd)
    val density = LocalDensity.current
    var sliderWidthPx by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = colors.ink,
                style = LinenCobaltTypography.rowLabel,
                modifier = Modifier.weight(1f),
            )
            if (stepAmount != null && stepAmount > 0f) {
                val epsilon = span * 0.001f
                val canDecrease = value > valueRange.start + epsilon
                val canIncrease = value < valueRange.endInclusive - epsilon
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SliderStepButton(
                        isPlus = false,
                        enabled = canDecrease,
                        contentDescription = "减小$label",
                        onClick = {
                            val next = (currentValue - stepAmount).coerceIn(valueRange.start, valueRange.endInclusive)
                            haptics.tick()
                            currentOnValueChange(next)
                            currentOnFinished?.invoke()
                        },
                    )
                    Text(
                        text = valueText,
                        color = colors.cardActionAccentFg,
                        fontFamily = DisplayFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = LinenCobaltTypography.countPill,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(min = 42.dp),
                    )
                    SliderStepButton(
                        isPlus = true,
                        enabled = canIncrease,
                        contentDescription = "增大$label",
                        onClick = {
                            val next = (currentValue + stepAmount).coerceIn(valueRange.start, valueRange.endInclusive)
                            haptics.tick()
                            currentOnValueChange(next)
                            currentOnFinished?.invoke()
                        },
                    )
                }
            } else {
                Text(
                    text = valueText,
                    color = colors.cardActionAccentFg,
                    fontFamily = DisplayFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = LinenCobaltTypography.countPill,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .onSizeChanged { sliderWidthPx = it.width },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .semantics {
                        contentDescription = label
                        stateDescription = valueText
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = currentValue.coerceIn(valueRange.start, valueRange.endInclusive),
                            range = valueRange,
                        )
                        setProgress { targetValue ->
                            val clamped = targetValue.coerceIn(valueRange.start, valueRange.endInclusive)
                            if (clamped != currentValue) {
                                currentOnValueChange(clamped)
                                currentOnFinished?.invoke()
                                true
                            } else {
                                false
                            }
                        }
                    }
                    .pointerInput(valueRange, hapticBucketCount) {
                        val thumbRadiusPx = 10.dp.toPx()
                        val edgeInsetPx = thumbRadiusPx + 1.5.dp.toPx()
                        val touchSlop = viewConfiguration.touchSlop

                        fun emitValue(newValue: Float) {
                            val clamped = newValue.coerceIn(valueRange.start, valueRange.endInclusive)
                            val bucket = sliderHapticBucketOf(sliderFractionOf(clamped, valueRange), hapticBucketCount)
                            if (bucket != lastBucket) {
                                lastBucket = bucket
                                haptics.tick()
                            }
                            currentOnValueChange(clamped)
                        }

                        awaitEachGesture {
                            // 不消费 down、不跳变数值，把竖向滚动判定权完整留给父容器
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downPos = down.position
                            var lockedDrag = false
                            // 增量累加并逐帧钳位：手指拖过端点后反向拖回立即跟手，不再有「越界欠账」
                            var lastX = downPos.x
                            var virtualValue = currentValue

                            var finishedNotified = false
                            fun applyDragDelta(newX: Float) {
                                val usableWidth = (size.width - edgeInsetPx * 2f).coerceAtLeast(1f)
                                virtualValue = sliderAdvanceValue(
                                    currentValue = virtualValue,
                                    deltaPx = newX - lastX,
                                    usableWidthPx = usableWidth,
                                    valueRange = valueRange,
                                )
                                lastX = newX
                                emitValue(virtualValue)
                            }
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                        if (lockedDrag) {
                                            // 抬手事件携带最终坐标：补上最后一段位移再结算，避免末帧 1–2px 丢失
                                            applyDragDelta(change.position.x)
                                            finishedNotified = true
                                            currentOnFinished?.invoke()
                                        }
                                        break
                                    }

                                    if (!lockedDrag) {
                                        if (change.isConsumed) break
                                        val dx = change.position.x - downPos.x
                                        val dy = change.position.y - downPos.y
                                        val absDx = abs(dx)
                                        val absDy = abs(dy)
                                        if (absDy > touchSlop && absDy > absDx * 1.1f) {
                                            // 明确纵向滚动意图：主动让出，绝不误触滑块
                                            break
                                        }
                                        if (absDx > touchSlop && absDx > absDy * 1.25f) {
                                            lockedDrag = true
                                            isDragging = true
                                            lastX = change.position.x
                                            virtualValue = currentValue
                                            lastBucket = sliderHapticBucketOf(
                                                sliderFractionOf(virtualValue, valueRange),
                                                hapticBucketCount,
                                            )
                                            haptics.tick()
                                            change.consume()
                                        }
                                    } else {
                                        change.consume()
                                        applyDragDelta(change.position.x)
                                    }
                                }
                            } finally {
                                if (lockedDrag) {
                                    isDragging = false
                                    // 拖拽因取消 / 离开组合中断时也结算一次，避免持久化层丢失当前值
                                    if (!finishedNotified) {
                                        currentOnFinished?.invoke()
                                    }
                                }
                            }
                        }
                    },
            ) {
                val thumbRadius = 10.dp.toPx()
                val edgeInset = thumbRadius + 1.5.dp.toPx()
                val trackHeight = trackHeightDp.dp.toPx()
                // 轨道两端留出精确滑块半径 + 投影余量，确保 0% 与 100% 严格对齐卡片内容左右基准线
                val trackLeft = edgeInset
                val trackRight = (size.width - edgeInset).coerceAtLeast(trackLeft)
                val trackWidth = (trackRight - trackLeft).coerceAtLeast(0f)
                val centerY = size.height / 2f
                val trackTop = centerY - trackHeight / 2f
                val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

                // 底轨 + 微凹槽细边（与开关关闭轨、分段槽同源）
                drawRoundRect(
                    color = trackBg,
                    topLeft = Offset(trackLeft, trackTop),
                    size = Size(trackWidth, trackHeight),
                    cornerRadius = corner,
                )
                val slotBorderPx = 0.55.dp.toPx()
                val slotHalf = slotBorderPx / 2f
                drawRoundRect(
                    color = if (isDark) Color.White.copy(alpha = 0.06f) else colors.shadowTint.copy(alpha = 0.07f),
                    topLeft = Offset(trackLeft + slotHalf, trackTop + slotHalf),
                    size = Size(
                        (trackWidth - slotBorderPx).coerceAtLeast(1f),
                        (trackHeight - slotBorderPx).coerceAtLeast(1f),
                    ),
                    cornerRadius = CornerRadius(
                        (trackHeight / 2f - slotHalf).coerceAtLeast(0f),
                        (trackHeight / 2f - slotHalf).coerceAtLeast(0f),
                    ),
                    style = Stroke(width = slotBorderPx),
                )

                // 激活轨：与开关同色同频的纯净主题主色，带极克制光泽过渡
                val thumbCenterX = (trackLeft + trackWidth * fraction).coerceIn(trackLeft, trackRight)
                val activeWidth = (thumbCenterX - trackLeft).coerceAtLeast(0f)
                if (activeWidth > 0.5f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = activeColors,
                            startX = trackLeft,
                            endX = (trackLeft + activeWidth).coerceAtLeast(trackLeft + 1f),
                        ),
                        topLeft = Offset(trackLeft, trackTop),
                        size = Size(activeWidth, trackHeight),
                        cornerRadius = corner,
                    )
                }
            }

            if (sliderWidthPx > 0) {
                val thumbRadiusPx = with(density) { 10.dp.toPx() }
                val edgeInsetPx = thumbRadiusPx + with(density) { 1.5.dp.toPx() }
                val thumbLeftPx = sliderThumbLeftPx(
                    widthPx = sliderWidthPx.toFloat(),
                    edgeInsetPx = edgeInsetPx,
                    thumbRadiusPx = thumbRadiusPx,
                    fraction = fraction,
                )
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = thumbLeftPx
                            scaleX = thumbScale
                            scaleY = thumbScale
                        }
                        .size(20.dp)
                        .then(
                            if (isDark) {
                                Modifier
                                    .shadow(
                                        elevation = 6.dp,
                                        shape = CircleShape,
                                        clip = false,
                                        ambientColor = Color.Black.copy(alpha = 0.30f),
                                        spotColor = Color.Black.copy(alpha = 0.42f),
                                    )
                                    .background(Color(0xFFF2F2F7), CircleShape)
                                    .border(
                                        width = 0.75.dp,
                                        brush = Brush.linearGradient(
                                            0f to Color.White.copy(alpha = 0.90f),
                                            1f to Color.White.copy(alpha = 0.25f),
                                        ),
                                        shape = CircleShape,
                                    )
                            } else {
                                Modifier
                                    .shadow(
                                        elevation = 6.dp,
                                        shape = CircleShape,
                                        clip = false,
                                        ambientColor = colors.shadowTint.copy(alpha = 0.08f),
                                        spotColor = colors.shadowTint.copy(alpha = 0.15f),
                                    )
                                    .background(Color.White, CircleShape)
                                    .border(
                                        width = 0.65.dp,
                                        color = colors.shadowTint.copy(alpha = 0.10f),
                                        shape = CircleShape,
                                    )
                            },
                        ),
                )
            }
        }
    }
}

/** 滑块行右侧紧凑 `− / +` 圆形步进钮：开启玻璃按钮时呈拟态玻璃果冻圆钮，关闭时回退原版极简凹圆。 */
@Composable
private fun SliderStepButton(
    isPlus: Boolean,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = LocalLinenColors.current
    val glassButtonsEnabled = LocalGlassButtonsEnabled.current
    val fgColor = if (enabled) colors.ink else colors.tertiary.copy(alpha = 0.42f)
    if (!glassButtonsEnabled) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(colors.well)
                .semantics { this.contentDescription = contentDescription }
                .then(
                    if (enabled) {
                        Modifier.clickable(role = Role.Button, onClick = onClick)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(10.dp)) {
                val stroke = 1.6.dp.toPx()
                val midY = size.height / 2f
                drawLine(
                    color = fgColor,
                    start = Offset(0f, midY),
                    end = Offset(size.width, midY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                if (isPlus) {
                    val midX = size.width / 2f
                    drawLine(
                        color = fgColor,
                        start = Offset(midX, 0f),
                        end = Offset(midX, size.height),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        return
    }
    val surfaceModifier = if (enabled) {
        Modifier.linenPebbleSurface(
            shape = CircleShape,
            tone = LinenPebbleTone.CARD_SECONDARY,
        )
    } else {
        Modifier
            .clip(CircleShape)
            .background(colors.well.copy(alpha = 0.65f))
    }
    JellyInteractive(
        spec = JellyTouchSpec.Circular,
        shape = CircleShape,
        luminousOverlayColor = colors.bgPressed.copy(alpha = 0.65f),
        luminousRimColor = Color.Unspecified,
        onClick = onClick,
        enabled = enabled,
        hapticOnPress = false,
        hapticOnClick = false,
        surfaceModifier = surfaceModifier,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier
            .size(28.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Canvas(modifier = Modifier.size(10.dp)) {
            val stroke = 1.6.dp.toPx()
            val midY = size.height / 2f
            drawLine(
                color = fgColor,
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            if (isPlus) {
                val midX = size.width / 2f
                drawLine(
                    color = fgColor,
                    start = Offset(midX, 0f),
                    end = Offset(midX, size.height),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
