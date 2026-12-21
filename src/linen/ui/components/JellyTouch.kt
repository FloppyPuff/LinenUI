package linen.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenMotion
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 液态果冻物理交互分级参数规格。
 */
@Immutable
data class JellyTouchSpec(
    val maxOffset: Dp,
    val dampingFactor: Dp,
    val maxStretch: Float,
    val areaMode: JellyAreaMode,
    val pressSwellScale: Float,
    val hitSlopBuffer: Dp = 24.dp,
    /**
     * 为 `true` 时适配 `LazyColumn` / `verticalScroll` 滚动容器：
     * 绝不提前消费垂直滚动事件，发现父容器接管或明显纵向滑动立即平滑复位并释放手势。
     */
    val scrollSafe: Boolean = true,
) {
    companion object {
        /** 顶栏圆形按钮：沉稳重手磁吸跟手 + 轻悬浮微膨 */
        val Circular = JellyTouchSpec(
            maxOffset = 4.dp,
            dampingFactor = 84.dp,
            maxStretch = 0.030f,
            areaMode = JellyAreaMode.CIRCULAR,
            pressSwellScale = 1.025f,
            scrollSafe = false,
        )

        /** 顶栏胶囊 / TodayCornerFab / 回到本周悬浮胶囊 */
        val TopBarCapsule = JellyTouchSpec(
            maxOffset = 4.5.dp,
            dampingFactor = 95.dp,
            maxStretch = 0.024f,
            areaMode = JellyAreaMode.TEXT_CAPSULE,
            pressSwellScale = 1.02f,
            scrollSafe = false,
        )

        /** 页内宽按钮：实心块按压内收 + 滚动安全 */
        val WideButton = JellyTouchSpec(
            maxOffset = 3.dp,
            dampingFactor = 72.dp,
            maxStretch = 0.016f,
            areaMode = JellyAreaMode.TEXT_CAPSULE,
            pressSwellScale = 0.98f,
            scrollSafe = true,
        )

        /** 卡片内操作按钮：内收按压 + 滚动安全 */
        val CardAction = JellyTouchSpec(
            maxOffset = 3.5.dp,
            dampingFactor = 75.dp,
            maxStretch = 0.020f,
            areaMode = JellyAreaMode.TEXT_CAPSULE,
            pressSwellScale = 0.98f,
            scrollSafe = true,
        )
    }
}

/**
 * 零重组果冻物理状态容器：所有动效数值均保存在 [Animatable] 中，
 * 仅在绘制阶段 (`drawWithContent` / `graphicsLayer`) 读取，确保 120Hz 零重组开销。
 */
@Stable
class JellyTouchState {
    /** 拖拽期同步写入的位移状态；仅在绘制阶段读取，零重组。 */
    var offset: Offset by mutableStateOf(Offset.Zero)
        private set
    val pressProgress = Animatable(0f)

    /** 仅在释放阶段作为弹簧驱动器，动画帧写回 [offset]。 */
    private val releaseOffset = Animatable(Offset.Zero, Offset.VectorConverter)
    private var offsetAnimJob: Job? = null

    /** 仅在按下与归位时切换两次，驱动 `zIndex` 置顶避免被同级兄弟遮挡，零逐帧重组。 */
    var isElevated by mutableStateOf(false)
        private set
    private var gestureGen = 0

    internal fun onPressStart(
        scope: CoroutineScope,
        motionOff: Boolean,
        pressSpring: SpringSpec<Float>,
    ) {
        gestureGen++
        isElevated = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (motionOff) {
                pressProgress.snapTo(1f)
            } else {
                pressProgress.animateTo(1f, pressSpring)
            }
        }
    }

    /** 拖拽期直接同步赋值，不再为每个 MOVE 启动协程。 */
    internal fun onDragSnap(dx: Float, dy: Float, motionOff: Boolean) {
        if (motionOff) return
        offsetAnimJob?.cancel()
        offset = Offset(dx, dy)
    }

    internal fun onRelease(
        scope: CoroutineScope,
        motionOff: Boolean,
        reboundSpring: SpringSpec<Float>,
        offsetReboundSpring: SpringSpec<Offset>,
        initialVelocity: Offset = Offset.Zero,
    ) {
        val safeVx = if (initialVelocity.x.isFinite()) initialVelocity.x else 0f
        val safeVy = if (initialVelocity.y.isFinite()) initialVelocity.y else 0f
        val safeVelocity = Offset(safeVx, safeVy)
        val gen = gestureGen
        offsetAnimJob?.cancel()
        val startOffset = offset
        val jOffset = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (motionOff) {
                releaseOffset.snapTo(Offset.Zero)
                offset = Offset.Zero
            } else {
                releaseOffset.snapTo(startOffset)
                releaseOffset.animateTo(
                    targetValue = Offset.Zero,
                    animationSpec = offsetReboundSpring,
                    initialVelocity = safeVelocity,
                ) {
                    offset = value
                }
            }
        }
        offsetAnimJob = jOffset
        val jPress = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (motionOff) {
                pressProgress.snapTo(0f)
            } else {
                pressProgress.animateTo(0f, reboundSpring)
            }
        }
        scope.launch {
            jOffset.join()
            jPress.join()
            if (gestureGen == gen) {
                isElevated = false
            }
        }
    }
}

