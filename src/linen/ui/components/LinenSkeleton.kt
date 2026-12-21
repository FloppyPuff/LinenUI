package linen.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import linen.ui.theme.ContinuousRoundedCornerShape
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion

/**
 * 120Hz 绘制期柔和微光骨架屏修饰符（`Modifier.linenShimmer`）：
 * - 在 `drawBehind` 阶段推进渐变光带，零重组零离屏层；
 * - 开启系统「移除动画」时自动退化为静止柔和底色。
 */
@Composable
fun Modifier.linenShimmer(
    shape: Shape = ContinuousRoundedCornerShape(10.dp),
): Modifier {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val baseColor = if (colors.isDark) colors.well else colors.well
    val highlightColor = if (colors.isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color.White.copy(alpha = 0.72f)
    }

    if (reducedMotion) {
        return this
            .clip(shape)
            .background(baseColor, shape)
    }

    val transition = rememberInfiniteTransition(label = "linenShimmer")
    val phase by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerPhase",
    )

    return this
        .clip(shape)
        .drawBehind {
            drawRect(color = baseColor)
            val width = size.width.coerceAtLeast(1f)
            val band = width * 0.65f
            val startX = width * phase - band
            val brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, highlightColor, Color.Transparent),
                start = Offset(startX, 0f),
                end = Offset(startX + band, size.height * 0.25f),
            )
            drawRect(brush = brush)
        }
}

@Composable
fun LinenSkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = ContinuousRoundedCornerShape(12.dp),
) {
    Box(modifier = modifier.linenShimmer(shape))
}

@Composable
fun LinenSkeletonLine(
    modifier: Modifier = Modifier,
    height: Dp = 14.dp,
) {
    Box(
        modifier = modifier
            .height(height)
            .linenShimmer(LinenCobaltRadius.PillShape),
    )
}

/**
 * 预置 Bento 风格骨架占位卡（`LinenSkeletonCard`）。
 */
@Composable
fun LinenSkeletonCard(
    modifier: Modifier = Modifier,
    showAvatar: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val shape = LinenCobaltRadius.CardShape

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card, shape)
            .border(0.75.dp, colors.hairline, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showAvatar) {
                LinenSkeletonBox(
                    modifier = Modifier.size(38.dp),
                    shape = CircleShape,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LinenSkeletonLine(modifier = Modifier.fillMaxWidth(0.48f), height = 14.dp)
                LinenSkeletonLine(modifier = Modifier.fillMaxWidth(0.74f), height = 11.dp)
            }
        }
        LinenSkeletonLine(modifier = Modifier.fillMaxWidth(0.92f), height = 12.dp)
        LinenSkeletonLine(modifier = Modifier.fillMaxWidth(0.62f), height = 12.dp)
    }
}
