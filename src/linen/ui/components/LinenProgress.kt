package linen.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenMotion
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion

/**
 * 纯 JVM 可测的进度条与环形加载数学计算。
 */
object LinenProgressMath {
    fun clampProgress(progress: Float): Float =
        if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f

    fun indeterminateSpan(phase: Float, segmentFraction: Float = 0.36f): Pair<Float, Float> {
        val p = phase.coerceIn(0f, 1f)
        val seg = segmentFraction.coerceIn(0.1f, 0.8f)
        val travel = 1f + seg
        val start = (p * travel - seg).coerceIn(0f, 1f)
        val end = (p * travel).coerceIn(0f, 1f)
        return start to end
    }
}

/**
 * 系统级圆角线性进度条（`LinenLinearProgress`）：
 * - 确定态支持平滑弹簧推进；传 `progress = null` 自动切为优雅不确定态流动轨道；
 * - 完整 `ProgressBarRangeInfo` 无障碍语义，遵循 `LocalReducedMotion`。
 */
@Composable
fun LinenLinearProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    trackColor: Color = Color.Unspecified,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val speed = rememberEffectiveMotionSpeed()
    val resolvedTrack = if (trackColor != Color.Unspecified) trackColor else colors.sliderTrackBg
    val activeBrush = remember(colors.sliderActiveStart, colors.sliderActiveEnd) {
        Brush.horizontalGradient(listOf(colors.sliderActiveStart, colors.sliderActiveEnd))
    }

    if (progress != null) {
        val target = LinenProgressMath.clampProgress(progress)
        val animated by animateFloatAsState(
            targetValue = target,
            animationSpec = if (reducedMotion) snap() else LinenMotion.spatialSpring(LinenMotion.Spatial.Compact, speed),
            label = "linearProgress",
        )
        Canvas(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(current = target, range = 0f..1f)
                },
        ) {
            val r = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = resolvedTrack, cornerRadius = r)
            val fillWidth = (size.width * animated).coerceIn(0f, size.width)
            if (fillWidth > 0.5f) {
                drawRoundRect(
                    brush = activeBrush,
                    size = Size(fillWidth, size.height),
                    cornerRadius = r,
                )
            }
        }
    } else {
        val phaseState = if (reducedMotion) {
            null
        } else {
            val transition = rememberInfiniteTransition(label = "linearIndeterminate")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1_250, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "indeterminatePhase",
            )
        }
        Canvas(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                },
        ) {
            val phase = phaseState?.value ?: 0.5f
            val r = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = resolvedTrack, cornerRadius = r)
            val (startF, endF) = LinenProgressMath.indeterminateSpan(phase)
            val left = size.width * startF
            val width = (size.width * (endF - startF)).coerceAtLeast(0f)
            if (width > 0.5f) {
                drawRoundRect(
                    brush = activeBrush,
                    topLeft = Offset(left, 0f),
                    size = Size(width, size.height),
                    cornerRadius = r,
                )
            }
        }
    }
}

/**
 * 系统级圆头细环加载指示器（`LinenCircularIndicator`）。
 */
@Composable
fun LinenCircularIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    strokeWidth: Dp = 2.5.dp,
    color: Color = Color.Unspecified,
    trackColor: Color = Color.Unspecified,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val resolvedColor = if (color != Color.Unspecified) color else colors.cobalt
    val resolvedTrack = if (trackColor != Color.Unspecified) trackColor else colors.sliderTrackBg

    val rotationState = if (reducedMotion) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "circularSpinner")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "spinnerRotation",
        )
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
    ) {
        val rotationDeg = rotationState?.value ?: 0f
        val strokePx = strokeWidth.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(
            (this.size.width - strokePx).coerceAtLeast(1f),
            (this.size.height - strokePx).coerceAtLeast(1f),
        )
        drawArc(
            color = resolvedTrack,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
        drawArc(
            color = resolvedColor,
            startAngle = rotationDeg - 90f,
            sweepAngle = 112f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
    }
}
