package linen.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltStroke
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion

/**
 * 全站按钮玻璃分层模式（真假玻璃分层统一，兼顾通透光学质感与 120Hz 零掉帧）：
 * - [REALTIME_GLASS]：顶栏 / 底部常驻栏等位于兄弟浮层的按钮，实时采样底层内容做硬件模糊 + 凸透镜折射；
 * - [SPECULAR_GLASS]：滚动页内 / 卡片内 / 弹窗内按钮或降级态，零离屏层绘制拟态高光玻璃棱边与柔影；
 * - [DISABLED_FLAT]：禁用态平铺材质。
 */
internal enum class ButtonGlassMode {
    REALTIME_GLASS,
    SPECULAR_GLASS,
    CLASSIC_PEBBLE,
    DISABLED_FLAT,
}

/** 按钮玻璃模式纯裁决函数（便于单元测试全覆盖，严防卡片/源层内部误开实时采样，并支持总开关一键切回原版实体卵石）。 */
internal fun resolveButtonGlassMode(
    hasBackdrop: Boolean,
    blurEnabled: Boolean,
    reducedMotion: Boolean,
    onCardSurface: Boolean,
    sdkInt: Int = Build.VERSION.SDK_INT,
    enabled: Boolean = true,
    glassButtonsEnabled: Boolean = true,
): ButtonGlassMode = when {
    !enabled -> ButtonGlassMode.DISABLED_FLAT
    !glassButtonsEnabled -> ButtonGlassMode.CLASSIC_PEBBLE
    hasBackdrop &&
        blurEnabled &&
        !reducedMotion &&
        !onCardSurface &&
        sdkInt >= Build.VERSION_CODES.S -> ButtonGlassMode.REALTIME_GLASS
    else -> ButtonGlassMode.SPECULAR_GLASS
}

enum class LinenPrimaryButtonStyle {
    /** 通栏宽主按钮 / 弹窗底栏主按钮：48dp 高，全圆角胶囊 */
    WIDE,
    /** 独立居中主按钮（如「添加课程」「添加第一条调休」）：42dp 高，全圆角胶囊 */
    PILL,
}

enum class LinenPrimaryButtonTone {
    /** 高对比度锚点：浅色曜石黑 / 深色珍珠白顶光胶囊 + `invertedInk` 字（默认，符合 Soft Airy Bento 设计语言） */
    INK,
    /** 品牌点缀：`cobaltFill` 实色底 + `onCobalt` 字（用于明确需要强调色的 CTA） */
    ACCENT,
}

/**
 * 一级主按钮（Primary CTA — 纯平零阴影）：
 * - 全站统一为全圆角胶囊：通栏 48dp、独立紧凑 42dp，杜绝矩形黑块与胶囊语言割裂；
 * - 默认 [LinenPrimaryButtonTone.INK]（浅色曜石黑 / 深色珍珠白锚点）；传 [LinenPrimaryButtonTone.ACCENT] 时走品牌强调色 `cobaltFill` + `onCobalt`；
 * - 传 [pebbleTone] 时改为对应顶光实体卵石材质；
 * - 按压时切入轻量 `0.985f` 弹簧微缩与极克制压暗反馈，配合单次清晰触感反馈。
 */
