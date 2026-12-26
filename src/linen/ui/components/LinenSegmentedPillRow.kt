package linen.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import linen.ui.motion.rememberEffectiveMotionSpeed
import kotlinx.coroutines.Job
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.MotionSpeedPreset
import linen.ui.theme.LinenMotion
import linen.ui.theme.DisplayFontFamily
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenTypography
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Linen Cobalt 物理拖拽分段滑块（[LinenSegmentedPillRow]）：
 * - 同包拆自 `LinenCobaltComponents.kt`，保持所有调用方零导入变更；
 * - 单手势支持点按与横向拖选、边界微拉伸、三档速度弹簧联动与 `SEGMENT` 触感。
 */

private data class SegmentedSpringSpecs(
    val mainSpring: SpringSpec<Float>,
    val edgeFrontSpring: SpringSpec<Float>,
    val edgeBackSpring: SpringSpec<Float>,
    val pressSpring: SpringSpec<Float>,
)

private fun segmentedSpringSpecs(preset: MotionSpeedPreset): SegmentedSpringSpecs {
    fun spec(damping: Float, stiffness: Float): SpringSpec<Float> = spring(
        dampingRatio = damping,
        stiffness = stiffness,
        visibilityThreshold = LinenMotion.NORMALIZED_VISIBILITY,
    )
    return when (preset) {
        MotionSpeedPreset.SNAPPY -> SegmentedSpringSpecs(
            mainSpring = spec(0.72f, 560f),
            edgeFrontSpring = spec(0.74f, 700f),
            edgeBackSpring = spec(0.74f, 460f),
            pressSpring = spec(0.70f, 860f),
        )
        MotionSpeedPreset.SMOOTH -> SegmentedSpringSpecs(
            mainSpring = spec(0.68f, 420f),
            edgeFrontSpring = spec(0.70f, 520f),
            edgeBackSpring = spec(0.70f, 340f),
            pressSpring = spec(0.65f, 650f),
        )
        MotionSpeedPreset.ELEGANT -> SegmentedSpringSpecs(
            mainSpring = spec(0.70f, 300f),
            edgeFrontSpring = spec(0.71f, 370f),
            edgeBackSpring = spec(0.71f, 240f),
            pressSpring = spec(0.67f, 460f),
        )
    }
}

private data class SegmentedTextLayouts(
    val medium: TextLayoutResult,
    val semibold: TextLayoutResult,
)

private class SegmentedGestureState(initialTarget: Int) {
    var isGestureActive: Boolean = false
    var lastAnimatedTarget: Int = initialTarget
}

/** 分段胶囊滑块在轨道内的安全包围盒（严格钳制在 `[trackPad, width - trackPad]` 内）。 */
internal data class SegmentedThumbBounds(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float,
) {
    val rightPx: Float get() = leftPx + widthPx
    val bottomPx: Float get() = topPx + heightPx
}

/**
 * 纯 JVM 可测的分段滑块边界钳制计算：
 * 弹簧过冲、拖拽越界或按压放大时将左右边严格贴壁收敛在轨道内边距中，绝不冲出轨道边界。
 */
