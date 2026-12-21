package linen.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import linen.ui.motion.LocalMotionSpeedPreset
import linen.ui.theme.LinenMotion
import linen.ui.theme.LocalReducedMotion

/**
 * 零空闲分配按压缩放 Indication（供高密度滚动列表、网格卡片、日历格等共用）：
 * - 静态展示与滚动期间零 `Animatable`、零 `MutableState`、零 `graphicsLayer` 离屏层；
 * - 仅在真实按压时懒初始化，自动读取 [LocalMotionSpeedPreset] 与 [LocalReducedMotion]，
 *   采用 [LinenMotion.interactivePressDown] / [LinenMotion.interactiveRelease] 非对称弹簧；
 * - 建议搭配单一单例实例传入 `Modifier.clickable(interactionSource = null, indication = ...)` 使用。
 */
data class LinenPressScaleIndication(
    private val pressedScale: Float = 0.985f,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        PressScaleIndicationNode(interactionSource, pressedScale)
}

private class PressScaleIndicationNode(
    private val interactionSource: InteractionSource,
    private val pressedScale: Float,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private var scaleAnim: Animatable<Float, AnimationVector1D>? = null
    private var animateJob: Job? = null
    private var currentScale: Float = 1f

    override fun onAttach() {
        coroutineScope.launch {
            var pressCount = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressCount++
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        pressCount = (pressCount - 1).coerceAtLeast(0)
                    }
                }
                val reducedMotion = currentValueOf(LocalReducedMotion)
                if (reducedMotion) {
                    animateJob?.cancel()
                    if (currentScale != 1f) {
                        currentScale = 1f
                        scaleAnim?.let { anim -> coroutineScope.launch { anim.snapTo(1f) } }
                        invalidateDraw()
                    }
                    return@collect
                }
                val effectiveSpeed = currentValueOf(LocalMotionSpeedPreset)
                val isPressing = pressCount > 0
                val target = if (isPressing) pressedScale else 1f
                if (target != currentScale || scaleAnim != null) {
                    val anim = scaleAnim ?: Animatable(1f).also { scaleAnim = it }
                    val spec = if (isPressing) {
                        LinenMotion.interactivePressDown(effectiveSpeed)
                    } else {
                        LinenMotion.interactiveRelease(effectiveSpeed)
                    }
                    animateJob?.cancel()
                    animateJob = coroutineScope.launch {
                        anim.animateTo(target, spec) {
                            currentScale = value
                            invalidateDraw()
                        }
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val s = currentScale
        if (s == 1f) {
            drawContent()
        } else {
            scale(s, s) {
                this@draw.drawContent()
            }
        }
    }
}