@Composable
fun LinenPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    style: LinenPrimaryButtonStyle = LinenPrimaryButtonStyle.WIDE,
    tone: LinenPrimaryButtonTone = LinenPrimaryButtonTone.INK,
    enabled: Boolean = true,
    hapticOnClick: Boolean = true,
    pebbleTone: LinenPebbleTone? = null,
) {
    val colors = LocalLinenColors.current
    val isCompact = style == LinenPrimaryButtonStyle.PILL
    val shape = LinenCobaltRadius.PillShape
    val minHeight = if (isCompact) 42.dp else 48.dp
    val contentPadding = if (isCompact) {
        PaddingValues(horizontal = 20.dp, vertical = 10.dp)
    } else {
        PaddingValues(horizontal = 22.dp, vertical = 12.dp)
    }
    val iconSize = if (isCompact) 16.dp else 17.dp
    val iconGap = 6.dp

    val useAnchorSurface = enabled &&
        (pebbleTone == LinenPebbleTone.HIGH_CONTRAST || (pebbleTone == null && tone == LinenPrimaryButtonTone.INK))
    val useLightObsidian = useAnchorSurface && !colors.isDark
    val useDarkPearl = useAnchorSurface && colors.isDark
    val bgColor = when {
        !enabled -> colors.well
        tone == LinenPrimaryButtonTone.INK -> colors.invertedBg
        else -> colors.cobaltFill
    }
    val borderColor = if (enabled || colors.isDark) Color.Transparent else colors.hairline
    val fg = when {
        !enabled -> colors.tertiary
        useLightObsidian -> colors.invertedInk
        useDarkPearl -> colors.invertedInk
        tone == LinenPrimaryButtonTone.INK -> colors.invertedInk
        else -> colors.onCobalt
    }
    val pressOverlay = when {
        useLightObsidian -> Color(0x1FFFFFFF)
        useDarkPearl -> Color(0x14000000)
        tone == LinenPrimaryButtonTone.INK || pebbleTone == LinenPebbleTone.HIGH_CONTRAST ->
            if (colors.isDark) Color(0x14000000) else Color(0x1FFFFFFF)
        else -> colors.primaryLuminousOverlay
    }

    val glassMode = resolveButtonGlassMode(
        hasBackdrop = LocalGlassBackdrop.current != null,
        blurEnabled = LocalGlassBlurEnabled.current,
        reducedMotion = rememberReducedMotion(),
        onCardSurface = LocalOnCardSurface.current,
        enabled = enabled,
        glassButtonsEnabled = LocalGlassButtonsEnabled.current,
    )
    val surfaceModifier = when {
        glassMode == ButtonGlassMode.REALTIME_GLASS && (useLightObsidian || useDarkPearl) ->
            Modifier.linenGlassSurface(
                shape = shape,
                preset = LinenGlassPreset.ANCHOR_BUTTON,
                elevation = if (isCompact) 8.dp else 10.dp,
            )
        glassMode == ButtonGlassMode.REALTIME_GLASS && pebbleTone != null ->
            Modifier.linenGlassSurface(
                shape = shape,
                preset = LinenGlassPreset.PEBBLE_BUTTON,
                elevation = if (isCompact) 8.dp else 10.dp,
                tintColor = when (pebbleTone) {
                    LinenPebbleTone.ACCENT -> colors.cardActionAccentBg
                    LinenPebbleTone.DANGER -> colors.dangerSoft
                    else -> null
                },
            )
        useLightObsidian -> Modifier.linenObsidianSheenSurface(
            shape = shape,
            backgroundColor = colors.obsidian,
            elevation = if (isCompact) 8.dp else 10.dp,
        )
        useDarkPearl -> Modifier.linenPearlAnchorSurface(
            shape = shape,
            elevation = if (isCompact) 6.dp else 8.dp,
        )
        pebbleTone != null && enabled -> Modifier.linenPebbleSurface(shape = shape, tone = pebbleTone)
        else -> Modifier
            .clip(shape)
            .background(bgColor)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(LinenCobaltStroke.control, borderColor, shape)
                } else {
                    Modifier
                },
            )
    }

    JellyInteractive(
        spec = JellyTouchSpec.WideButton,
        shape = shape,
        luminousOverlayColor = pressOverlay,
        luminousRimColor = Color.Unspecified,
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = minHeight),
        surfaceModifier = surfaceModifier,
        contentPadding = contentPadding,
        enabled = enabled,
        hapticOnPress = false,
        hapticOnClick = hapticOnClick,
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(iconSize),
                )
                Spacer(Modifier.width(iconGap))
            }
            Text(
                text = text,
                color = fg,
                style = LinenCobaltTypography.action.copy(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 二级操作按钮 / 危险操作按钮（零阴影、同高 44dp、全圆角胶囊）：
 * - 统一改用顶光实体卵石材质：次级 `SECONDARY`（深色柔灰微渐变 / 浅色柔白微渐变 + 顶亮底隐渐变边）；
 * - 危险态：低饱和暗红实体填充（`DANGER`）+ 极细顶光微红渐变边，不再使用四周均等红框。
 * - 圆角与通栏主 CTA 统一为 `PillShape`，仅以 44dp 高度与柔光层级保持次级权重。
 */
@Composable
fun LinenSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    isDanger: Boolean = false,
    enabled: Boolean = true,
    hapticOnClick: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val shape = LinenCobaltRadius.PillShape

    val fg: Color = when {
        !enabled -> colors.tertiary
        isDanger -> colors.danger
        else -> colors.ink
    }
    val pressRim = if (isDanger) {
        colors.danger.copy(alpha = 0.22f)
    } else {
        Color.White.copy(alpha = if (colors.isDark) 0.10f else 0.35f)
    }

    val onCardSurface = LocalOnCardSurface.current
    val glassMode = resolveButtonGlassMode(
        hasBackdrop = LocalGlassBackdrop.current != null,
        blurEnabled = LocalGlassBlurEnabled.current,
        reducedMotion = rememberReducedMotion(),
        onCardSurface = onCardSurface,
        enabled = enabled,
        glassButtonsEnabled = LocalGlassButtonsEnabled.current,
    )
    val surfaceModifier = when (glassMode) {
        ButtonGlassMode.REALTIME_GLASS -> Modifier.linenGlassSurface(
            shape = shape,
            preset = LinenGlassPreset.PEBBLE_BUTTON,
            elevation = 8.dp,
            tintColor = if (isDanger) colors.dangerSoft else null,
        )
        ButtonGlassMode.SPECULAR_GLASS,
        ButtonGlassMode.CLASSIC_PEBBLE,
        -> Modifier.linenPebbleSurface(
            shape = shape,
            tone = when {
                isDanger -> LinenPebbleTone.DANGER
                onCardSurface -> LinenPebbleTone.CARD_SECONDARY
                else -> LinenPebbleTone.SECONDARY
            },
        )
        ButtonGlassMode.DISABLED_FLAT -> Modifier
            .clip(shape)
            .background(colors.well)
            .border(LinenCobaltStroke.control, colors.hairline, shape)
    }

    JellyInteractive(
        spec = JellyTouchSpec.WideButton,
        shape = shape,
        luminousOverlayColor = if (isDanger) colors.danger.copy(alpha = 0.08f) else colors.bgPressed.copy(alpha = 0.7f),
        luminousRimColor = pressRim,
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 44.dp),
        surfaceModifier = surfaceModifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
        enabled = enabled,
        hapticOnPress = false,
        hapticOnClick = hapticOnClick,
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = fg,
                style = LinenCobaltTypography.action.copy(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 顶栏右侧「新增 / 次级工具」操作胶囊（如「+ 新建」「恢复默认」）：
 * - 统一高度 `42dp`（与左侧 `42dp` 返回圆钮严格对齐基线）、水平内边距 `16dp`、文字 `14sp` SemiBold；
 * - 浅色模式采用无框纯白悬浮岛 + 柔和冷调投影，深色模式采用无硬框冷灰浮岛。
 */
@Composable
fun LinenTopBarTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = LinenLineIcons.Plus,
    tone: LinenCardActionTone = LinenCardActionTone.NEUTRAL,
    hapticOnClick: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val shape = LinenCobaltRadius.PillShape
    val fg = when (tone) {
        LinenCardActionTone.ACCENT -> colors.cardActionAccentFg
        LinenCardActionTone.NEUTRAL -> colors.ink
        LinenCardActionTone.DANGER -> colors.danger
    }
    val overlay = when (tone) {
        LinenCardActionTone.ACCENT -> colors.cobalt.copy(alpha = 0.08f)
        LinenCardActionTone.NEUTRAL -> colors.bgPressed.copy(alpha = 0.7f)
        LinenCardActionTone.DANGER -> colors.danger.copy(alpha = 0.10f)
    }
    val rim = when (tone) {
        LinenCardActionTone.ACCENT -> colors.cobalt.copy(alpha = 0.36f)
        LinenCardActionTone.NEUTRAL -> Color.White.copy(alpha = if (colors.isDark) 0.10f else 0.35f)
        LinenCardActionTone.DANGER -> colors.danger.copy(alpha = 0.22f)
    }

    val glassMode = resolveButtonGlassMode(
        hasBackdrop = LocalGlassBackdrop.current != null,
        blurEnabled = LocalGlassBlurEnabled.current,
        reducedMotion = rememberReducedMotion(),
        onCardSurface = LocalOnCardSurface.current,
        enabled = true,
        glassButtonsEnabled = LocalGlassButtonsEnabled.current,
    )
    val surfaceModifier = if (glassMode == ButtonGlassMode.REALTIME_GLASS) {
        Modifier.linenGlassSurface(
            shape = shape,
            preset = LinenGlassPreset.PEBBLE_BUTTON,
            elevation = 10.dp,
            tintColor = when (tone) {
                LinenCardActionTone.ACCENT -> colors.cardActionAccentBg
                LinenCardActionTone.NEUTRAL -> null
                LinenCardActionTone.DANGER -> colors.dangerSoft
            },
        )
    } else {
        Modifier.linenPebbleSurface(
            shape = shape,
            tone = when (tone) {
                LinenCardActionTone.ACCENT -> LinenPebbleTone.ACCENT
                LinenCardActionTone.NEUTRAL -> LinenPebbleTone.SECONDARY
                LinenCardActionTone.DANGER -> LinenPebbleTone.DANGER
            },
        )
    }

    JellyInteractive(
        spec = JellyTouchSpec.TopBarCapsule,
        shape = shape,
        luminousOverlayColor = overlay,
        luminousRimColor = rim,
        onClick = onClick,
        modifier = modifier.height(42.dp),
        surfaceModifier = surfaceModifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        hapticOnPress = false,
        hapticOnClick = hapticOnClick,
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = text,
                color = fg,
                style = LinenCobaltTypography.action.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
            )
        }
    }
}