internal fun computeSegmentedThumbBounds(
    totalWidthPx: Float,
    totalHeightPx: Float,
    trackPadPx: Float,
    count: Int,
    visualProgress: Float,
    widthSlots: Float,
    pressScale: Float,
    reducedMotion: Boolean,
): SegmentedThumbBounds {
    val minLeft = trackPadPx
    val maxRight = (totalWidthPx - trackPadPx).coerceAtLeast(minLeft)
    val contentW = (maxRight - minLeft).coerceAtLeast(1f)
    val contentH = (totalHeightPx - trackPadPx * 2f).coerceAtLeast(1f)
    val slotW = contentW / count.coerceAtLeast(1)
    val clampedWidthSlots = widthSlots.coerceIn(0.86f, 1.16f)
    val stretchExtra = (clampedWidthSlots - 1f).coerceAtLeast(0f)
    val squashY = (1f - stretchExtra * 0.55f).coerceIn(0.93f, 1f)
    val press = if (reducedMotion) 1f else pressScale.coerceIn(0.90f, 1.04f)
    val centerX = minLeft + (visualProgress + 0.5f) * slotW
    val minThumbW = minOf(contentW, contentH * 0.75f)
    val rawW = (clampedWidthSlots * slotW * press).coerceIn(minThumbW, contentW)
    val rawLeft = centerX - rawW * 0.5f
    val rawRight = centerX + rawW * 0.5f
    var left = rawLeft.coerceIn(minLeft, maxRight)
    var right = rawRight.coerceIn(minLeft, maxRight)
    if (right - left < minThumbW) {
        if (left <= minLeft + 0.5f) {
            right = (minLeft + minThumbW).coerceAtMost(maxRight)
        } else {
            left = (maxRight - minThumbW).coerceAtLeast(minLeft)
        }
    }
    val thumbH = (contentH * squashY * press).coerceIn(contentH * 0.75f, contentH)
    val thumbTop = (totalHeightPx - thumbH) * 0.5f
    return SegmentedThumbBounds(
        leftPx = left,
        topPx = thumbTop,
        widthPx = (right - left).coerceAtLeast(0f),
        heightPx = thumbH,
    )
}

