package linen.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.ContinuousRoundedCornerShape
import linen.ui.theme.LinenMotion
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LinenUiFont
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import linen.ui.components.LinenLineIcons

@Immutable
data class LinenToastMessage(
    val id: Long,
    val message: String,
    val isError: Boolean = false,
    val durationMs: Long = if (isError) 3_600L else 1_900L,
)

/**
 * 底部居中悬浮提示微胶囊：
 * - 高反差反色浮岛材质（浅色曜石黑 / 深色珍珠白）+ 语义状态徽标，在任意页面与卡片上都清晰可辨；
 * - 单一连续进度驱动透明度、缩放与纵向位移，入场微回弹、退场干脆收敛，逐帧仅刷新 graphicsLayer 零重组；
 * - 字号 14sp / 行高 20sp / 最多 3 行，并按文案长度自适应延长停留时间，方便阅读长提示。
 *
 * 放置在页面根 `Box` 中时需位于最高 zIndex 层，默认 `bottomPadding = 84.dp` 以避开底部悬浮胶囊 Tab 栏。
 */
@Composable
fun LinenToastOverlay(
    toast: LinenToastMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 84.dp,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = rememberReducedMotion()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnAction by rememberUpdatedState(onAction)
    val currentActionLabel by rememberUpdatedState(actionLabel)
    val actionInteraction = remember { MutableInteractionSource() }
    // 页面切换导致可用高度变化（如详情页收起）时顺滑过渡，避免 Toast 在阅读中途突然跳位
    val animatedBottomPadding by animateDpAsState(
        targetValue = bottomPadding,
        animationSpec = if (motionOff) {
            snap()
        } else {
            LinenMotion.spatialSpecDp(LinenMotion.Spatial.Surface, effectiveSpeed)
        },
        label = "toastBottomPadding",
    )

    var renderedToast by remember { mutableStateOf<LinenToastMessage?>(null) }
    // 0f = 完全收起，1f = 完整落位；弹簧尾段允许轻微过冲形成丝滑回弹
    val visibility = remember { Animatable(0f) }
    val badgePop = remember { Animatable(1f) }

    LaunchedEffect(toast?.id, toast?.message, toast?.durationMs) {
        val incoming = toast
        if (incoming == null) {
            if (renderedToast != null) {
                if (motionOff) {
                    visibility.snapTo(0f)
                } else {
                    visibility.animateTo(
                        targetValue = 0f,
                        animationSpec = LinenMotion.Effects.exitSpec(
                            preset = effectiveSpeed,
                            spatial = LinenMotion.Spatial.Compact,
                            ratio = 0.42f,
                        ),
                    )
                }
                renderedToast = null
            }
            return@LaunchedEffect
        }

        renderedToast = incoming
        if (motionOff) {
            visibility.snapTo(1f)
            badgePop.snapTo(1f)
        } else {
            launch {
                badgePop.snapTo(0.55f)
                badgePop.animateTo(
                    targetValue = 1f,
                    animationSpec = LinenMotion.spatialSpring(
                        LinenMotion.Spatial.Micro,
                        effectiveSpeed,
                    ),
                )
            }
            if (visibility.value < 0.999f) {
                visibility.animateTo(
                    targetValue = 1f,
                    animationSpec = LinenMotion.spatialSpring(
                        LinenMotion.Spatial.Micro,
                        effectiveSpeed,
                    ),
                )
            }
        }

        // 阅读友好：短提示保持轻快节奏，长提示按字数延长停留时间
        val holdMs = maxOf(
            incoming.durationMs,
            1_500L + incoming.message.length * 42L,
        ).coerceAtMost(5_200L)
        delay(holdMs)

        if (motionOff) {
            visibility.snapTo(0f)
        } else {
            visibility.animateTo(
                targetValue = 0f,
                animationSpec = LinenMotion.Effects.exitSpec(
                    preset = effectiveSpeed,
                    spatial = LinenMotion.Spatial.Compact,
                    ratio = 0.42f,
                ),
            )
        }
        if (renderedToast?.id == incoming.id) {
            renderedToast = null
            currentOnDismiss()
        }
    }

    val current = renderedToast ?: return
    val toastInk = colors.invertedInk
    val isError = current.isError
    // 反色浮岛底色明暗相反：浅色模式为曜石黑底 + 提亮语义徽标，深色模式为珍珠白底 + 深色语义徽标（全读 Token）
    val badgeColor = if (isError) {
        if (colors.isDark) colors.danger else lerp(colors.danger, Color.White, 0.42f)
    } else {
        if (colors.isDark) colors.success else lerp(colors.success, Color.White, 0.36f)
    }
    val badgeGlyphColor = if (colors.isDark) Color.White else colors.invertedBg
    val toastShape = LinenCobaltRadius.PillShape
    val toastBackdrop = LocalGlassBackdrop.current
    val useGlassToast = toastBackdrop != null &&
        LocalGlassBlurEnabled.current &&
        !motionOff &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val toastGlassTint = colors.invertedBg
    val liveRegionMode = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = animatedBottomPadding)
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .semantics { liveRegion = liveRegionMode }
                .widthIn(max = 344.dp)
                .defaultMinSize(minHeight = 44.dp)
                .graphicsLayer {
                    val p = visibility.value
                    val clamped = p.coerceIn(0f, 1f)
                    alpha = (clamped * 1.55f).coerceIn(0f, 1f)
                    val scale = 0.90f + 0.10f * p
                    scaleX = scale
                    scaleY = scale
                    translationY = (1f - p) * 22.dp.toPx()
                }
                .then(
                    if (useGlassToast) {
                        Modifier.linenGlassSurface(
                            shape = toastShape,
                            preset = LinenGlassPreset.TOAST,
                            backdrop = toastBackdrop,
                            elevation = 12.dp,
                            tintColor = toastGlassTint,
                        )
                    } else {
                        Modifier.linenPebbleSurface(
                            shape = toastShape,
                            tone = LinenPebbleTone.HIGH_CONTRAST,
                        )
                    },
                )
                .padding(horizontal = 15.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer {
                        val s = badgePop.value
                        scaleX = s
                        scaleY = s
                    }
                    .background(badgeColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isError) LinenLineIcons.Close else LinenLineIcons.Check,
                    contentDescription = null,
                    tint = badgeGlyphColor,
                    modifier = Modifier.size(12.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = current.message,
                color = toastInk,
                style = LinenCobaltTypography.body.copy(
                    fontFamily = LinenUiFont,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val resolvedAction = currentActionLabel
            if (!resolvedAction.isNullOrBlank() && currentOnAction != null) {
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(ContinuousRoundedCornerShape(8.dp))
                        .background(toastInk.copy(alpha = 0.14f))
                        .clickable(
                            interactionSource = actionInteraction,
                            indication = null,
                            role = Role.Button,
                        ) {
                            haptics.tick()
                            currentOnAction?.invoke()
                            currentOnDismiss()
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = resolvedAction,
                        color = toastInk,
                        style = LinenCobaltTypography.countPill.copy(
                            fontFamily = LinenUiFont,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