@Composable
fun rememberJellyTouchState(): JellyTouchState = remember { JellyTouchState() }

/**
 * 监听按下、磁吸跟手拖拽、滚动冲突自动让位、热区外扩防误触与二阶弹簧回弹。
 */
fun Modifier.jellyTouchInput(
    state: JellyTouchState,
    spec: JellyTouchSpec,
    enabled: Boolean = true,
    hapticOnPress: Boolean = false,
    hapticOnClick: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val haptics = LocalLinenHaptics.current
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = rememberReducedMotion()
    val pressSpring = remember(effectiveSpeed) {
        LinenMotion.interactivePressDown(effectiveSpeed)
    }
    val reboundSpring = remember(effectiveSpeed) {
        LinenMotion.jellyRebound(effectiveSpeed)
    }
    val offsetReboundSpring = remember(effectiveSpeed) {
        spring<Offset>(
            dampingRatio = LinenMotion.JELLY_REBOUND_DAMPING,
            stiffness = LinenMotion.responseToStiffness(
                LinenMotion.effectiveResponse(
                    LinenMotion.JELLY_REBOUND_BASE_RESPONSE,
                    effectiveSpeed,
                ),
            ),
            visibilityThreshold = Offset(0.5f, 0.5f),
        )
    }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnClick by rememberUpdatedState(onClick)
    val currentHapticOnPress by rememberUpdatedState(hapticOnPress)
    val currentHapticOnClick by rememberUpdatedState(hapticOnClick)

    val maxOffsetPx = with(density) { spec.maxOffset.toPx() }
    val dampingPx = with(density) { spec.dampingFactor.toPx() }
    val hitSlopPx = with(density) { spec.hitSlopBuffer.toPx() }

    this
        .semantics(mergeDescendants = true) {
            role = Role.Button
            if (enabled) {
                onClick {
                    if (currentHapticOnClick) haptics.click()
                    currentOnClick()
                    true
                }
            } else {
                disabled()
            }
        }
        .pointerInput(
            enabled,
            spec,
            motionOff,
            pressSpring,
            reboundSpring,
            offsetReboundSpring,
            maxOffsetPx,
            dampingPx,
            hitSlopPx,
        ) {
            if (!enabled) return@pointerInput
            val touchSlop = viewConfiguration.touchSlop

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (spec.scrollSafe && down.isConsumed) return@awaitEachGesture

                val velocityTracker = VelocityTracker()
                velocityTracker.addPosition(down.uptimeMillis, down.position)
                var hasDragged = false
                var dragMoveSamples = 0
                var lastRawDx = 0f
                var lastRawDy = 0f

                state.onPressStart(scope, motionOff, pressSpring)
                if (currentHapticOnPress) {
                    haptics.tick()
                }

                var cancelledByGesture = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.count { it.pressed } > 1) {
                            cancelledByGesture = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        velocityTracker.addPosition(change.uptimeMillis, change.position)

                        if (change.isConsumed) {
                            cancelledByGesture = true
                            break
                        }

                        if (change.changedToUpIgnoreConsumed()) {
                            val withinHitArea = JellyPhysics.isWithinHitSlop(
                                x = change.position.x,
                                y = change.position.y,
                                width = size.width.toFloat(),
                                height = size.height.toFloat(),
                                slopPx = hitSlopPx,
                            )
                            val validClick = !cancelledByGesture &&
                                (!spec.scrollSafe || !change.isConsumed) &&
                                withinHitArea
                            if (validClick) {
                                if (!spec.scrollSafe) change.consume()
                                if (currentHapticOnClick) haptics.click()
                                currentOnClick()
                            }
                            break
                        }

                        if (!change.pressed) break

                        val rawDx = change.position.x - down.position.x
                        val rawDy = change.position.y - down.position.y
                        lastRawDx = rawDx
                        lastRawDy = rawDy
                        val dragDist = hypot(rawDx.toDouble(), rawDy.toDouble())
                        if (dragDist > touchSlop * 0.25) {
                            hasDragged = true
                            dragMoveSamples++
                        }

                        if (spec.scrollSafe) {
                            // 嵌入滚动容器时：纵向滚动或外层横向容器接管时立即让位并回弹归零
                            if (abs(rawDy) > touchSlop * 1.6f && abs(rawDy) > abs(rawDx) * 1.35f) {
                                cancelledByGesture = true
                                break
                            }
                            if (abs(rawDx) > touchSlop && abs(rawDx) > abs(rawDy) * 1.35f) {
                                cancelledByGesture = true
                                break
                            }
                            val dx = JellyPhysics.rubberBand(rawDx, maxOffsetPx, dampingPx)
                            val dy = JellyPhysics.rubberBand(rawDy, maxOffsetPx, dampingPx)
                            state.onDragSnap(dx, dy, motionOff)
                        } else {
                            if (dragDist > touchSlop * 0.4) {
                                change.consume()
                            }
                            val dx = JellyPhysics.rubberBand(rawDx, maxOffsetPx, dampingPx)
                            val dy = JellyPhysics.rubberBand(rawDy, maxOffsetPx, dampingPx)
                            state.onDragSnap(dx, dy, motionOff)
                        }
                    }
                } finally {
                    val releaseVelocity: Offset
                    if (!motionOff && hasDragged && dragMoveSamples >= 2 && !cancelledByGesture) {
                        val rawVelocity = velocityTracker.calculateVelocity()
                        val maxOffset = maxOffsetPx.coerceAtLeast(1f)
                        val maxClampedPxPerSec = maxOffset * 12f
                        val lastRawX = lastRawDx
                        val lastRawY = lastRawDy
                        val releaseVx = if (rawVelocity.x.isFinite()) {
                            (rawVelocity.x * JellyPhysics.rubberBandDerivative(
                                lastRawX,
                                maxOffset,
                                dampingPx,
                            )).coerceIn(-maxClampedPxPerSec, maxClampedPxPerSec)
                        } else {
                            0f
                        }
                        val releaseVy = if (rawVelocity.y.isFinite()) {
                            (rawVelocity.y * JellyPhysics.rubberBandDerivative(
                                lastRawY,
                                maxOffset,
                                dampingPx,
                            )).coerceIn(-maxClampedPxPerSec, maxClampedPxPerSec)
                        } else {
                            0f
                        }
                        releaseVelocity = Offset(releaseVx, releaseVy)
                    } else {
                        releaseVelocity = Offset.Zero
                    }
                    state.onRelease(
                        scope = scope,
                        motionOff = motionOff,
                        reboundSpring = reboundSpring,
                        offsetReboundSpring = offsetReboundSpring,
                        initialVelocity = releaseVelocity,
                    )
                }
            }
        }
}

