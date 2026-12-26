package linen.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import linen.ui.theme.LinenMotion
import linen.ui.theme.LocalReducedMotion

/**
 * 源控件按压蓄力微缩 + 轻度 3D 压感倾斜（现代 `ModifierNodeElement`，零 `composed {}` 子组合）：
 * - 空闲/滚动期间零 `Animatable` 分配、按压与松手全程零重组；
 * - 按下走 [LinenMotion.interactivePressDown]（高刚度且慢速档钳制 <= 1.06x 防发粘），
 *   松手走 [LinenMotion.interactiveRelease]（完整跟随三档速度倍率）；
 * - 按压期间按手指相对控件中心归一化 `nx, ny ∈ [-1, 1]` 驱动 `rotationY = nx * maxTiltDeg`、
 *   `rotationX = -ny * maxTiltDeg`，弹簧回正；`enableTouchTilt = false` 可关闭；
 * - [PointerEventPass.Final] 检测到 MOVE 已被消费（滚动/翻页接管）时立即发出
 *   [PressInteraction.Cancel] 并解除缩放与倾斜；
 * - 仅在绘制层施加变换，不参与 layout / `motionAnchor` 的 Rect 采样；
 * - 系统移除动画直通 `1f / 0f`。
 *
 * 挂载顺序必须为 `Modifier.motionAnchor(...).motionPressScale()`。
 */
fun Modifier.motionPressScale(
    pressedScale: Float = 0.965f,
    interactionSource: InteractionSource? = null,
    suppressPressed: Boolean = false,
    enableTouchTilt: Boolean = true,
): Modifier = this then MotionPressScaleElement(
    pressedScale = pressedScale,
    interactionSource = interactionSource,
    suppressPressed = suppressPressed,
    enableTouchTilt = enableTouchTilt,
)

