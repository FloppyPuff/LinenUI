package linen.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.shadowCompatibleShape

/**
 * 上下文菜单容器相对根窗口的落位几何：用于让菜单内部采样的底图与底层背景像素严格对齐。
 */
internal data class LinenContextGlassGeometry(
    val placementX: Int,
    val placementY: Int,
    val rootWidth: Int,
    val rootHeight: Int,
)

/**
 * 上下文菜单专属真毛玻璃表面（不影响 [Modifier.linenGlassSurface] 的其他调用方）：
 * - 在裁切为 [shape] 的容器内先直接绘制未压暗的原始模糊底图并应用 Vibrancy 饱和度增益；
 * - 再叠加中性半透明烟熏/白玻璃垂直渐变与左上漫反射 Surface Sheen；
 * - 最后绘制 45° 对角受光渐变描边，浅色额外叠一层极细外轮廓保证边缘锐利。
 */
@Composable
internal fun Modifier.linenContextGlassSurface(
    shape: Shape,
    backdrop: ImageBitmap?,
    geometry: State<LinenContextGlassGeometry?>,
    elevation: Dp = 24.dp,
    dragOffsetProvider: () -> Offset = { Offset.Zero },
): Modifier {
    val colors = LocalLinenColors.current
    val isDark = colors.isDark
    val blurEnabled = LocalGlassBlurEnabled.current
    val hasBackdrop = backdrop != null && blurEnabled

    val vibrancyFilter = remember(isDark) { vibrancyColorFilter(isDark = isDark) }
    val fillBrush = remember(isDark, hasBackdrop, colors.elevatedIslandTop, colors.card) {
        if (isDark) {
            val topAlpha = if (hasBackdrop) 0.42f else 0.96f
            val bottomAlpha = if (hasBackdrop) 0.50f else 0.96f
            Brush.verticalGradient(
                listOf(
                    colors.elevatedIslandTop.copy(alpha = topAlpha),
                    colors.card.copy(alpha = bottomAlpha),
                ),
            )
        } else {
            val topAlpha = if (hasBackdrop) 0.48f else 0.98f
            val bottomAlpha = if (hasBackdrop) 0.42f else 0.98f
            Brush.verticalGradient(
                listOf(
                    Color(0xFFFFFFFF).copy(alpha = topAlpha),
                    colors.card.copy(alpha = bottomAlpha),
                ),
            )
        }
    }
    val sheenEnd = Color.Transparent
    val sheenStart = if (isDark) {
        Color.White.copy(alpha = if (hasBackdrop) 0.10f else 0.04f)
    } else {
        Color.White.copy(alpha = if (hasBackdrop) 0.28f else 0.12f)
    }

    val shadowShape = shape.shadowCompatibleShape()
    val ambient = if (isDark) Color.Black.copy(alpha = 0.36f) else Color.Black.copy(alpha = 0.08f)
    val spot = if (isDark) Color.Black.copy(alpha = 0.48f) else Color.Black.copy(alpha = 0.16f)
    val outerContour = if (isDark) null else Color(0xFF0F172A).copy(alpha = 0.07f)

    var surface = this
        .shadow(
            elevation = elevation,
            shape = shadowShape,
            clip = false,
            ambientColor = ambient,
            spotColor = spot,
        )

    if (outerContour != null) {
        // 极细外轮廓（浅色模式）：画在 clip 之前，外半侧可见，避免白玻璃边缘融入浅色底图
        surface = surface.drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val stroke = Stroke(width = 0.5.dp.toPx())
            onDrawBehind {
                drawOutline(
                    outline = outline,
                    color = outerContour,
                    style = stroke,
                )
            }
        }
    }

    return surface
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val highlightStroke = Stroke(width = (if (isDark) 0.75f else 1f).dp.toPx())
            val highlightBrush = if (isDark) {
                Brush.linearGradient(
                    0.00f to Color.White.copy(alpha = 0.36f),
                    0.22f to Color.White.copy(alpha = 0.12f),
                    0.50f to Color.White.copy(alpha = 0.03f),
                    0.78f to Color.White.copy(alpha = 0.08f),
                    1.00f to Color.White.copy(alpha = 0.20f),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            } else {
                Brush.linearGradient(
                    0.00f to Color.White.copy(alpha = 0.98f),
                    0.28f to Color.White.copy(alpha = 0.68f),
                    0.55f to Color.White.copy(alpha = 0.38f),
                    1.00f to Color.White.copy(alpha = 0.82f),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            }
            val sheenBrush = Brush.linearGradient(
                colors = listOf(sheenStart, sheenEnd),
                start = Offset.Zero,
                end = Offset(size.width * 0.65f, size.height * 0.55f),
            )
            onDrawBehind {
                val g = geometry.value
                if (blurEnabled && backdrop != null && g != null && g.rootWidth > 0 && g.rootHeight > 0) {
                    val dragOffset = dragOffsetProvider()
                    // 世界锁定：菜单容器在 placeWithLayer 中随 dragOffset 平移，采样底图反向平移抵消
                    withTransform({
                        translate(left = -dragOffset.x, top = -dragOffset.y)
                    }) {
                        drawImage(
                            image = backdrop,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(backdrop.width, backdrop.height),
                            dstOffset = IntOffset(-g.placementX, -g.placementY),
                            dstSize = IntSize(g.rootWidth, g.rootHeight),
                            colorFilter = vibrancyFilter,
                            filterQuality = FilterQuality.High,
                        )
                    }
                }
                drawRect(brush = fillBrush)
                drawRect(brush = sheenBrush)
                drawOutline(
                    outline = outline,
                    brush = highlightBrush,
                    style = highlightStroke,
                )
            }
        }
}

private fun vibrancyColorFilter(isDark: Boolean): ColorFilter {
    val saturation = if (isDark) 1.60f else 1.48f
    val channelGain = if (isDark) 1.14f else 1.02f
    val brightnessOffset = if (isDark) 0f else 3f

    val saturationMatrix = ColorMatrix().apply { setToSaturation(saturation) }
    val scaleMatrix = ColorMatrix().apply { setToScale(channelGain, channelGain, channelGain, 1f) }
    scaleMatrix.timesAssign(saturationMatrix)
    if (brightnessOffset != 0f) {
        scaleMatrix[0, 4] = brightnessOffset
        scaleMatrix[1, 4] = brightnessOffset
        scaleMatrix[2, 4] = brightnessOffset
    }
    return ColorFilter.colorMatrix(scaleMatrix)
}