/**
 * 背景绘制层变换：承接 100% 阻尼位移、360° 面积守恒果冻形变、按压微胀与光学提亮高光。
 * 所有状态均仅在 `drawWithContent` 绘制阶段消费，零 Recomposition。
 */
fun Modifier.jellySurfaceTransform(
    state: JellyTouchState,
    spec: JellyTouchSpec,
    shape: Shape,
    luminousOverlayColor: Color,
    luminousRimColor: Color = Color.Unspecified,
): Modifier = composed {
    val motionOff = rememberReducedMotion()
    val motionRegistry = linen.ui.motion.LocalMotionAnchorRegistry.current
    val density = LocalDensity.current
    val maxOffsetPx = remember(density, spec.maxOffset) { with(density) { spec.maxOffset.toPx() } }
    val rimStroke = remember(density) { Stroke(width = with(density) { 0.75.dp.toPx() }) }
    val outlineCache = remember(shape) { JellyOutlineCache() }

    this.drawWithContent {
        // 抓拍源快照当帧输出纯净静止内容：跳过按压缩放与发光/灰层 overlay
        if (motionRegistry?.isRecordingSourceContent == true) {
            this@drawWithContent.drawContent()
            return@drawWithContent
        }
        val offset = if (motionOff) Offset.Zero else state.offset
        val dx = offset.x
        val dy = offset.y
        val press = state.pressProgress.value.coerceIn(0f, 1.4f)

        // 静息态快路径：99% 空闲帧零 JellyStretchTransform 分配、零矩阵压栈
        if (dx == 0f && dy == 0f && press <= 0.004f) {
            this@drawWithContent.drawContent()
            return@drawWithContent
        }

        val stretch = if (motionOff) {
            JellyStretchTransform(0f, 0f, 0f, 1f, 1f, 0f)
        } else {
            JellyPhysics.computeDirectionalStretch(
                dx = dx,
                dy = dy,
                maxOffsetPx = maxOffsetPx,
                maxStretch = spec.maxStretch,
                areaMode = spec.areaMode,
            )
        }
        val swell = if (motionOff) 1f else 1f + (spec.pressSwellScale - 1f) * press

        withTransform({
            translate(left = dx, top = dy)
            if (stretch.angleDegrees != 0f) {
                rotate(degrees = stretch.angleDegrees, pivot = center)
            }
            scale(
                scaleX = stretch.scaleAlong * swell,
                scaleY = stretch.scalePerp * swell,
                pivot = center,
            )
            if (stretch.angleDegrees != 0f) {
                rotate(degrees = -stretch.angleDegrees, pivot = center)
            }
        }) {
            this@drawWithContent.drawContent()

            val highlightFactor = press.coerceIn(0f, 1f)
            if (highlightFactor > 0.004f) {
                val outline = outlineCache.resolve(shape, size, layoutDirection, this)
                if (luminousOverlayColor != Color.Unspecified && luminousOverlayColor.alpha > 0f) {
                    drawOutline(
                        outline = outline,
                        color = luminousOverlayColor.copy(alpha = luminousOverlayColor.alpha * highlightFactor),
                    )
                }
                if (luminousRimColor != Color.Unspecified && luminousRimColor.alpha > 0f) {
                    drawOutline(
                        outline = outline,
                        color = luminousRimColor.copy(alpha = luminousRimColor.alpha * highlightFactor),
                        style = rimStroke,
                    )
                }
            }
        }
    }
}

