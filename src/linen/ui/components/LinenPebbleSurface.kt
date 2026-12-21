package linen.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import linen.ui.theme.LinenCobaltColors
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.shadowCompatibleShape

/** 标识当前处于卡片/弹窗内部表面，用于让次级按钮自动切换为浅灰实体态防白底融白。 */
val LocalOnCardSurface = compositionLocalOf { false }

internal val ObsidianTopLightBorderBrush: Brush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.16f),
    0.45f to Color.White.copy(alpha = 0.03f),
    1f to Color.Transparent,
)

private val DarkCardTopHairlineBrush: Brush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.06f),
    0.35f to Color.Transparent,
    1f to Color.Transparent,
)
private val DarkFloatingTopLightBrush: Brush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.09f),
    0.45f to Color.Transparent,
    1f to Color.Transparent,
)
private val DarkElevatedTopLightBrush: Brush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.07f),
    0.45f to Color.Transparent,
    1f to Color.Transparent,
)

/**
 * Linen Cobalt 统一明暗实体浮岛材质：
 * - 深色模式：冷夜幕炭灰微渐变 + 极克制顶部微光，卡片内操作胶囊全面无框；
 * - 浅色模式：纯白悬浮岛 + 冷调弥散投影，卡片内操作胶囊全面无框。
 */
enum class LinenPebbleTone {
    /** 常规次级控件：顶栏圆钮、胶囊按钮、卡片操作按钮。 */
    SECONDARY,

    /**
     * 纯白卡片内部的中性次级控件（如课表管理「编辑」、小组件「样式 · 100%」/「添加」）：
     * 仅浅色模式改用中性浅灰填充 + 中性灰渐变边，避免白卡片内顶边融底；深色模式与 [SECONDARY] 完全一致。
     */
    CARD_SECONDARY,

    /** 浮层抬升态：底部悬浮 Dock、回到今日 / 回到本周悬浮胶囊。 */
    ELEVATED,

    /** 品牌强调的柔和实心胶囊。 */
    ACCENT,

    /** 低饱和暗红实体危险胶囊（取消四周均等红框）。 */
    DANGER,

    /** 主视觉高反差浅色（深色模式）/ 深色墨丸（浅色模式）。 */
    HIGH_CONTRAST,
}

/** 浮岛与胶囊的上下两段底色（100% 由当前配色 Token 驱动）。 */
private data class PebbleFill(
    val top: Color,
    val bottom: Color,
)

private fun pebbleFill(colors: LinenCobaltColors, tone: LinenPebbleTone): PebbleFill = when (tone) {
    LinenPebbleTone.SECONDARY -> PebbleFill(
        top = colors.floatingIslandTop,
        bottom = colors.floatingIslandBottom,
    )
    LinenPebbleTone.CARD_SECONDARY -> PebbleFill(
        top = colors.cardActionNeutralBg,
        bottom = colors.cardActionNeutralBg,
    )
    LinenPebbleTone.ELEVATED -> PebbleFill(
        top = colors.elevatedIslandTop,
        bottom = colors.elevatedIslandBottom,
    )
    LinenPebbleTone.ACCENT -> PebbleFill(
        top = colors.cardActionAccentBg,
        bottom = colors.cardActionAccentBg,
    )
    LinenPebbleTone.DANGER -> PebbleFill(
        top = colors.dangerSoft,
        bottom = colors.dangerSoft,
    )
    LinenPebbleTone.HIGH_CONTRAST -> PebbleFill(
        top = colors.anchorGradTop,
        bottom = colors.anchorGradBottom,
    )
}

private fun pebbleBorder(colors: LinenCobaltColors, tone: LinenPebbleTone): Brush? = when {
    // 卡片内三阶操作胶囊（中性 / 强调 / 危险）明暗双模式全面无硬框
    tone == LinenPebbleTone.CARD_SECONDARY -> null
    tone == LinenPebbleTone.ACCENT -> null
    tone == LinenPebbleTone.DANGER -> null
    tone == LinenPebbleTone.HIGH_CONTRAST && colors.isDark -> null
    tone == LinenPebbleTone.HIGH_CONTRAST -> Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.14f),
        1f to Color.White.copy(alpha = 0.0f),
    )
    tone == LinenPebbleTone.ELEVATED && colors.isDark -> DarkElevatedTopLightBrush
    colors.isDark -> DarkFloatingTopLightBrush
    else -> null
}