/**
 * 顶栏右侧「强确认 / 提交」主操作胶囊（如「保存」「应用」）：
 * - 统一高度 `42dp`（与左侧 `42dp` 返回圆钮对齐基线）、水平内边距 `16dp`、文字 `14sp` SemiBold；
 * - 浅色模式采用曜石黑顶光胶囊 + 柔和冷影，深色模式采用珍珠白锚点胶囊。
 */
@Composable
fun LinenTopBarPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticOnClick: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val shape = LinenCobaltRadius.PillShape
    val useLightObsidian = enabled && !colors.isDark
    val useDarkPearl = enabled && colors.isDark
    val bg = if (enabled) colors.cobaltFill else colors.well
    val fg = when {
        !enabled -> colors.tertiary
        useLightObsidian -> colors.invertedInk
        useDarkPearl -> colors.invertedInk
        else -> colors.onCobalt
    }

    val glassMode = resolveButtonGlassMode(
        hasBackdrop = LocalGlassBackdrop.current != null,
        blurEnabled = LocalGlassBlurEnabled.current,
        reducedMotion = rememberReducedMotion(),
        onCardSurface = LocalOnCardSurface.current,
        enabled = enabled,
        glassButtonsEnabled = LocalGlassButtonsEnabled.current,
    )
    val surfaceModifier = when {
        glassMode == ButtonGlassMode.REALTIME_GLASS && (useLightObsidian || useDarkPearl) ->
            Modifier.linenGlassSurface(
                shape = shape,
                preset = LinenGlassPreset.ANCHOR_BUTTON,
                elevation = if (useLightObsidian) 10.dp else 8.dp,
            )
        useLightObsidian -> Modifier.linenObsidianSheenSurface(
            shape = shape,
            backgroundColor = colors.obsidian,
            elevation = 10.dp,
        )
        useDarkPearl -> Modifier.linenPearlAnchorSurface(
            shape = shape,
            elevation = 6.dp,
        )
        else -> Modifier
            .clip(shape)
            .background(bg)
            .then(
                if (enabled || colors.isDark) {
                    Modifier
                } else {
                    Modifier.border(LinenCobaltStroke.control, colors.hairline, shape)
                },
            )
    }

    JellyInteractive(
        spec = JellyTouchSpec.TopBarCapsule,
        shape = shape,
        luminousOverlayColor = when {
            !enabled -> Color.Transparent
            useLightObsidian -> Color(0x1FFFFFFF)
            useDarkPearl -> Color(0x14000000)
            else -> colors.primaryLuminousOverlay
        },
        luminousRimColor = Color.Unspecified,
        onClick = onClick,
        modifier = modifier.height(42.dp),
        surfaceModifier = surfaceModifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        enabled = enabled,
        hapticOnPress = false,
        hapticOnClick = hapticOnClick,
    ) {
        Text(
            text = text,
            color = fg,
            style = LinenCobaltTypography.action.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
        )
    }
}