/**
 * 前景内容层变换：仅跟随位移 `(dx, dy)` 与微弱等比微胀，不承接方向性拉伸压扁，
 * 保证文字与矢量图标边缘在 360° 拖拽中始终锐利不畸变。
 */
fun Modifier.jellyContentTransform(
    state: JellyTouchState,
    spec: JellyTouchSpec,
): Modifier = composed {
    val motionOff = rememberReducedMotion()
    this.graphicsLayer {
        if (motionOff) return@graphicsLayer
        val offset = state.offset
        val press = state.pressProgress.value.coerceIn(0f, 1.4f)
        val uniformScale = 1f + (spec.pressSwellScale - 1f) * 0.85f * press
        translationX = offset.x
        translationY = offset.y
        scaleX = uniformScale
        scaleY = uniformScale
    }
}

/**
 * 背景与前景解耦的通用果冻交互容器：
 * - [surfaceModifier] 绘制阴影、渐变背景与高光描边，承接 100% 360° 果冻形变与光学提亮；
 * - [content] 仅跟随平滑位移与轻微等比缩放，保证文字与图标锐利无畸变。
 */
@Composable
fun JellyInteractive(
    spec: JellyTouchSpec,
    shape: Shape,
    luminousOverlayColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    surfaceModifier: Modifier = Modifier,
    luminousRimColor: Color = Color.Unspecified,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    enabled: Boolean = true,
    hapticOnPress: Boolean = false,
    hapticOnClick: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberJellyTouchState()

    Box(
        modifier = modifier
            .zIndex(if (state.isElevated) 16f else 0f)
            .jellyTouchInput(
            state = state,
            spec = spec,
            enabled = enabled,
            hapticOnPress = hapticOnPress,
            hapticOnClick = hapticOnClick,
            onClick = onClick,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .jellySurfaceTransform(
                    state = state,
                    spec = spec,
                    shape = shape,
                    luminousOverlayColor = luminousOverlayColor,
                    luminousRimColor = luminousRimColor,
                )
                .then(surfaceModifier),
        )
        Box(
            modifier = Modifier
                .jellyContentTransform(state = state, spec = spec)
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/** 按压高光/描边轮廓轻量缓存：尺寸与形状不变时避免按压逐帧重复 `shape.createOutline`（及连续圆角 Path 重建）。 */
private class JellyOutlineCache {
    private var cachedShape: Shape? = null
    private var cachedSize: Size = Size.Zero
    private var cachedLayoutDirection: LayoutDirection = LayoutDirection.Ltr
    private var cachedOutline: Outline? = null

    fun resolve(
        shape: Shape,
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val existing = cachedOutline
        if (
            existing != null &&
            cachedShape == shape &&
            cachedSize == size &&
            cachedLayoutDirection == layoutDirection
        ) {
            return existing
        }
        val created = shape.createOutline(size, layoutDirection, density)
        cachedShape = shape
        cachedSize = size
        cachedLayoutDirection = layoutDirection
        cachedOutline = created
        return created
    }
}