/**
 * 零离屏「拟态玻璃棱边与柔光」（Specular Glass Overlay）：
 * - 供页内/卡片内/弹窗内与降级态按钮使用，纯 `drawWithCache` 零逐帧分配、零 `GraphicsLayer`、稳锁 120Hz；
 * - 视觉语言与顶部/底部真·实时液态玻璃按钮完全统一（45° 冰白发丝高光环 + 左上柔光漫反射 + 极细外轮廓防融底）。
 */
private fun Modifier.specularGlassOverlay(
    shape: Shape,
    isDark: Boolean,
    sheenTopAlpha: Float,
    rimTopColor: Color,
    rimMidColor: Color,
    rimBottomColor: Color,
    rimWidthDp: Dp = 0.8.dp,
    outerContourColor: Color? = null,
): Modifier = this.drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val rimStroke = Stroke(width = (if (isDark) rimWidthDp else rimWidthDp * 1.45f).toPx())
    val outerStroke = if (outerContourColor != null) Stroke(width = 0.8.dp.toPx()) else null
    val outerContourBrush = if (outerContourColor != null) {
        if (isDark) {
            Brush.verticalGradient(
                0.00f to outerContourColor,
                1.00f to outerContourColor,
            )
        } else {
            val baseAlpha = outerContourColor.alpha
            Brush.verticalGradient(
                0.00f to outerContourColor.copy(alpha = (baseAlpha * 0.72f).coerceAtMost(1f)),
                0.50f to outerContourColor,
                1.00f to outerContourColor.copy(alpha = (baseAlpha * 1.32f).coerceAtMost(1f)),
            )
        }
    } else {
        null
    }
    val sheenBrush = if (sheenTopAlpha > 0.001f) {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.00f to Color.White.copy(alpha = sheenTopAlpha),
                0.48f to Color.Transparent,
                1.00f to Color.Transparent,
            ),
            start = Offset.Zero,
            end = Offset(size.width * 0.85f, size.height),
        )
    } else {
        null
    }
    val rimBrush = if (isDark) {
        Brush.verticalGradient(
            0.00f to rimTopColor,
            0.24f to rimMidColor,
            0.78f to rimMidColor.copy(alpha = rimMidColor.alpha * 0.6f),
            1.00f to rimBottomColor,
        )
    } else {
        // 浅色内侧顶光：集中在上沿，随后由最外缘暗调折边收口，避免白高光把按钮边缘擦糊
        Brush.verticalGradient(
            0.00f to rimTopColor,
            0.34f to rimMidColor,
            0.72f to Color.Transparent,
            1.00f to rimBottomColor.copy(alpha = rimBottomColor.alpha * 0.45f),
        )
    }
    onDrawWithContent {
        drawContent()
        if (sheenBrush != null) {
            drawOutline(outline = outline, brush = sheenBrush)
        }
        drawOutline(outline = outline, brush = rimBrush, style = rimStroke)
        if (outerContourBrush != null && outerStroke != null) {
            drawOutline(outline = outline, brush = outerContourBrush, style = outerStroke)
        }
    }
}

/**
 * 曜石黑核心锚点液态玻璃拟态表面（浅色模式主 CTA / 焦点 Hero 卡 / 激活胶囊同源材质）：
 * 纵向曜石微渐变 + 左上克制抛光柔光 + `0.8.dp` 45° 冰白黑曜石玻璃高光环。
 */