/**
 * 卡片内强调新增胶囊按钮（如「桌面小组件」的「+ 添加」）：
 * - 与 [LinenCardActionButton] 100% 同几何规格（`38dp` 高、全圆角、无硬边框、`16dp` 水平内边距、`15dp` 图标、`13.5sp`）；
 * - 默认采用 `ACCENT` 语义（浅色 `#EEE9FF + #6B4EFF` / 深色 `#26213E + #C4B5FF`），与左侧中性胶囊明确区分主次。
 */
@Composable
fun LinenCompactTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    tone: LinenCardActionTone = LinenCardActionTone.ACCENT,
    scrollSafe: Boolean = true,
    hapticOnClick: Boolean = true,
) {
    LinenCardActionButton(
        label = text,
        icon = leadingIcon,
        onClick = onClick,
        modifier = modifier,
        tone = tone,
        scrollSafe = scrollSafe,
        hapticOnClick = hapticOnClick,
    )
}

enum class LinenCardActionTone {
    NEUTRAL,
    ACCENT,
    DANGER,
}

/**
 * 卡片内统一三阶语义胶囊按钮（覆盖「课表管理」「作息时间」「桌面小组件」）：
 * - 统一几何规范：`38dp` 高、`CircleShape`、无硬边框、`horizontalPadding = 16dp`、`15dp` 图标 + `5dp` 间距、`13.5sp`；
 * - 三阶明暗对称无框语义：
 *   - `NEUTRAL`（次级中性，如复制/编辑/样式）：浅 `#F2F2F7 + #18181E` / 深 `#252534 + #EBEBF2`；
 *   - `ACCENT`（强调新增，如 + 添加/设为当前）：浅 `#EEE9FF + #6B4EFF` / 深 `#26213E + #C4B5FF`；
 *   - `DANGER`（危险警示，如删除）：浅 `#FCECEE + #D93848` / 深 `#2E1D25 + #FF7E8A`。
 */
