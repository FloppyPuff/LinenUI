package linen.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenMotion
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion

/**
 * 悬浮返回胶囊共享组件（「回到今日」/「回到本周」同一套样式与出入场）：
 * - 浅色白底细描边 + 6dp 极轻弥散阴影，深色炭灰卡片面 + 同色细描边，权重明确弱于底栏实心墨丸；
 * - 出现：淡入 + `0.92 → 1` 轻缩放 + 自下方 8dp 轻盈浮起；
 * - 消失：淡出 + `1 → 0.92` 收束 + 向右下 8dp 轻沉收起；
 * - 系统「移除动画」开启时退化为纯淡入淡出。
 */
@Composable
fun LinenFloatingReturnCapsule(
    visible: Boolean,
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = rememberReducedMotion()
    val density = LocalDensity.current
    val driftPx = with(density) { 8.dp.roundToPx() }
    val fabShape = CircleShape
    val useGlass = LocalGlassBackdrop.current != null &&
        LocalGlassBlurEnabled.current &&
        LocalGlassButtonsEnabled.current &&
        !motionOff &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // 启用背景模糊时切换为实时液态玻璃胶囊；降级态沿用既有卵石浮岛
    val surfaceModifier = if (useGlass) {
        Modifier.linenGlassSurface(
            shape = fabShape,
            preset = LinenGlassPreset.FLOATING_CAPSULE,
            elevation = 10.dp,
        )
    } else {
        Modifier
            .then(
                if (colors.isDark) {
                    Modifier.shadow(
                        elevation = 8.dp,
                        shape = fabShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.34f),
                        spotColor = Color.Black.copy(alpha = 0.42f),
                    )
                } else {
                    Modifier
                },
            )
            .linenPebbleSurface(shape = fabShape, tone = LinenPebbleTone.ELEVATED)
    }

    val enter = if (motionOff) {
        EnterTransition.None
    } else {
        fadeIn(
            LinenMotion.Effects.enterSpec(
                preset = effectiveSpeed,
                spatial = LinenMotion.Spatial.Compact,
                ratio = 0.42f,
            ),
        ) + scaleIn(
            animationSpec = LinenMotion.spatialSpec(LinenMotion.Spatial.Compact, effectiveSpeed),
            initialScale = 0.92f,
        ) + slideInVertically(
            animationSpec = LinenMotion.spatialSpecIntOffset(LinenMotion.Spatial.Compact, effectiveSpeed),
        ) { driftPx }
    }
    val exit = if (motionOff) {
        ExitTransition.None
    } else {
        fadeOut(
            LinenMotion.Effects.exitSpec(
                preset = effectiveSpeed,
                spatial = LinenMotion.Spatial.Compact,
                ratio = 0.36f,
            ),
        ) + scaleOut(
            animationSpec = LinenMotion.spatialSpec(LinenMotion.Spatial.Compact, effectiveSpeed),
            targetScale = 0.92f,
        ) + slideOutVertically(
            animationSpec = LinenMotion.spatialSpecIntOffset(LinenMotion.Spatial.Compact, effectiveSpeed),
        ) { driftPx } + slideOutHorizontally(
            animationSpec = LinenMotion.spatialSpecIntOffset(LinenMotion.Spatial.Compact, effectiveSpeed),
        ) { driftPx }
    }

    AnimatedVisibility(
        visible = visible,
        enter = enter,
        exit = exit,
        modifier = modifier,
    ) {
        JellyInteractive(
            spec = JellyTouchSpec.TopBarCapsule,
            shape = fabShape,
            luminousOverlayColor = colors.bgPressed.copy(alpha = 0.55f),
            luminousRimColor = colors.borderControl,
            onClick = onClick,
            modifier = Modifier.defaultMinSize(minHeight = 42.dp),
            surfaceModifier = surfaceModifier,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            hapticOnPress = false,
            hapticOnClick = true,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = text,
                    color = colors.ink,
                    style = LinenCobaltTypography.action.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }
}