@Composable
fun Modifier.linenObsidianSheenSurface(
    shape: Shape,
    backgroundColor: Color = LocalLinenColors.current.obsidian,
    elevation: Dp = 0.dp,
): Modifier {
    val colors = LocalLinenColors.current
    val glassButtonsEnabled = LocalGlassButtonsEnabled.current
    val fillBrush = Brush.verticalGradient(listOf(colors.anchorGradTop, colors.anchorGradBottom))
    val shadowShape = shape.shadowCompatibleShape()
    val base = if (elevation > 0.dp) {
        this.shadow(
            elevation = elevation,
            shape = shadowShape,
            clip = false,
            ambientColor = colors.obsidian.copy(alpha = if (glassButtonsEnabled) 0.14f else 0.12f),
            spotColor = colors.obsidian.copy(alpha = if (glassButtonsEnabled) 0.18f else 0.16f),
        )
    } else {
        this
    }
    if (!glassButtonsEnabled) {
        return base
            .clip(shape)
            .background(fillBrush, shape)
            .border(0.75.dp, ObsidianTopLightBorderBrush, shape)
    }
    return base
        .clip(shape)
        .background(fillBrush, shape)
        .specularGlassOverlay(
            shape = shape,
            isDark = false,
            sheenTopAlpha = 0.09f,
            rimTopColor = Color.White.copy(alpha = 0.30f),
            rimMidColor = Color.White.copy(alpha = 0.08f),
            rimBottomColor = Color.White.copy(alpha = 0.14f),
            rimWidthDp = 0.8.dp,
        )
}

/**
 * 深色模式防眩光珍珠白核心锚点拟态玻璃表面（镜像浅色曜石黑，100% 读 Token；关闭玻璃按钮时回退原版纯珍珠锚点）。
 */
@Composable
fun Modifier.linenPearlAnchorSurface(
    shape: Shape,
    elevation: Dp = 0.dp,
): Modifier {
    val colors = LocalLinenColors.current
    val glassButtonsEnabled = LocalGlassButtonsEnabled.current
    val fillBrush = Brush.verticalGradient(listOf(colors.anchorGradTop, colors.anchorGradBottom))
    val shadowShape = shape.shadowCompatibleShape()
    val base = if (elevation > 0.dp) {
        this.shadow(
            elevation = elevation,
            shape = shadowShape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = if (glassButtonsEnabled) 0.28f else 0.26f),
            spotColor = Color.Black.copy(alpha = if (glassButtonsEnabled) 0.36f else 0.34f),
        )
    } else {
        this
    }
    if (!glassButtonsEnabled) {
        return base
            .clip(shape)
            .background(fillBrush, shape)
    }
    return base
        .clip(shape)
        .background(fillBrush, shape)
        .specularGlassOverlay(
            shape = shape,
            isDark = false,
            sheenTopAlpha = 0.16f,
            rimTopColor = Color.White.copy(alpha = 0.88f),
            rimMidColor = Color.White.copy(alpha = 0.24f),
            rimBottomColor = Color.White.copy(alpha = 0.40f),
            rimWidthDp = 0.75.dp,
        )
}

/**
 * 悬浮卡片表面（100% 读当前配色 Token）：
 * - 柔光雾紫浅色：纯白浮卡 + 宽幅冷调弥散阴影；
 * - 极简黑白浅色：无阴影浅灰卡（`lightCardHasShadow = false`），干净贴合纯白画布；
 * - 深色模式：去四周明显实线框 + 轻暗调投影 + 极淡 `0.5dp` 顶部微光。
 */
@Composable
fun Modifier.linenBentoCardSurface(
    shape: Shape = LinenCobaltRadius.CardShape,
    backgroundColor: Color = LocalLinenColors.current.card,
    elevation: Dp = 14.dp,
    darkBorderWidth: Dp = 0.5.dp,
    darkBorderColor: Color = Color.Transparent,
    clipContent: Boolean = true,
): Modifier {
    val colors = LocalLinenColors.current
    val shadowShape = shape.shadowCompatibleShape()
    val withShadow = when {
        !colors.isDark && colors.lightCardHasShadow && elevation > 0.dp -> this.shadow(
            elevation = elevation,
            shape = shadowShape,
            clip = false,
            ambientColor = colors.shadowTint.copy(alpha = 0.075f),
            spotColor = colors.shadowTint.copy(alpha = 0.095f),
        )
        colors.isDark && elevation > 0.dp -> this.shadow(
            elevation = (elevation * 0.72f).coerceAtMost(10.dp),
            shape = shadowShape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.24f),
            spotColor = Color.Black.copy(alpha = 0.30f),
        )
        else -> this
    }
    val filled = if (clipContent) {
        withShadow.clip(shape).background(backgroundColor)
    } else {
        withShadow.background(backgroundColor, shape)
    }
    return when {
        colors.isDark && darkBorderWidth > 0.dp -> {
            if (darkBorderColor != Color.Transparent) {
                filled.border(darkBorderWidth, darkBorderColor, shape)
            } else {
                filled.border(darkBorderWidth, DarkCardTopHairlineBrush, shape)
            }
        }
        !colors.isDark -> {
            // 浅色卡片顶轻底实折边微描边：极简黑白无影白底卡轮廓利落，柔光/圣诞白卡边缘同样清晰不飘
            val topAlpha = if (colors.lightCardHasShadow) 0.07f else 0.09f
            val midAlpha = if (colors.lightCardHasShadow) 0.10f else 0.12f
            val bottomAlpha = if (colors.lightCardHasShadow) 0.145f else 0.165f
            val lightCardEdgeBrush = Brush.verticalGradient(
                0.00f to colors.shadowTint.copy(alpha = topAlpha),
                0.52f to colors.shadowTint.copy(alpha = midAlpha),
                1.00f to colors.shadowTint.copy(alpha = bottomAlpha),
            )
            filled.border(0.75.dp, lightCardEdgeBrush, shape)
        }
        else -> filled
    }
}

