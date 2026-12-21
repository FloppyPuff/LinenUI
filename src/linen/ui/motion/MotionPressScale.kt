package linen.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import linen.ui.theme.LinenMotion
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 源控件按压蓄力微缩 + 轻度 3D 压感倾斜：
 * - 按下走 [LinenMotion.interactivePressDown]（高刚度且慢速档钳制 <= 1.06x 防发粘），
 *   松手走 [LinenMotion.interactiveRelease]（完整跟随三档速度倍率）；
 * - 按压期间按手指相对控件中心归一化 `nx, ny ∈ [-1, 1]` 驱动 `rotationY = nx * maxTiltDeg`、
 *   `rotationX = -ny * maxTiltDeg`，弹簧回正；`enableTouchTilt = false` 可关闭；
 * - [PointerEventPass.Final] 检测到 MOVE 已被消费（滚动/翻页接管）时立即发出
 *   [PressInteraction.Cancel] 并解除缩放与倾斜；
 * - 只改绘制期 graphicsLayer，不参与 layout / motionAnchor 的 Rect 采样；
 * - 系统移除动画直通 `1f / 0f`。
 *
 * 挂载顺序必须为 `Modifier.motionAnchor(...).motionPressScale()`：
 * motionAnchor 在外层，先采集未缩放的真实槽位 Rect；pressScale 在内层，仅缩放绘制内容。
 */
fun Modifier.motionPressScale(
    pressedScale: Float = 0.965f,
    interactionSource: InteractionSource? = null,
    suppressPressed: Boolean = false,
    enableTouchTilt: Boolean = true,
): Modifier = composed {
    val speed = rememberEffectiveMotionSpeed()
    if (rememberReducedMotion()) {
        return@composed this
    }

    val density = LocalDensity.current.density
    val source: InteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val registry = LocalMotionAnchorRegistry.current
    val pressDownSpring = remember(speed) { LinenMotion.interactivePressDown(speed) }
    val releaseSpring = remember(speed) { LinenMotion.interactiveRelease(speed) }
    val reboundSpring = remember(speed) { LinenMotion.menuAnchorRebound(speed) }
    val scale = remember { Animatable(1f) }
    val tilt = remember { Animatable(0f) }
    val tiltNx = remember { mutableFloatStateOf(0f) }
    val tiltNy = remember { mutableFloatStateOf(0f) }
    val isPressed by source.collectIsPressedAsState()
    val effectivePressed = isPressed && !suppressPressed

    LaunchedEffect(
        effectivePressed,
        suppressPressed,
        pressDownSpring,
        releaseSpring,
        reboundSpring,
    ) {
        val target = if (effectivePressed) pressedScale else 1f
        val tiltTarget = if (effectivePressed) 1f else 0f
        val spec = when {
            effectivePressed -> pressDownSpring
            suppressPressed -> reboundSpring
            else -> releaseSpring
        }
        coroutineScope {
            launch { scale.animateTo(targetValue = target, animationSpec = spec) }
            launch { tilt.animateTo(targetValue = tiltTarget, animationSpec = spec) }
        }
    }

    val inputModifier = if (interactionSource == null) {
        Modifier.pointerInput(source) {
            val mutableSource = source as MutableInteractionSource
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val press = PressInteraction.Press(down.position)
                mutableSource.tryEmit(press)
                val nodeW = size.width.toFloat().coerceAtLeast(1f)
                val nodeH = size.height.toFloat().coerceAtLeast(1f)
                val halfW = nodeW / 2f
                val halfH = nodeH / 2f
                tiltNx.floatValue = ((down.position.x - halfW) / halfW).coerceIn(-1f, 1f)
                tiltNy.floatValue = ((down.position.y - halfH) / halfH).coerceIn(-1f, 1f)
                var released = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUpIgnoreConsumed()) {
                            mutableSource.tryEmit(PressInteraction.Release(press))
                            released = true
                            break
                        }
                        if (!change.pressed) {
                            mutableSource.tryEmit(PressInteraction.Cancel(press))
                            released = true
                            break
                        }
                        // MOVE 已被滚动/翻页等父手势消费：立即取消按压并解除缩放与倾斜
                        if (change.previousPressed && change.isConsumed) {
                            mutableSource.tryEmit(PressInteraction.Cancel(press))
                            released = true
                            break
                        }
                        if (enableTouchTilt) {
                            tiltNx.floatValue =
                                ((change.position.x - halfW) / halfW).coerceIn(-1f, 1f)
                            tiltNy.floatValue =
                                ((change.position.y - halfH) / halfH).coerceIn(-1f, 1f)
                        }
                    }
                } finally {
                    if (!released) {
                        mutableSource.tryEmit(PressInteraction.Cancel(press))
                    }
                }
            }
        }
    } else {
        Modifier
    }

    this
        .then(inputModifier)
        .graphicsLayer {
            // 容器转场抓拍源快照的帧强制按压缩放归 1f，确保捕获未变换的静止布局内容
            val capturing = registry?.isCapturingSource == true
            val value = if (capturing) 1f else scale.value
            scaleX = value
            scaleY = value
            if (!capturing && enableTouchTilt) {
                // 窄高课块按宽高比收敛倾角，避免细长卡片产生夸张透视
                val aspectFactor = (size.width / size.height.coerceAtLeast(1f))
                    .coerceIn(0.5f, 1f)
                val tiltAmount = tilt.value * 2.2f * aspectFactor
                rotationY = tiltNx.floatValue * tiltAmount
                rotationX = -tiltNy.floatValue * tiltAmount
                cameraDistance = 14f * density
            } else {
                rotationX = 0f
                rotationY = 0f
            }
        }
}
