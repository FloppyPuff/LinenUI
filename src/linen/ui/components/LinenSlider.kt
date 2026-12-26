package linen.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenMotion
import linen.ui.theme.DisplayFontFamily
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenStrings
import linen.ui.theme.rememberReducedMotion
import kotlin.math.abs
import kotlin.math.roundToInt

/** 归一化安全范围：过滤非有限值并纠正反向区间，防止 coerceIn 抛出 IllegalArgumentException。 */
internal fun sliderSafeRange(valueRange: ClosedFloatingPointRange<Float>): ClosedFloatingPointRange<Float> {
    val a = if (valueRange.start.isFinite()) valueRange.start else 0f
    val b = if (valueRange.endInclusive.isFinite()) valueRange.endInclusive else 1f
    return if (a <= b) a..b else b..a
}

/** 计算滑块当前值在 `valueRange` 内的归一化位置（`0f..1f`），非法跨度安全退化。 */
internal fun sliderFractionOf(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
): Float {
    if (!value.isFinite()) return 0f
    val safe = sliderSafeRange(valueRange)
    val span = (safe.endInclusive - safe.start).coerceAtLeast(0.0001f)
    if (safe.endInclusive <= safe.start) return 0f
    val fraction = (value - safe.start) / span
    if (!fraction.isFinite()) return 0f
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
    val safe = sliderSafeRange(valueRange)
    val safeCurrent = if (currentValue.isFinite()) currentValue.coerceIn(safe.start, safe.endInclusive) else safe.start
    if (!deltaPx.isFinite()) return safeCurrent
    val span = (safe.endInclusive - safe.start).coerceAtLeast(0.0001f)
    if (safe.endInclusive <= safe.start) return safe.start
    val safeWidth = if (usableWidthPx.isFinite()) usableWidthPx.coerceAtLeast(1f) else 1f
    val deltaFraction = deltaPx / safeWidth
    val advanced = safeCurrent + deltaFraction * span
    if (!advanced.isFinite()) return safeCurrent
    return advanced.coerceIn(safe.start, safe.endInclusive)
}

/** 根据归一化位置计算触感分桶；桶数非法时返回 0 桶（不触发任何触感）。 */
internal fun sliderHapticBucketOf(fraction: Float, bucketCount: Int): Int {
    if (bucketCount <= 0) return 0
    val safeFraction = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
    return (safeFraction * bucketCount).roundToInt()
}

/** 计算 RTL/LTR 下滑块的视觉归一化位置。 */
internal fun sliderEffectiveFraction(fraction: Float, isRtl: Boolean): Float {
    val safe = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
    return if (isRtl) 1f - safe else safe
}

/** 计算 RTL/LTR 下水平拖动像素增量对数值方向的映射。 */
internal fun sliderDirectionalDeltaPx(rawDeltaPx: Float, isRtl: Boolean): Float =
    if (isRtl) -rawDeltaPx else rawDeltaPx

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
    val strings = LocalLinenStrings.current
    val haptics = LocalLinenHaptics.current
    val reducedMotion = rememberReducedMotion()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val safeRange = sliderSafeRange(valueRange)
    val span = (safeRange.endInclusive - safeRange.start).coerceAtLeast(0.0001f)
    val fraction = sliderFractionOf(value, safeRange)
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
    val activeColors = remember(colors.sliderActiveStart, colors.sliderActiveEnd) {
        listOf(colors.sliderActiveStart, colors.sliderActiveEnd)
    }
    val activeBrush = remember(activeColors) {
        Brush.horizontalGradient(colors = activeColors)
    }
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val visualFraction = sliderEffectiveFraction(fraction, isRtl)
    var sliderWidthPx by remember { mutableIntStateOf(0) }

    val hasStepButtons = stepAmount != null && stepAmount > 0f
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = if (hasStepButtons) 6.dp else 16.dp,
                top = if (hasStepButtons) 2.dp else 12.dp,
                bottom = 12.dp,
            ),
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
            if (hasStepButtons) {
                val epsilon = span * 0.001f
                val canDecrease = value > safeRange.start + epsilon
                val canIncrease = value < safeRange.endInclusive - epsilon
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    SliderStepButton(
                        isPlus = false,
                        enabled = canDecrease,
                        contentDescription = strings.formatDecreaseLabel(label),
                        onClick = {
                            val next = (currentValue - stepAmount).coerceIn(safeRange.start, safeRange.endInclusive)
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
                        modifier = Modifier.widthIn(min = 38.dp),
                    )
                    SliderStepButton(
                        isPlus = true,
                        enabled = canIncrease,
                        contentDescription = strings.formatIncreaseLabel(label),
                        onClick = {
                            val next = (currentValue + stepAmount).coerceIn(safeRange.start, safeRange.endInclusive)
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

        Spacer(Modifier.height(if (hasStepButtons) 0.dp else 8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = if (hasStepButtons) 10.dp else 0.dp)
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
                            current = currentValue.let { if (it.isFinite()) it else safeRange.start }
                                .coerceIn(safeRange.start, safeRange.endInclusive),
                            range = safeRange,
                        )
                        setProgress { targetValue ->
                            val clamped = (if (targetValue.isFinite()) targetValue else safeRange.start)
                                .coerceIn(safeRange.start, safeRange.endInclusive)
                            if (clamped != currentValue) {
                                currentOnValueChange(clamped)
                                currentOnFinished?.invoke()
                                true
                            } else {
                                false
                            }
                        }
                    }
                    .pointerInput(valueRange, hapticBucketCount, isRtl) {
                        val thumbRadiusPx = 10.dp.toPx()
                        val edgeInsetPx = thumbRadiusPx + 1.5.dp.toPx()
                        val touchSlop = viewConfiguration.touchSlop

                        fun emitValue(newValue: Float) {
                            val clamped = (if (newValue.isFinite()) newValue else safeRange.start)
                                .coerceIn(safeRange.start, safeRange.endInclusive)
                            val bucket = sliderHapticBucketOf(sliderFractionOf(clamped, safeRange), hapticBucketCount)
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
                                    deltaPx = sliderDirectionalDeltaPx(newX - lastX, isRtl),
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

                // 激活轨：与开关同色同频的纯净主题主色，带极克制光泽过渡（RTL 从右侧生长）
                val thumbCenterX = (trackLeft + trackWidth * visualFraction).coerceIn(trackLeft, trackRight)
                val activeLeft = if (isRtl) thumbCenterX else trackLeft
                val activeWidth = if (isRtl) {
                    (trackRight - thumbCenterX).coerceAtLeast(0f)
                } else {
                    (thumbCenterX - trackLeft).coerceAtLeast(0f)
                }
                if (activeWidth > 0.5f) {
                    drawRoundRect(
                        brush = activeBrush,
                        topLeft = Offset(activeLeft, trackTop),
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
                    fraction = visualFraction,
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
                                    .background(colors.switchOnThumb, CircleShape)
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
                .size(48.dp)
                .semantics { this.contentDescription = contentDescription }
                .then(
                    if (enabled) {
                        Modifier.clickable(
                            role = Role.Button,
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(colors.well),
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
    val outerInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .semantics { this.contentDescription = contentDescription }
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = outerInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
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
                .clearAndSetSemantics {},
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
}
