package linen.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import linen.ui.motion.rememberEffectiveMotionSpeed
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.motion.MotionSpeedPreset
import linen.ui.theme.LinenMotion
import linen.ui.theme.DisplayFontFamily
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltStroke
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion

enum class LinenPillTone {
    NEUTRAL,
    COBALT,
    SUCCESS,
    DANGER,
}

@Composable
fun LinenPill(
    text: String,
    modifier: Modifier = Modifier,
    tone: LinenPillTone = LinenPillTone.NEUTRAL,
    containerColor: Color? = null,
    borderColor: Color? = null,
    contentColor: Color? = null,
    hapticsEnabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val (toneBg, toneBorder, toneFg) = when (tone) {
        LinenPillTone.DANGER -> Triple(colors.dangerSoft, colors.dangerBorder, colors.danger)
        LinenPillTone.SUCCESS -> Triple(colors.successSoft, colors.successBorder, colors.success)
        LinenPillTone.COBALT -> Triple(colors.cobaltSoft, colors.cobaltRest, colors.cobalt)
        LinenPillTone.NEUTRAL -> Triple(
            colors.well,
            Color.Transparent,
            colors.secondary,
        )
    }
    // 允许调用方按「所在表面」而非 App 全局明暗主题覆盖配色（如桌面壁纸预览上的切换钮）
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = reducedMotion
    val pillColorSpec = if (reducedMotion) {
        snap<Color>()
    } else {
        LinenMotion.Effects.colorSpec(
            preset = effectiveSpeed,
            spatial = LinenMotion.Spatial.Micro,
            ratio = 0.45f,
        )
    }
    val targetBg = containerColor ?: toneBg
    val targetBorder = borderColor ?: if (LocalGlassButtonsEnabled.current) {
        toneBorder.copy(alpha = toneBorder.alpha * 0.65f)
    } else {
        Color.Transparent
    }
    val targetFg = contentColor ?: toneFg
    val bgState = animateColorAsState(
        targetValue = targetBg,
        animationSpec = pillColorSpec,
        label = "linenPillBg",
    )
    val borderState = animateColorAsState(
        targetValue = targetBorder,
        animationSpec = pillColorSpec,
        label = "linenPillBorder",
    )
    val fg by animateColorAsState(
        targetValue = targetFg,
        animationSpec = pillColorSpec,
        label = "linenPillFg",
    )

    if (onClick != null) {
        JellyInteractive(
            spec = JellyTouchSpec.CardAction,
            shape = LinenCobaltRadius.BadgeShape,
            luminousOverlayColor = Color.Transparent,
            luminousRimColor = Color.Transparent,
            onClick = onClick,
            modifier = modifier,
            surfaceModifier = Modifier
                .clip(LinenCobaltRadius.BadgeShape)
                .drawBehind { drawRect(bgState.value) }
                .border(0.5.dp, borderState.value, LinenCobaltRadius.BadgeShape),
            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
            hapticOnPress = false,
            hapticOnClick = hapticsEnabled,
        ) {
            LinenPillAnimatedText(
                text = text,
                color = fg,
                motionOff = motionOff,
                effectiveSpeed = effectiveSpeed,
            )
        }
    } else {
        Box(
            modifier = modifier
                .clip(LinenCobaltRadius.BadgeShape)
                .drawBehind { drawRect(bgState.value) }
                .border(0.5.dp, borderState.value, LinenCobaltRadius.BadgeShape)
                .padding(horizontal = 9.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            LinenPillAnimatedText(
                text = text,
                color = fg,
                motionOff = motionOff,
                effectiveSpeed = effectiveSpeed,
            )
        }
    }
}

@Composable
private fun LinenPillAnimatedText(
    text: String,
    color: Color,
    motionOff: Boolean,
    effectiveSpeed: MotionSpeedPreset,
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            if (motionOff) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val slideSpec = LinenMotion.spatialSpecIntOffset(
                    LinenMotion.Spatial.Micro,
                    effectiveSpeed,
                )
                (fadeIn(
                    LinenMotion.Effects.enterSpec(
                        preset = effectiveSpeed,
                        spatial = LinenMotion.Spatial.Micro,
                        ratio = 0.45f,
                    ),
                ) + slideInVertically(slideSpec) { it / 3 }) togetherWith
                    (fadeOut(
                        LinenMotion.Effects.exitSpec(
                            preset = effectiveSpeed,
                            spatial = LinenMotion.Spatial.Micro,
                            ratio = 0.36f,
                        ),
                    ) + slideOutVertically(slideSpec) { -it / 3 })
            }
        },
        label = "linenPillText",
    ) { value ->
        Text(
            text = value,
            color = color,
            style = LinenCobaltTypography.countPill.copy(fontSize = 11.5.sp),
            maxLines = 1,
        )
    }
}