@Composable
fun Modifier.linenPebbleSurface(
    shape: Shape,
    tone: LinenPebbleTone = LinenPebbleTone.SECONDARY,
    borderWidth: Dp = 0.75.dp,
): Modifier {
    val colors = LocalLinenColors.current
    val glassButtonsEnabled = LocalGlassButtonsEnabled.current
    val shadowShape = shape.shadowCompatibleShape()
    if (!glassButtonsEnabled) {
        return classicLinenPebbleSurface(
            colors = colors,
            shape = shape,
            shadowShape = shadowShape,
            tone = tone,
            borderWidth = borderWidth,
        )
    }
    if (!colors.isDark) {
        val lightContour = if (colors.floatingIslandLightBorder != Color.Transparent) {
            colors.floatingIslandLightBorder.copy(alpha = colors.floatingIslandLightBorder.alpha.coerceAtLeast(0.14f))
        } else {
            colors.shadowTint.copy(alpha = 0.145f)
        }
        return when (tone) {
            LinenPebbleTone.SECONDARY -> {
                val topFill = lerp(colors.floatingIslandTop, Color.White, 0.45f)
                val botFill = lerp(colors.floatingIslandBottom, colors.paper, 0.22f)
                this
                    .shadow(
                        elevation = if (colors.lightCardHasShadow) 10.dp else 5.dp,
                        shape = shadowShape,
                        clip = false,
                        ambientColor = colors.shadowTint.copy(alpha = if (colors.lightCardHasShadow) 0.08f else 0.055f),
                        spotColor = colors.shadowTint.copy(alpha = if (colors.lightCardHasShadow) 0.12f else 0.085f),
                    )
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(topFill, botFill)), shape)
                    .specularGlassOverlay(
                        shape = shape,
                        isDark = false,
                        sheenTopAlpha = 0.18f,
                        rimTopColor = Color.White.copy(alpha = 0.92f),
                        rimMidColor = Color.White.copy(alpha = 0.32f),
                        rimBottomColor = Color.White.copy(alpha = 0.45f),
                        rimWidthDp = 0.85.dp,
                        outerContourColor = lightContour,
                    )
            }
            LinenPebbleTone.ELEVATED -> {
                val topFill = lerp(colors.elevatedIslandTop, Color.White, 0.50f)
                val botFill = lerp(colors.elevatedIslandBottom, colors.paper, 0.20f)
                this
                    .shadow(
                        elevation = 12.dp,
                        shape = shadowShape,
                        clip = false,
                        ambientColor = colors.shadowTint.copy(alpha = 0.09f),
                        spotColor = colors.shadowTint.copy(alpha = 0.135f),
                    )
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(topFill, botFill)), shape)
                    .specularGlassOverlay(
                        shape = shape,
                        isDark = false,
                        sheenTopAlpha = 0.20f,
                        rimTopColor = Color.White.copy(alpha = 0.94f),
                        rimMidColor = Color.White.copy(alpha = 0.34f),
                        rimBottomColor = Color.White.copy(alpha = 0.48f),
                        rimWidthDp = 0.85.dp,
                        outerContourColor = lightContour,
                    )
            }
            LinenPebbleTone.HIGH_CONTRAST -> this.linenObsidianSheenSurface(
                shape = shape,
                backgroundColor = colors.obsidian,
                elevation = 10.dp,
            )
            LinenPebbleTone.CARD_SECONDARY,
            LinenPebbleTone.ACCENT,
            LinenPebbleTone.DANGER,
            -> {
                val fill = pebbleFill(colors, tone)
                val topFill = lerp(fill.top, Color.White, 0.24f)
                val botFill = fill.bottom
                val semanticContour = when (tone) {
                    LinenPebbleTone.ACCENT -> colors.cardActionAccentFg.copy(alpha = 0.20f)
                    LinenPebbleTone.DANGER -> colors.danger.copy(alpha = 0.20f)
                    else -> colors.shadowTint.copy(alpha = 0.14f)
                }
                this
                    .shadow(
                        elevation = 3.dp,
                        shape = shadowShape,
                        clip = false,
                        ambientColor = colors.shadowTint.copy(alpha = 0.055f),
                        spotColor = colors.shadowTint.copy(alpha = 0.08f),
                    )
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(topFill, botFill)), shape)
                    .specularGlassOverlay(
                        shape = shape,
                        isDark = false,
                        sheenTopAlpha = 0.14f,
                        rimTopColor = Color.White.copy(alpha = 0.84f),
                        rimMidColor = Color.White.copy(alpha = 0.24f),
                        rimBottomColor = Color.White.copy(alpha = 0.36f),
                        rimWidthDp = borderWidth,
                        outerContourColor = semanticContour,
                    )
            }
        }
    }
    if (tone == LinenPebbleTone.HIGH_CONTRAST) {
        return this.linenPearlAnchorSurface(shape = shape, elevation = 8.dp)
    }
    val fill = pebbleFill(colors, tone)
    val isFloatingIsland = tone == LinenPebbleTone.SECONDARY || tone == LinenPebbleTone.ELEVATED
    val topFill = if (isFloatingIsland) {
        lerp(colors.paper, fill.top, 0.72f)
    } else {
        lerp(fill.top, Color.White, 0.035f)
    }
    val botFill = if (isFloatingIsland) {
        lerp(colors.paper, fill.bottom, 0.86f)
    } else {
        fill.bottom
    }
    val rimTop = when (tone) {
        LinenPebbleTone.ACCENT -> colors.lavenderPeak.copy(alpha = 0.34f)
        LinenPebbleTone.DANGER -> colors.danger.copy(alpha = 0.32f)
        LinenPebbleTone.CARD_SECONDARY -> Color.White.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.24f)
    }
    val rimMid = when (tone) {
        LinenPebbleTone.ACCENT -> colors.lavenderPeak.copy(alpha = 0.08f)
        LinenPebbleTone.DANGER -> colors.danger.copy(alpha = 0.08f)
        else -> Color.White.copy(alpha = 0.045f)
    }
    val rimBottom = when (tone) {
        LinenPebbleTone.ACCENT -> colors.lavenderPeak.copy(alpha = 0.12f)
        LinenPebbleTone.DANGER -> colors.danger.copy(alpha = 0.11f)
        LinenPebbleTone.CARD_SECONDARY -> Color.White.copy(alpha = 0.06f)
        else -> Color.White.copy(alpha = 0.12f)
    }
    return this
        .then(
            if (isFloatingIsland) {
                Modifier.shadow(
                    elevation = 8.dp,
                    shape = shadowShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.28f),
                    spotColor = Color.Black.copy(alpha = 0.36f),
                )
            } else {
                Modifier
            },
        )
        .clip(shape)
        .background(Brush.verticalGradient(listOf(topFill, botFill)), shape)
        .specularGlassOverlay(
            shape = shape,
            isDark = true,
            sheenTopAlpha = if (isFloatingIsland) 0.025f else 0.02f,
            rimTopColor = rimTop,
            rimMidColor = rimMid,
            rimBottomColor = rimBottom,
            rimWidthDp = 0.75.dp,
        )
}