private data class MotionPressScaleElement(
    val pressedScale: Float,
    val interactionSource: InteractionSource?,
    val suppressPressed: Boolean,
    val enableTouchTilt: Boolean,
) : ModifierNodeElement<MotionPressScaleNode>() {
    override fun create(): MotionPressScaleNode = MotionPressScaleNode(
        pressedScale = pressedScale,
        externalInteractionSource = interactionSource,
        suppressPressed = suppressPressed,
        enableTouchTilt = enableTouchTilt,
    )

    override fun update(node: MotionPressScaleNode) {
        node.updateParams(
            pressedScale = pressedScale,
            externalInteractionSource = interactionSource,
            suppressPressed = suppressPressed,
            enableTouchTilt = enableTouchTilt,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "motionPressScale"
        properties["pressedScale"] = pressedScale
        properties["suppressPressed"] = suppressPressed
        properties["enableTouchTilt"] = enableTouchTilt
    }
}

private class MotionPressScaleNode(
    private var pressedScale: Float,
    private var externalInteractionSource: InteractionSource?,
    private var suppressPressed: Boolean,
    private var enableTouchTilt: Boolean,
) : Modifier.Node(), LayoutModifierNode, PointerInputModifierNode, CompositionLocalConsumerModifierNode {

    private var internalSource: MutableInteractionSource? = null
    private var activePress: PressInteraction.Press? = null
    private var collectJob: Job? = null
    private var animateJob: Job? = null
    private var scaleAnim: Animatable<Float, AnimationVector1D>? = null
    private var tiltAnim: Animatable<Float, AnimationVector1D>? = null

    private var isPressed = false
    private var currentScale by mutableFloatStateOf(1f)
    private var currentTilt by mutableFloatStateOf(0f)
    private var tiltNx by mutableFloatStateOf(0f)
    private var tiltNy by mutableFloatStateOf(0f)
    private var lastSize = IntSize.Zero

    private val layerBlock: GraphicsLayerScope.() -> Unit = {
        val capturing = currentValueOf(LocalMotionAnchorRegistry)?.isCapturingSource == true
        val reduced = currentValueOf(LocalReducedMotion)
        if (capturing || reduced) {
            scaleX = 1f
            scaleY = 1f
            rotationX = 0f
            rotationY = 0f
        } else {
            val s = currentScale
            scaleX = s
            scaleY = s
            if (enableTouchTilt) {
                val aspectFactor = (size.width / size.height.coerceAtLeast(1f)).coerceIn(0.5f, 1f)
                val tiltAmount = currentTilt * 2.2f * aspectFactor
                rotationY = tiltNx * tiltAmount
                rotationX = -tiltNy * tiltAmount
                cameraDistance = 14f * currentValueOf(LocalDensity).density
            } else {
                rotationX = 0f
                rotationY = 0f
            }
        }
    }

    private fun activeSource(): InteractionSource {
        externalInteractionSource?.let { return it }
        return internalSource ?: MutableInteractionSource().also { internalSource = it }
    }

    override fun onAttach() {
        restartCollection()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
        animateJob?.cancel()
        animateJob = null
        isPressed = false
    }

    fun updateParams(
        pressedScale: Float,
        externalInteractionSource: InteractionSource?,
        suppressPressed: Boolean,
        enableTouchTilt: Boolean,
    ) {
        val sourceChanged = this.externalInteractionSource !== externalInteractionSource
        val suppressChanged = this.suppressPressed != suppressPressed
        this.pressedScale = pressedScale
        this.externalInteractionSource = externalInteractionSource
        this.suppressPressed = suppressPressed
        this.enableTouchTilt = enableTouchTilt

        if (sourceChanged && isAttached) {
            isPressed = false
            restartCollection()
        }
        if ((suppressChanged || !enableTouchTilt) && isAttached) {
            driveAnimation(useRebound = suppressChanged && suppressPressed)
        }
    }

    private fun restartCollection() {
        collectJob?.cancel()
        val src = activeSource()
        collectJob = coroutineScope.launch {
            var count = 0
            src.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> count++
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        count = (count - 1).coerceAtLeast(0)
                    }
                }
                val nextPressed = count > 0
                if (nextPressed != isPressed) {
                    isPressed = nextPressed
                    driveAnimation(useRebound = false)
                }
            }
        }
    }

    private fun driveAnimation(useRebound: Boolean) {
        if (currentValueOf(LocalReducedMotion)) {
            animateJob?.cancel()
            currentScale = 1f
            currentTilt = 0f
            scaleAnim?.let { anim -> coroutineScope.launch { anim.snapTo(1f) } }
            tiltAnim?.let { anim -> coroutineScope.launch { anim.snapTo(0f) } }
            return
        }
        val effectivePressed = isPressed && !suppressPressed
        val speed = currentValueOf(LocalMotionSpeedPreset)
        val targetScale = if (effectivePressed) pressedScale else 1f
        val targetTilt = if (effectivePressed && enableTouchTilt) 1f else 0f
        if (!effectivePressed && scaleAnim == null && tiltAnim == null && currentScale == 1f && currentTilt == 0f) {
            return
        }
        val spec = when {
            effectivePressed -> LinenMotion.interactivePressDown(speed)
            useRebound || suppressPressed -> LinenMotion.menuAnchorRebound(speed)
            else -> LinenMotion.interactiveRelease(speed)
        }
        val sAnim = scaleAnim ?: Animatable(currentScale).also { scaleAnim = it }
        val tAnim = if (enableTouchTilt || tiltAnim != null) {
            tiltAnim ?: Animatable(currentTilt).also { tiltAnim = it }
        } else {
            null
        }
        animateJob?.cancel()
        animateJob = coroutineScope.launch {
            coroutineScope {
                launch {
                    sAnim.animateTo(targetScale, spec) {
                        currentScale = value
                    }
                }
                if (tAnim != null) {
                    launch {
                        tAnim.animateTo(targetTilt, spec) {
                            currentTilt = value
                        }
                    }
                }
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        lastSize = IntSize(placeable.width, placeable.height)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0, layerBlock = layerBlock)
        }
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (externalInteractionSource != null) return
        if (pass != PointerEventPass.Final || bounds.width <= 0 || bounds.height <= 0) return
        val change = pointerEvent.changes.firstOrNull() ?: return
        val halfW = bounds.width / 2f
        val halfH = bounds.height / 2f
        if (change.pressed) {
            if (enableTouchTilt) {
                tiltNx = ((change.position.x - halfW) / halfW).coerceIn(-1f, 1f)
                tiltNy = ((change.position.y - halfH) / halfH).coerceIn(-1f, 1f)
            }
            if (activePress == null && !change.isConsumed && !change.previousPressed) {
                val press = PressInteraction.Press(change.position)
                activePress = press
                val mutable = internalSource ?: MutableInteractionSource().also { internalSource = it }
                mutable.tryEmit(press)
            } else if (activePress != null && change.previousPressed && change.isConsumed) {
                val press = activePress ?: return
                activePress = null
                internalSource?.tryEmit(PressInteraction.Cancel(press))
            }
        } else {
            val press = activePress ?: return
            activePress = null
            internalSource?.tryEmit(
                if (change.changedToUpIgnoreConsumed()) {
                    PressInteraction.Release(press)
                } else {
                    PressInteraction.Cancel(press)
                },
            )
        }
    }

    override fun onCancelPointerInput() {
        val press = activePress ?: return
        activePress = null
        internalSource?.tryEmit(PressInteraction.Cancel(press))
    }
}