enum class LinenStatusBadgeTone {
    /** 当前/激活身份：无框、单钴蓝圆点 + 钴蓝文字 */
    ACTIVE,
    /** 真正的成功完成态：无边框柔绿软底胶囊，仅保留柔底 + 绿色文字 */
    SUCCESS,
    /** 中性计数/待处理：无框纯次级文字 */
    NEUTRAL,
}

@Composable
fun LinenStatusBadge(
    text: String,
    tone: LinenStatusBadgeTone = LinenStatusBadgeTone.NEUTRAL,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = reducedMotion
    val badgeColorSpec = if (reducedMotion) {
        snap<Color>()
    } else {
        LinenMotion.Effects.colorSpec(
            preset = effectiveSpeed,
            spatial = LinenMotion.Spatial.Micro,
            ratio = 0.45f,
        )
    }
    val targetBg = when (tone) {
        LinenStatusBadgeTone.ACTIVE, LinenStatusBadgeTone.NEUTRAL -> Color.Transparent
        LinenStatusBadgeTone.SUCCESS -> colors.successSoft
    }
    val targetFg = when (tone) {
        LinenStatusBadgeTone.ACTIVE -> colors.cardActionAccentFg
        LinenStatusBadgeTone.SUCCESS -> colors.success
        LinenStatusBadgeTone.NEUTRAL -> colors.secondary
    }
    val bgState = animateColorAsState(
        targetValue = targetBg,
        animationSpec = badgeColorSpec,
        label = "statusBadgeBg",
    )
    val fg by animateColorAsState(
        targetValue = targetFg,
        animationSpec = badgeColorSpec,
        label = "statusBadgeFg",
    )

    Row(
        modifier = modifier
            .clip(LinenCobaltRadius.BadgeShape)
            .drawBehind {
                val bg = bgState.value
                if (bg.alpha > 0.001f) {
                    drawRect(bg)
                }
            }
            .then(
                if (tone == LinenStatusBadgeTone.SUCCESS) {
                    Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                } else {
                    Modifier.padding(vertical = 2.dp)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tone == LinenStatusBadgeTone.ACTIVE) {
            Box(
                modifier = Modifier
                    .size(4.5.dp)
                    .background(fg, CircleShape),
            )
            Spacer(Modifier.width(5.dp))
        }
        AnimatedContent(
            targetState = text,
            transitionSpec = {
                if (motionOff) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(
                        LinenMotion.Effects.enterSpec(
                            preset = effectiveSpeed,
                            spatial = LinenMotion.Spatial.Micro,
                            ratio = 0.45f,
                        ),
                    ) togetherWith fadeOut(
                        LinenMotion.Effects.exitSpec(
                            preset = effectiveSpeed,
                            spatial = LinenMotion.Spatial.Micro,
                            ratio = 0.35f,
                        ),
                    )
                }
            },
            label = "statusBadgeText",
        ) { labelText ->
            Text(
                text = labelText,
                color = fg,
                style = LinenCobaltTypography.countPill.copy(
                    fontFamily = DisplayFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = if (tone == LinenStatusBadgeTone.ACTIVE) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Medium
                    },
                ),
                maxLines = 1,
            )
        }
    }
}