@Composable
fun LinenSegmentedPillRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val colors = LocalLinenColors.current
    val glassButtonsEnabled = LocalGlassButtonsEnabled.current
    val haptics = LocalLinenHaptics.current
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val reducedMotion = rememberReducedMotion()
    val count = options.size
    val maxIndex = (count - 1).coerceAtLeast(0)
    val hasValidSelection = selectedIndex in options.indices
    val safeSelectedIndex = selectedIndex.coerceIn(0, maxIndex)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestHaptics by rememberUpdatedState(haptics)
    val springSpecs = remember(effectiveSpeed) { segmentedSpringSpecs(effectiveSpeed) }

    var wasUnselected by remember(count) { mutableStateOf(!hasValidSelection) }
    val gestureState = remember(count) { SegmentedGestureState(safeSelectedIndex) }
    val indicatorProgress = remember(count) { Animatable(safeSelectedIndex.toFloat()) }
    val leftEdge = remember(count) { Animatable(safeSelectedIndex - 0.5f) }
    val rightEdge = remember(count) { Animatable(safeSelectedIndex + 0.5f) }
    val pressScale = remember(count) { Animatable(1f) }
    var isDragging by remember(count) { mutableStateOf(false) }
    var dragProgressValue by remember(count) { mutableFloatStateOf(0f) }
    var dragLeftEdgeValue by remember(count) { mutableFloatStateOf(0f) }
    var dragRightEdgeValue by remember(count) { mutableFloatStateOf(0f) }
    val positionJob = remember(count) { arrayOfNulls<Job>(1) }
    val leftJob = remember(count) { arrayOfNulls<Job>(1) }
    val rightJob = remember(count) { arrayOfNulls<Job>(1) }
    val pressJob = remember(count) { arrayOfNulls<Job>(1) }

    fun cancelMotion() {
        positionJob[0]?.cancel()
        leftJob[0]?.cancel()
        rightJob[0]?.cancel()
    }

    fun settleSelection(
        targetIndex: Int,
        initialVelocitySlots: Float,
        directionHint: Float,
    ) {
        gestureState.lastAnimatedTarget = targetIndex
        cancelMotion()
        if (reducedMotion) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                indicatorProgress.snapTo(targetIndex.toFloat())
                leftEdge.snapTo(targetIndex - 0.5f)
                rightEdge.snapTo(targetIndex + 0.5f)
            }
            return
        }
        val target = targetIndex.toFloat()
        val currentCenter = indicatorProgress.value
        val direction = when {
            directionHint > 0.02f -> 1f
            directionHint < -0.02f -> -1f
            target > currentCenter -> 1f
            target < currentCenter -> -1f
            else -> 1f
        }
        val leftSpring = if (direction > 0f) springSpecs.edgeBackSpring else springSpecs.edgeFrontSpring
        val rightSpring = if (direction > 0f) springSpecs.edgeFrontSpring else springSpecs.edgeBackSpring
        val velocity = initialVelocitySlots.coerceIn(-14f, 14f)
        positionJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            indicatorProgress.animateTo(
                targetValue = target,
                animationSpec = springSpecs.mainSpring,
                initialVelocity = velocity,
            )
        }
        leftJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            leftEdge.animateTo(
                targetValue = target - 0.5f,
                animationSpec = leftSpring,
                initialVelocity = velocity,
            )
        }
        rightJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            rightEdge.animateTo(
                targetValue = target + 0.5f,
                animationSpec = rightSpring,
                initialVelocity = velocity,
            )
        }
    }

    LaunchedEffect(selectedIndex, count, hasValidSelection, reducedMotion, effectiveSpeed) {
        if (hasValidSelection) {
            val target = selectedIndex.toFloat()
            if (wasUnselected) {
                wasUnselected = false
                gestureState.lastAnimatedTarget = selectedIndex
                cancelMotion()
                pressJob[0]?.cancel()
                indicatorProgress.snapTo(target)
                leftEdge.snapTo(target - 0.5f)
                rightEdge.snapTo(target + 0.5f)
                pressScale.snapTo(1f)
            } else if (!gestureState.isGestureActive && gestureState.lastAnimatedTarget != selectedIndex) {
                settleSelection(selectedIndex, 0f, 0f)
            }
        } else {
            wasUnselected = true
        }
    }

    val highlightAlphaState = animateFloatAsState(
        targetValue = if (hasValidSelection) 1f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            LinenMotion.Effects.enterSpec(
                preset = effectiveSpeed,
                spatial = LinenMotion.Spatial.Compact,
                ratio = 0.42f,
            )
        },
        label = "segPillAlpha",
    )

    val trackBrush = remember(colors.isDark, colors.recessedTrack, colors.well) {
        if (colors.isDark) {
            SolidColor(colors.recessedTrack)
        } else {
            SolidColor(colors.well)
        }
    }
    val trackBorderColor = if (colors.isDark) {
        Color.White.copy(alpha = 0.06f)
    } else {
        colors.shadowTint.copy(alpha = 0.065f)
    }
    val thumbBrush = remember(colors.isDark, colors.segmentedThumbBg, colors.paper, glassButtonsEnabled) {
        if (!glassButtonsEnabled) {
            SolidColor(if (colors.isDark) colors.segmentedThumbBg else Color.White)
        } else if (colors.isDark) {
            Brush.verticalGradient(
                listOf(
                    lerpColor(colors.segmentedThumbBg, Color.White, 0.04f),
                    colors.segmentedThumbBg,
                ),
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    Color.White,
                    lerpColor(Color.White, colors.paper, 0.24f),
                ),
            )
        }
    }
    val thumbBorderBrush = remember(colors.isDark, colors.shadowTint) {
        if (colors.isDark) {
            Brush.verticalGradient(
                0.00f to Color.White.copy(alpha = 0.22f),
                0.28f to Color.White.copy(alpha = 0.045f),
                0.78f to Color.White.copy(alpha = 0.03f),
                1.00f to Color.White.copy(alpha = 0.10f),
            )
        } else {
            Brush.linearGradient(
                0.00f to Color.White.copy(alpha = 0.94f),
                0.40f to Color.White.copy(alpha = 0.34f),
                1.00f to colors.shadowTint.copy(alpha = 0.08f),
            )
        }
    }
    val selectedFg = colors.ink
    val unselectedFg = colors.secondary
    val textMeasurer = rememberTextMeasurer()
    val typography = LocalLinenTypography.current
    val displayFontFamily = DisplayFontFamily
    val labelFontSize = if (count >= 5) 12.5.sp else 13.sp
    val mediumStyle = remember(labelFontSize, typography, displayFontFamily) {
        typography.rowSub.copy(
            fontFamily = displayFontFamily,
            fontSize = labelFontSize,
            fontWeight = FontWeight.Medium,
        )
    }
    val semiboldStyle = remember(labelFontSize, typography, displayFontFamily) {
        typography.rowSub.copy(
            fontFamily = displayFontFamily,
            fontSize = labelFontSize,
            fontWeight = FontWeight.SemiBold,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(CircleShape)
            .background(trackBrush, CircleShape)
            .then(
                if (glassButtonsEnabled) {
                    Modifier.border(0.55.dp, trackBorderColor, CircleShape)
                } else {
                    Modifier
                },
            )
            .pointerInput(count, isRtl, effectiveSpeed, reducedMotion) {
                if (count <= 1) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                val trackPadPx = 3.5.dp.toPx()
                val maxOverscrollPx = 8.dp.toPx()
                val rtlSign = if (isRtl) -1f else 1f
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    gestureState.isGestureActive = true
                    val contentWidth = (size.width - trackPadPx * 2f).coerceAtLeast(1f)
                    val slotWidthPx = (contentWidth / count).coerceAtLeast(1f)
                    val maxOverscrollSlots = maxOverscrollPx / slotWidthPx
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    var dragging = false
                    var completedCleanly = false
                    var cancelledByScroll = false
                    var dragStartX = down.position.x
                    var dragStartProgress = indicatorProgress.value.coerceIn(0f, maxIndex.toFloat())
                    var lastVisualProgress = dragStartProgress
                    var lastPreviewIndex = dragStartProgress.roundToInt().coerceIn(0, maxIndex)
                    var dragVelocitySlots = 0f
                    var lastMoveX = down.position.x
                    var lastMoveTime = down.uptimeMillis
                    var lastVisualLeftEdge = dragStartProgress - 0.5f
                    var lastVisualRightEdge = dragStartProgress + 0.5f

                    if (!reducedMotion) {
                        pressJob[0]?.cancel()
                        pressJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            pressScale.animateTo(0.97f, springSpecs.pressSpring)
                        }
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } > 1) {
                                // 多指参与：立即中止当前单指手势并平滑回弹
                                cancelledByScroll = true
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            if (!change.pressed) {
                                completedCleanly = true
                                if (dragging) change.consume()
                                break
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (!dragging) {
                                if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                                    // 纵向滚动优先，不抢占列表滚动
                                    cancelledByScroll = true
                                    break
                                }
                                if (abs(dx) > touchSlop && abs(dx) >= abs(dy)) {
                                    dragging = true
                                    dragStartX = change.position.x
                                    dragStartProgress = indicatorProgress.value.coerceIn(0f, maxIndex.toFloat())
                                    lastVisualProgress = dragStartProgress
                                    lastPreviewIndex = dragStartProgress.roundToInt().coerceIn(0, maxIndex)
                                    lastMoveX = change.position.x
                                    lastMoveTime = change.uptimeMillis
                                    dragVelocitySlots = 0f
                                    cancelMotion()
                                    dragProgressValue = dragStartProgress
                                    lastVisualLeftEdge = dragStartProgress - 0.5f
                                    lastVisualRightEdge = dragStartProgress + 0.5f
                                    dragLeftEdgeValue = lastVisualLeftEdge
                                    dragRightEdgeValue = lastVisualRightEdge
                                    isDragging = true
                                    if (!reducedMotion) {
                                        pressJob[0]?.cancel()
                                        pressJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            pressScale.animateTo(1.035f, springSpecs.pressSpring)
                                        }
                                    }
                                    change.consume()
                                }
                            }
                            if (dragging) {
                                change.consume()
                                val dt = (change.uptimeMillis - lastMoveTime).coerceAtLeast(1L)
                                val rawVelocity = ((change.position.x - lastMoveX) * 1000f / dt) /
                                    slotWidthPx * rtlSign
                                dragVelocitySlots += (rawVelocity - dragVelocitySlots) * 0.35f
                                lastMoveX = change.position.x
                                lastMoveTime = change.uptimeMillis

                                val deltaSlots = (change.position.x - dragStartX) / slotWidthPx * rtlSign
                                val rawProgress = dragStartProgress + deltaSlots
                                val maxIndexFloat = maxIndex.toFloat()
                                val clamped = rawProgress.coerceIn(0f, maxIndexFloat)
                                val visualProgress = when {
                                    rawProgress < 0f -> -(maxOverscrollSlots * tanh(-rawProgress / maxOverscrollSlots))
                                    rawProgress > maxIndexFloat -> maxIndexFloat +
                                        maxOverscrollSlots * tanh((rawProgress - maxIndexFloat) / maxOverscrollSlots)
                                    else -> rawProgress
                                }
                                lastVisualProgress = visualProgress

                                val overscrollOffset = visualProgress - clamped
                                val velocityStretch = (abs(dragVelocitySlots) * 0.025f).coerceIn(0f, 0.12f)
                                val overscrollStretch = (abs(overscrollOffset) / maxOverscrollSlots * 0.06f)
                                    .coerceIn(0f, 0.06f)
                                val leftStretch = velocityStretch * 0.5f +
                                    if (overscrollOffset < 0f) overscrollStretch else 0f
                                val rightStretch = velocityStretch * 0.5f +
                                    if (overscrollOffset > 0f) overscrollStretch else 0f
                                // 拖拽期直接写绘制状态，彻底消除每帧 Coroutine 调度开销
                                lastVisualLeftEdge = visualProgress - 0.5f - leftStretch
                                lastVisualRightEdge = visualProgress + 0.5f + rightStretch
                                dragProgressValue = visualProgress
                                dragLeftEdgeValue = lastVisualLeftEdge
                                dragRightEdgeValue = lastVisualRightEdge

                                val previewIndex = visualProgress.roundToInt().coerceIn(0, maxIndex)
                                if (previewIndex != lastPreviewIndex) {
                                    lastPreviewIndex = previewIndex
                                    latestHaptics.segmentTick()
                                }
                            }
                        }
                    } finally {
                        if (dragging) {
                            // 同步落盘到动画源后再退出拖拽态，避免松手首帧回跳
                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                indicatorProgress.snapTo(lastVisualProgress)
                                leftEdge.snapTo(lastVisualLeftEdge)
                                rightEdge.snapTo(lastVisualRightEdge)
                            }
                            isDragging = false
                            val vxPx = runCatching { velocityTracker.calculateVelocity().x }.getOrDefault(0f)
                            val normalizedVelocity = (vxPx / slotWidthPx * rtlSign).coerceIn(-14f, 14f)
                            val targetIndex = if (completedCleanly) {
                                val projected = lastVisualProgress + normalizedVelocity * 0.16f
                                projected.roundToInt().coerceIn(0, maxIndex)
                            } else {
                                latestSelectedIndex.coerceIn(0, maxIndex)
                            }
                            if (completedCleanly && targetIndex != lastPreviewIndex) {
                                latestHaptics.segmentTick()
                            }
                            settleSelection(
                                targetIndex = targetIndex,
                                initialVelocitySlots = if (completedCleanly) normalizedVelocity else 0f,
                                directionHint = if (completedCleanly) normalizedVelocity else 0f,
                            )
                            if (completedCleanly && targetIndex != latestSelectedIndex) {
                                latestOnSelect(targetIndex)
                            }
                        } else if (completedCleanly && !cancelledByScroll) {
                            val contentX = down.position.x - trackPadPx
                            val visualIndex = floor(contentX / slotWidthPx).toInt().coerceIn(0, count - 1)
                            val logicalIndex = if (isRtl) count - 1 - visualIndex else visualIndex
                            if (logicalIndex != latestSelectedIndex) {
                                latestHaptics.segmentTick()
                                settleSelection(
                                    targetIndex = logicalIndex,
                                    initialVelocitySlots = 0f,
                                    directionHint = if (logicalIndex > latestSelectedIndex) 1f else -1f,
                                )
                                latestOnSelect(logicalIndex)
                            }
                        }
                        if (!reducedMotion) {
                            pressJob[0]?.cancel()
                            pressJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                pressScale.animateTo(1f, springSpecs.pressSpring)
                            }
                        } else {
                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                pressScale.snapTo(1f)
                            }
                        }
                        gestureState.isGestureActive = false
                    }
                }
            },
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }
        val trackPadPx = with(density) { 3.5.dp.toPx() }
        val contentWidthPx = (totalWidthPx - trackPadPx * 2f).coerceAtLeast(1f)
        val slotWidthPx = contentWidthPx / count
        val labelPadPx = with(density) { if (count >= 5) 2.dp.toPx() else 8.dp.toPx() }
        val maxLabelWidth = (slotWidthPx - labelPadPx * 2f).toInt().coerceAtLeast(1)
        val labelLayouts = remember(
            options,
            maxLabelWidth,
            layoutDirection,
            mediumStyle,
            semiboldStyle,
            textMeasurer,
        ) {
            options.map { label ->
                val medium = textMeasurer.measure(
                    text = label,
                    style = mediumStyle,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    maxLines = 1,
                    constraints = Constraints(maxWidth = maxLabelWidth),
                    layoutDirection = layoutDirection,
                )
                val semibold = textMeasurer.measure(
                    text = label,
                    style = semiboldStyle,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    maxLines = 1,
                    constraints = Constraints(maxWidth = maxLabelWidth),
                    layoutDirection = layoutDirection,
                )
                SegmentedTextLayouts(medium, semibold)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val alpha = highlightAlphaState.value
                    val trackPad = 3.5.dp.toPx()
                    val contentW = (size.width - trackPad * 2f).coerceAtLeast(1f)
                    val contentH = (size.height - trackPad * 2f).coerceAtLeast(1f)
                    val slotW = contentW / count
                    val progress = if (isDragging) dragProgressValue else indicatorProgress.value
                    val leftEdgeVisual = if (isDragging) dragLeftEdgeValue else leftEdge.value
                    val rightEdgeVisual = if (isDragging) dragRightEdgeValue else rightEdge.value

                    if (alpha > 0.005f && count > 0) {
                        val widthSlots = (rightEdgeVisual - leftEdgeVisual).coerceIn(0.86f, 1.16f)
                        val stretchExtra = (widthSlots - 1f).coerceAtLeast(0f)
                        val press = if (reducedMotion) 1f else pressScale.value.coerceIn(0.90f, 1.04f)
                        val maxCenterIndex = (count - 1).toFloat()
                        val visualProgress = if (isRtl) maxCenterIndex - progress else progress
                        val thumbBounds = computeSegmentedThumbBounds(
                            totalWidthPx = size.width,
                            totalHeightPx = size.height,
                            trackPadPx = trackPad,
                            count = count,
                            visualProgress = visualProgress,
                            widthSlots = widthSlots,
                            pressScale = press,
                            reducedMotion = reducedMotion,
                        )
                        val thumbLeft = thumbBounds.leftPx
                        val thumbTop = thumbBounds.topPx
                        val thumbW = thumbBounds.widthPx
                        val thumbH = thumbBounds.heightPx
                        val radius = thumbH / 2f
                        val lift = (
                            (press - 1f).coerceAtLeast(0f) * 0.7f + stretchExtra * 0.25f
                            ).coerceIn(0f, 0.35f)
                        val shadowOffsetY = (1.2.dp + 0.9.dp * lift).toPx()
                            .coerceAtMost((size.height - thumbBounds.bottomPx).coerceAtLeast(0f))

                        // 统一 Specular Glass 单层克制悬浮微影（告别双层手绘假影，并钳制在轨道底缘内）
                        drawRoundRect(
                            color = if (colors.isDark) {
                                Color.Black.copy(alpha = (if (glassButtonsEnabled) 0.22f else 0.18f + lift * 0.10f) * alpha)
                            } else {
                                colors.shadowTint.copy(alpha = (if (glassButtonsEnabled) 0.065f else 0.05f + lift * 0.045f) * alpha)
                            },
                            topLeft = Offset(thumbLeft, thumbTop + shadowOffsetY),
                            size = Size(thumbW, thumbH),
                            cornerRadius = CornerRadius(radius, radius),
                        )
                        drawRoundRect(
                            brush = thumbBrush,
                            alpha = alpha,
                            topLeft = Offset(thumbLeft, thumbTop),
                            size = Size(thumbW, thumbH),
                            cornerRadius = CornerRadius(radius, radius),
                        )
                        if (glassButtonsEnabled) {
                            val strokePx = 0.75.dp.toPx()
                            val halfStroke = strokePx / 2f
                            drawRoundRect(
                                brush = thumbBorderBrush,
                                alpha = alpha,
                                topLeft = Offset(thumbLeft + halfStroke, thumbTop + halfStroke),
                                size = Size(
                                    (thumbW - strokePx).coerceAtLeast(0f),
                                    (thumbH - strokePx).coerceAtLeast(0f),
                                ),
                                cornerRadius = CornerRadius(
                                    (radius - halfStroke).coerceAtLeast(0f),
                                    (radius - halfStroke).coerceAtLeast(0f),
                                ),
                                style = Stroke(width = strokePx),
                            )
                        }
                    }

                    // 文字高光与滑块实时同步：按重合度连续混色并交叉过渡字重
                    val textProgress = progress.coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                    for (index in 0 until count) {
                        val layouts = labelLayouts[index]
                        val fraction = (1f - abs(textProgress - index)).coerceIn(0f, 1f)
                        val visualSlot = if (isRtl) count - 1 - index else index
                        val slotLeft = trackPad + visualSlot * slotW
                        val medium = layouts.medium
                        val semibold = layouts.semibold
                        if (fraction <= 0.001f) {
                            drawText(
                                textLayoutResult = medium,
                                color = unselectedFg,
                                topLeft = Offset(
                                    slotLeft + (slotW - medium.size.width) / 2f,
                                    trackPad + (contentH - medium.size.height) / 2f,
                                ),
                            )
                        } else if (fraction >= 0.999f) {
                            drawText(
                                textLayoutResult = semibold,
                                color = selectedFg,
                                topLeft = Offset(
                                    slotLeft + (slotW - semibold.size.width) / 2f,
                                    trackPad + (contentH - semibold.size.height) / 2f,
                                ),
                            )
                        } else {
                            drawText(
                                textLayoutResult = medium,
                                color = unselectedFg,
                                topLeft = Offset(
                                    slotLeft + (slotW - medium.size.width) / 2f,
                                    trackPad + (contentH - medium.size.height) / 2f,
                                ),
                            )
                            drawText(
                                textLayoutResult = semibold,
                                color = selectedFg.copy(alpha = fraction),
                                topLeft = Offset(
                                    slotLeft + (slotW - semibold.size.width) / 2f,
                                    trackPad + (contentH - semibold.size.height) / 2f,
                                ),
                            )
                        }
                    }
                },
        ) {}
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            role = Role.RadioButton
                            selected = index == selectedIndex
                            contentDescription = label
                            onClick(label = label) {
                                if (index != latestSelectedIndex) {
                                    latestHaptics.segmentTick()
                                    latestOnSelect(index)
                                }
                                true
                            }
                        },
                )
            }
        }
    }
}

