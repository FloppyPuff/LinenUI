package linen.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import linen.ui.theme.LinenMotion
import linen.ui.theme.LinenColorScheme
import linen.ui.theme.LocalColorScheme
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 单色彩带撒花叠加层（适用于 PDF 课表导入成功、JSON 备份恢复成功、首次添加小组件等庆祝反馈）。
 *
 * 性能与无障碍特性：
 * - 配色仅取品牌钴蓝两阶（cobalt / cobaltSoft），保持克制质感；
 * - 动画进度仅在 Canvas 绘制阶段读取，零重组开销；
 * - 静止时不挂载 Canvas 节点；系统开启减弱动态效果时直接跳过。
 *
 * @param trigger 每次自增即播放一次；初始值 0 不渲染。
 */
@Composable
fun ConfettiBurstOverlay(
    trigger: Int,
    modifier: Modifier = Modifier,
) {
    if (trigger <= 0) return

    val colors = LocalLinenColors.current
    val isChristmas = LocalColorScheme.current == LinenColorScheme.CHRISTMAS
    val reducedMotion = rememberReducedMotion()
    val progress = remember { Animatable(0f) }
    var active by remember { mutableStateOf(false) }

    val pieces = remember { buildConfettiPieces() }

    LaunchedEffect(trigger) {
        if (reducedMotion) return@LaunchedEffect
        active = true
        progress.snapTo(0f)
        try {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = LinenMotion.CONFETTI_MS,
                    easing = LinearEasing,
                ),
            )
        } finally {
            active = false
        }
    }

    if (!active) return

    val cobalt = colors.cobalt
    val cobaltSoft = colors.cobaltSoft
    val christmasPalette = remember(colors.isDark) {
        if (colors.isDark) {
            listOf(Color(0xFFEA7180), Color(0xFF52B788), Color(0xFFE6B86A), Color(0xFFF6F2EC))
        } else {
            listOf(Color(0xFFC03A4B), Color(0xFF2A6F55), Color(0xFFC48F36), Color(0xFFE598A3))
        }
    }

    Canvas(modifier = modifier) {
        val p = progress.value
        val w = size.width
        val h = size.height
        val originX = w * 0.5f
        val originY = h * 0.42f
        val gravity = h * 1.90f

        pieces.forEachIndexed { idx, piece ->
            val local = ((p - piece.delay) / (1f - piece.delay)).coerceIn(0f, 1f)
            if (local <= 0f) return@forEachIndexed

            val spread = 1f - (1f - local) * (1f - local)
            val x = originX + piece.dx * w * spread
            val y = originY + piece.vy * h * local + 0.5f * gravity * local * local

            val alpha = when {
                local < 0.10f -> local / 0.10f
                local > 0.72f -> ((1f - local) / 0.28f).coerceIn(0f, 1f)
                else -> 1f
            }
            if (alpha <= 0.01f) return@forEachIndexed

            val pieceW = piece.widthDp.dp.toPx()
            val pieceH = piece.heightDp.dp.toPx()
            val pieceColor = if (isChristmas) {
                christmasPalette[idx % christmasPalette.size]
            } else if (piece.soft) {
                cobaltSoft
            } else {
                cobalt
            }
            rotate(degrees = piece.spin * local * 360f, pivot = Offset(x, y)) {
                if (isChristmas && idx % 4 == 3) {
                    val r = (pieceH * 0.55f).coerceAtLeast(3.dp.toPx())
                    val stroke = 1.25.dp.toPx()
                    for (spoke in 0 until 3) {
                        val angle = spoke * 60.0 * PI / 180.0
                        val dx = (cos(angle) * r).toFloat()
                        val dy = (sin(angle) * r).toFloat()
                        drawLine(
                            color = pieceColor.copy(alpha = alpha),
                            start = Offset(x - dx, y - dy),
                            end = Offset(x + dx, y + dy),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                    }
                } else {
                    drawRoundRect(
                        color = pieceColor,
                        topLeft = Offset(x - pieceW / 2f, y - pieceH / 2f),
                        size = Size(pieceW, pieceH),
                        cornerRadius = CornerRadius(pieceW * 0.35f),
                        alpha = alpha,
                    )
                }
            }
        }
    }
}

private class ConfettiPiece(
    val dx: Float,
    val vy: Float,
    val spin: Float,
    val widthDp: Float,
    val heightDp: Float,
    val soft: Boolean,
    val delay: Float,
)

private fun buildConfettiPieces(): List<ConfettiPiece> {
    val random = Random(0x1C0BA17)
    return List(64) {
        val angleDeg = random.nextFloat() * 156f - 168f
        val angleRad = Math.toRadians(angleDeg.toDouble())
        val speed = 0.55f + random.nextFloat() * 0.90f
        ConfettiPiece(
            dx = (cos(angleRad) * speed * 0.50f).toFloat(),
            vy = (sin(angleRad) * speed * 0.62f).toFloat(),
            spin = if (random.nextBoolean()) 1f + random.nextFloat() else -(1f + random.nextFloat()),
            widthDp = 3.0f + random.nextFloat() * 2.4f,
            heightDp = 4.2f + random.nextFloat() * 4.8f,
            soft = random.nextFloat() < 0.30f,
            delay = random.nextFloat() * 0.10f,
        )
    }
}
