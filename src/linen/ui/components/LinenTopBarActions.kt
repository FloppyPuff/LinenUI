package linen.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import linen.ui.motion.rememberEffectiveMotionSpeed
import kotlinx.coroutines.Job
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.theme.LinenMotion
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenStrings
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import linen.ui.components.LinenLineIcons

/**
 * 顶栏多按钮聚合胶囊条目：供 [LinenTopBarActionCluster] 的单手势三槽位精准命中使用。
 */
data class LinenTopBarClusterAction(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
)

/**
 * 顶栏多按钮聚合胶囊（整颗胶囊一个物理整体跟手位移/拉伸）：
 * - 外层静态布局容器承载 motionAnchor（保持容器转场起飞源坐标稳定）；
 * - 单个 [JellyTouchState]（TopBarCapsule）驱动表面层 `jellySurfaceTransform` 与内容层 `jellyContentTransform`；
 * - 单手势 Main pass 命中三个 38dp 槽位，整颗胶囊统一位移/回弹，槽位仅保留独立圆形按压高亮、触感与语义；
 * - 全部按压高亮透明度只在 `drawBehind` 读取，零逐帧重组。
 */
@Composable
fun LinenTopBarActionCluster(
    actions: List<LinenTopBarClusterAction>,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return

    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = rememberReducedMotion()
    val spec = JellyTouchSpec.TopBarCapsule
    val shape = CircleShape
    val state = rememberJellyTouchState()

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

    val slotSize = 38.dp
    val hPad = 4.dp
    val vPad = 2.dp
    val slotGap = 2.dp
    val clusterHeight = slotSize + vPad * 2
    val maxOffsetPx = with(density) { spec.maxOffset.toPx() }
    val dampingPx = with(density) { spec.dampingFactor.toPx() }
    val slotSizePx = with(density) { slotSize.toPx() }
    val hPadPx = with(density) { hPad.toPx() }
    val gapPx = with(density) { slotGap.toPx() }
    val horizontalTolerancePx = with(density) { 12.dp.toPx() }
    val verticalTolerancePx = with(density) { 24.dp.toPx() }
    val actionCount = actions.size
    val latestActions by rememberUpdatedState(actions)
    val latestHaptics by rememberUpdatedState(haptics)

    val pressedIndexState = remember { mutableIntStateOf(-1) }
    val highlightAlpha = remember { Animatable(0f) }
    val highlightJob = remember { arrayOfNulls<Job>(1) }

    Box(
        modifier = modifier
            .height(clusterHeight)
            .zIndex(if (state.isElevated) 16f else 0f)
            .pointerInput(
                actionCount,
                spec,
                motionOff,
                pressSpring,
                reboundSpring,
                offsetReboundSpring,
                maxOffsetPx,
                dampingPx,
                slotSizePx,
                hPadPx,
                gapPx,
                horizontalTolerancePx,
                verticalTolerancePx,
                isRtl,
            ) {
                val touchSlop = viewConfiguration.touchSlop
                var gestureGen = 0

                fun cancelHighlight() {
                    highlightJob[0]?.cancel()
                    highlightJob[0] = null
                }

                fun animateHighlightTo(target: Float) {
                    cancelHighlight()
                    highlightJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        if (motionOff) {
                            highlightAlpha.snapTo(target)
                        } else {
                            highlightAlpha.animateTo(
                                targetValue = target,
                                animationSpec = tween(
                                    durationMillis = if (target > 0.5f) 60 else 110,
                                ),
                            )
                        }
                    }
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val count = latestActions.size
                    if (count == 0) return@awaitEachGesture
                    var downSlot = 0
                    var bestDist = Float.MAX_VALUE
                    for (i in 0 until count) {
                        val visualSlot = if (isRtl) (count - 1 - i) else i
                        val center = hPadPx + slotSizePx / 2f + visualSlot * (slotSizePx + gapPx)
                        val dist = abs(down.position.x - center)
                        if (dist < bestDist) {
                            bestDist = dist
                            downSlot = i
                        }
                    }
                    gestureGen++
                    val gen = gestureGen
                    pressedIndexState.intValue = downSlot
                    cancelHighlight()
                    highlightJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        if (motionOff) {
                            highlightAlpha.snapTo(1f)
                        } else {
                            highlightAlpha.snapTo(0f)
                            highlightAlpha.animateTo(1f, tween(durationMillis = 60))
                        }
                    }
                    val visualDownSlot = if (isRtl) (count - 1 - downSlot) else downSlot
                    val slotCenterX = hPadPx + slotSizePx / 2f + visualDownSlot * (slotSizePx + gapPx)
                    val clusterCenterY = size.height / 2f
                    var withinPressedSlot = true

                    fun isWithinSlot(pos: Offset): Boolean =
                        abs(pos.x - slotCenterX) <= slotSizePx / 2f + horizontalTolerancePx &&
                            abs(pos.y - clusterCenterY) <= verticalTolerancePx

                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    var hasDragged = false
                    var dragMoveSamples = 0
                    var lastRawDx = 0f
                    var lastRawDy = 0f

                    state.onPressStart(scope, motionOff, pressSpring)
                    latestHaptics.tick()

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
                                if (!cancelledByGesture && isWithinSlot(change.position)) {
                                    latestActions.getOrNull(downSlot)?.let { action ->
                                        latestHaptics.click()
                                        action.onClick()
                                    }
                                }
                                break
                            }
                            if (!change.pressed) break

                            val rawDx = change.position.x - down.position.x
                            val rawDy = change.position.y - down.position.y
                            lastRawDx = rawDx
                            lastRawDy = rawDy
                            val dragDist = hypot(rawDx.toDouble(), rawDy.toDouble())
                            if (dragDist > touchSlop * 0.25f) {
                                hasDragged = true
                                dragMoveSamples++
                            }
                            val nowWithin = isWithinSlot(change.position)
                            if (nowWithin != withinPressedSlot) {
                                withinPressedSlot = nowWithin
                                animateHighlightTo(if (nowWithin) 1f else 0f)
                            }
                            if (dragDist > touchSlop * 0.4f) {
                                change.consume()
                            }
                            val dx = JellyPhysics.rubberBand(rawDx, maxOffsetPx, dampingPx)
                            val dy = JellyPhysics.rubberBand(rawDy, maxOffsetPx, dampingPx)
                            state.onDragSnap(dx, dy, motionOff)
                        }
                    } finally {
                        val releaseVelocity: Offset
                        if (!motionOff && hasDragged && dragMoveSamples >= 2 && !cancelledByGesture) {
                            val rawVelocity = velocityTracker.calculateVelocity()
                            val maxOffsetForVel = maxOffsetPx.coerceAtLeast(1f)
                            val maxClampedPxPerSec = maxOffsetForVel * 12f
                            val releaseVx = if (rawVelocity.x.isFinite()) {
                                (rawVelocity.x * JellyPhysics.rubberBandDerivative(
                                    lastRawDx,
                                    maxOffsetForVel,
                                    dampingPx,
                                )).coerceIn(-maxClampedPxPerSec, maxClampedPxPerSec)
                            } else {
                                0f
                            }
                            val releaseVy = if (rawVelocity.y.isFinite()) {
                                (rawVelocity.y * JellyPhysics.rubberBandDerivative(
                                    lastRawDy,
                                    maxOffsetForVel,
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
                        if (cancelledByGesture) {
                            cancelHighlight()
                            pressedIndexState.intValue = -1
                            highlightJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                highlightAlpha.snapTo(0f)
                            }
                        } else {
                            cancelHighlight()
                            highlightJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                if (motionOff) {
                                    highlightAlpha.snapTo(0f)
                                } else {
                                    highlightAlpha.animateTo(0f, tween(durationMillis = 110))
                                }
                                if (gestureGen == gen && pressedIndexState.intValue == downSlot) {
                                    pressedIndexState.intValue = -1
                                }
                            }
                        }
                    }
                }
            },
    ) {
        val useGlassCluster = LocalGlassBackdrop.current != null &&
            LocalGlassBlurEnabled.current &&
            LocalGlassButtonsEnabled.current &&
            !motionOff &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        Box(
            modifier = Modifier
                .matchParentSize()
                .jellySurfaceTransform(
                    state = state,
                    spec = spec,
                    shape = shape,
                    luminousOverlayColor = Color.Transparent,
                    luminousRimColor = Color.Transparent,
                )
                .then(
                    if (useGlassCluster) {
                        Modifier.linenGlassSurface(
                            shape = CircleShape,
                            preset = LinenGlassPreset.PEBBLE_BUTTON,
                            elevation = 8.dp,
                        )
                    } else {
                        Modifier.linenPebbleSurface(CircleShape, LinenPebbleTone.SECONDARY)
                    },
                ),
        )
        Row(
            modifier = Modifier
                .jellyContentTransform(state, spec)
                .padding(horizontal = hPad, vertical = vPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(slotGap),
        ) {
            actions.forEachIndexed { index, action ->
                Box(
                    modifier = Modifier
                        .size(slotSize)
                        .semantics {
                            role = Role.Button
                            contentDescription = action.contentDescription
                            onClick(label = action.contentDescription) {
                                latestHaptics.click()
                                action.onClick()
                                true
                            }
                        }
                        .drawBehind {
                            if (pressedIndexState.intValue == index) {
                                val alpha = highlightAlpha.value.coerceIn(0f, 1f)
                                if (alpha > 0.001f) {
                                    drawCircle(
                                        color = colors.bgPressed.copy(alpha = 0.7f * alpha),
                                        radius = size.minDimension / 2f,
                                    )
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * 顶栏正圆形图标按钮：
 * - 默认统一 `42dp × 42dp` 正圆（与右侧 `42dp` 文字胶囊严格同高同基线），聚合胶囊子按钮可覆写 `38dp`；
 * - 浅色模式采用无框纯白悬浮岛 + 柔和冷调投影，深色模式采用无硬框冷灰浮岛；
 * - `surfaceVisible = false` 供聚合胶囊内的子按钮复用点击与按压，但不再画第二层圆底。
 */
@Composable
fun LinenTopBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isAccent: Boolean = false,
    surfaceVisible: Boolean = true,
    buttonSize: androidx.compose.ui.unit.Dp = 42.dp,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
) {
    val colors = LocalLinenColors.current
    val shape = CircleShape
    val fg = when {
        isAccent -> colors.cobalt
        else -> colors.ink
    }

    val useGlassButton = surfaceVisible &&
        LocalGlassBackdrop.current != null &&
        LocalGlassBlurEnabled.current &&
        LocalGlassButtonsEnabled.current &&
        !rememberReducedMotion() &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val surfaceModifier = when {
        useGlassButton -> Modifier.linenGlassSurface(
            shape = shape,
            preset = LinenGlassPreset.PEBBLE_BUTTON,
            elevation = 8.dp,
            tintColor = if (isAccent) colors.cardActionAccentBg else null,
        )
        surfaceVisible -> Modifier.linenPebbleSurface(
            shape = shape,
            tone = if (isAccent) LinenPebbleTone.ACCENT else LinenPebbleTone.SECONDARY,
        )
        else -> Modifier
    }

    JellyInteractive(
        spec = JellyTouchSpec.Circular,
        shape = shape,
        luminousOverlayColor = if (isAccent) colors.cobalt.copy(alpha = 0.08f) else colors.bgPressed.copy(alpha = 0.7f),
        luminousRimColor = if (isAccent) colors.cobaltRest else Color.Transparent,
        onClick = onClick,
        modifier = modifier.size(buttonSize),
        surfaceModifier = surfaceModifier,
        hapticOnPress = false,
        hapticOnClick = true,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun LinenBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LinenTopBarIconButton(
        icon = LinenLineIcons.ArrowBack,
        contentDescription = LocalLinenStrings.current.back,
        onClick = onClick,
        modifier = modifier,
    )
}