@Composable
fun LinenCardActionButton(
    label: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: LinenCardActionTone = LinenCardActionTone.NEUTRAL,
    scrollSafe: Boolean = true,
    hapticOnClick: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val shape = LinenCobaltRadius.PillShape

    val fgColor = when (tone) {
        LinenCardActionTone.NEUTRAL -> colors.cardActionNeutralFg
        LinenCardActionTone.ACCENT -> colors.cardActionAccentFg
        LinenCardActionTone.DANGER -> colors.danger
    }
    val pressOverlay = when (tone) {
        LinenCardActionTone.NEUTRAL -> colors.bgPressed.copy(alpha = 0.65f)
        LinenCardActionTone.ACCENT -> colors.cobalt.copy(alpha = 0.08f)
        LinenCardActionTone.DANGER -> colors.danger.copy(alpha = 0.08f)
    }
    val pressRim = Color.Unspecified

    val surfaceModifier = Modifier.linenPebbleSurface(
        shape = shape,
        tone = when (tone) {
            LinenCardActionTone.NEUTRAL -> LinenPebbleTone.CARD_SECONDARY
            LinenCardActionTone.ACCENT -> LinenPebbleTone.ACCENT
            LinenCardActionTone.DANGER -> LinenPebbleTone.DANGER
        },
    )

    JellyInteractive(
        spec = if (scrollSafe) JellyTouchSpec.CardAction else JellyTouchSpec.TopBarCapsule,
        shape = shape,
        luminousOverlayColor = pressOverlay,
        luminousRimColor = pressRim,
        onClick = onClick,
        modifier = modifier.height(38.dp),
        surfaceModifier = surfaceModifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        hapticOnPress = false,
        hapticOnClick = hapticOnClick,
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label,
                color = fgColor,
                style = LinenCobaltTypography.action.copy(
                    fontSize = 13.5.sp,
                    fontWeight = if (tone == LinenCardActionTone.ACCENT) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }
}