/** 原版实体卵石材质实现（在关闭「玻璃按钮」开关时 100% 精准回退，零高光玻璃棱边）。 */
@Composable
private fun Modifier.classicLinenPebbleSurface(
    colors: LinenCobaltColors,
    shape: Shape,
    shadowShape: Shape,
    tone: LinenPebbleTone,
    borderWidth: Dp,
): Modifier {
    if (!colors.isDark) {
        val lightIslandEdge = Brush.verticalGradient(
            0.00f to colors.shadowTint.copy(alpha = 0.10f),
            0.50f to colors.shadowTint.copy(alpha = 0.135f),
            1.00f to colors.shadowTint.copy(alpha = 0.185f),
        )
        return when (tone) {
            LinenPebbleTone.SECONDARY -> this
                .shadow(
                    elevation = if (colors.lightCardHasShadow) 10.dp else 4.dp,
                    shape = shadowShape,
                    clip = false,
                    ambientColor = colors.shadowTint.copy(alpha = if (colors.lightCardHasShadow) 0.09f else 0.055f),
                    spotColor = colors.shadowTint.copy(alpha = if (colors.lightCardHasShadow) 0.13f else 0.08f),
                )
                .background(colors.floatingIslandTop, shape)
                .border(0.75.dp, lightIslandEdge, shape)
            LinenPebbleTone.ELEVATED -> this
                .shadow(
                    elevation = 12.dp,
                    shape = shadowShape,
                    clip = false,
                    ambientColor = colors.shadowTint.copy(alpha = 0.10f),
                    spotColor = colors.shadowTint.copy(alpha = 0.14f),
                )
                .background(colors.elevatedIslandTop, shape)
                .border(0.75.dp, lightIslandEdge, shape)
            LinenPebbleTone.HIGH_CONTRAST -> this.linenObsidianSheenSurface(
                shape = shape,
                backgroundColor = colors.obsidian,
                elevation = 10.dp,
            )
            else -> {
                val fill = pebbleFill(colors, tone)
                val semanticEdge = when (tone) {
                    LinenPebbleTone.ACCENT -> Brush.verticalGradient(
                        0.00f to colors.cardActionAccentFg.copy(alpha = 0.14f),
                        1.00f to colors.cardActionAccentFg.copy(alpha = 0.24f),
                    )
                    LinenPebbleTone.DANGER -> Brush.verticalGradient(
                        0.00f to colors.danger.copy(alpha = 0.14f),
                        1.00f to colors.danger.copy(alpha = 0.24f),
                    )
                    else -> lightIslandEdge
                }
                this
                    .shadow(
                        elevation = 2.dp,
                        shape = shadowShape,
                        clip = false,
                        ambientColor = colors.shadowTint.copy(alpha = 0.045f),
                        spotColor = colors.shadowTint.copy(alpha = 0.065f),
                    )
                    .background(Brush.verticalGradient(listOf(fill.top, fill.bottom)), shape)
                    .border(0.75.dp, semanticEdge, shape)
            }
        }
    }
    if (tone == LinenPebbleTone.HIGH_CONTRAST) {
        return this.linenPearlAnchorSurface(shape = shape, elevation = 8.dp)
    }
    val fill = pebbleFill(colors, tone)
    val border = pebbleBorder(colors, tone)
    val resolvedDarkBorderWidth = when (tone) {
        LinenPebbleTone.SECONDARY, LinenPebbleTone.ELEVATED -> 0.5.dp
        else -> borderWidth
    }
    return this
        .background(Brush.verticalGradient(listOf(fill.top, fill.bottom)), shape)
        .then(
            if (border != null) Modifier.border(resolvedDarkBorderWidth, border, shape) else Modifier,
        )
}

/** 供 motionAnchor.surfaceColor 使用的实体基色（100% 跟随当前配色 Token，确保起飞/落位零色差）。 */
@Composable
fun linenPebbleAnchorColor(tone: LinenPebbleTone = LinenPebbleTone.SECONDARY): Color {
    val colors = LocalLinenColors.current
    return when (tone) {
        LinenPebbleTone.SECONDARY -> colors.floatingIslandAnchor
        LinenPebbleTone.HIGH_CONTRAST -> colors.invertedBg
        else -> {
            val fill = pebbleFill(colors, tone)
            lerp(fill.top, fill.bottom, 0.5f)
        }
    }
}
