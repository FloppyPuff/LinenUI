package linen.ui.theme

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import linen.ui.components.LocalGlassBlurEnabled
import linen.ui.components.LocalGlassButtonsEnabled
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.haptics.rememberLinenHapticController
import linen.ui.motion.LocalMotionSpeedPreset
import linen.ui.motion.MotionSpeedPreset

enum class LinenThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

private fun buildLinenMaterialTypography(typography: LinenTypography): Typography = Typography(
    displayLarge = typography.heroFigure,
    headlineLarge = typography.largeTitle,
    headlineMedium = typography.sectionHead,
    titleLarge = typography.cardTitle,
    titleMedium = typography.optionTitle,
    bodyLarge = typography.rowLabel,
    bodyMedium = typography.body,
    labelLarge = typography.action,
    labelMedium = typography.countPill,
    labelSmall = typography.caption,
)

/**
 * 将 Material3 默认 Shape 阶梯统一映射到 Linen 连续圆角体系，
 * 兜底原生 Material3 组件，避免出现默认标准圆角残留。
 */
private val LinenMaterialShapes = Shapes(
    extraSmall = ContinuousRoundedCornerShape(8.dp),
    small = LinenCobaltRadius.ControlShape,
    medium = ContinuousRoundedCornerShape(16.dp),
    large = ContinuousRoundedCornerShape(20.dp),
    extraLarge = LinenCobaltRadius.DialogShape,
)

@Composable
fun resolveDarkTheme(themeMode: LinenThemeMode): Boolean {
    val systemDark = isSystemInDarkTheme()
    return when (themeMode) {
        LinenThemeMode.SYSTEM -> systemDark
        LinenThemeMode.LIGHT -> false
        LinenThemeMode.DARK -> true
    }
}

/**
 * LinenUI 全局主题容器：
 * 1. 支持「柔光雾紫 / 极简黑白」双套明暗配色体系与 `跟随系统 / 浅色 / 深色` 三档外观模式；
 * 2. `LocalOverscrollFactory provides null` 保持 120Hz 零 Stretch FBO 开销；
 * 3. 联动全局触感反馈与动画速度档位。
 */
@Composable
fun LinenCobaltTheme(
    themeMode: LinenThemeMode = LinenThemeMode.SYSTEM,
    colorScheme: LinenColorScheme = LinenColorScheme.SOFT_BENTO,
    displayFont: LinenDisplayFont = LinenDisplayFont.Default,
    hapticsEnabled: Boolean = true,
    motionSpeed: MotionSpeedPreset = MotionSpeedPreset.SMOOTH,
    glassBlurEnabled: Boolean = true,
    glassButtonsEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = resolveDarkTheme(themeMode)
    val colors = resolveLinenColors(scheme = colorScheme, isDark = dark)
    val displayFontFamily = remember(displayFont) { resolveDisplayFontFamily(displayFont) }
    val typography = remember(displayFont) { resolveLinenTypography(displayFont) }
    val materialTypography = remember(typography) { buildLinenMaterialTypography(typography) }

    val reducedMotion = observeReducedMotionState()
    val haptics = rememberLinenHapticController(enabled = hapticsEnabled)

    val materialColorScheme = remember(dark, colors) {
        if (dark) {
            darkColorScheme(
                primary = colors.cobalt,
                onPrimary = colors.onCobalt,
                background = colors.paper,
                onBackground = colors.ink,
                surface = colors.card,
                onSurface = colors.ink,
                surfaceVariant = colors.well,
                onSurfaceVariant = colors.secondary,
                outline = colors.hairline,
                error = colors.danger,
            )
        } else {
            lightColorScheme(
                primary = colors.cobalt,
                onPrimary = colors.onCobalt,
                background = colors.paper,
                onBackground = colors.ink,
                surface = colors.card,
                onSurface = colors.ink,
                surfaceVariant = colors.well,
                onSurfaceVariant = colors.secondary,
                outline = colors.hairline,
                error = colors.danger,
            )
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(view, dark, colors.paper) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
            window.setBackgroundDrawable(ColorDrawable(colors.paper.toArgb()))
        }
    }

    CompositionLocalProvider(
        LocalLinenColors provides colors,
        LocalColorScheme provides colorScheme,
        LocalDarkTheme provides dark,
        LocalDisplayFontFamily provides displayFontFamily,
        LocalLinenTypography provides typography,
        LocalReducedMotion provides reducedMotion,
        LocalMotionSpeedPreset provides motionSpeed,
        LocalGlassBlurEnabled provides glassBlurEnabled,
        LocalGlassButtonsEnabled provides glassButtonsEnabled,
        LocalLinenHaptics provides haptics,
        LocalOverscrollFactory provides null,
    ) {
        MaterialTheme(
            colorScheme = materialColorScheme,
            typography = materialTypography,
            shapes = LinenMaterialShapes,
            content = content,
        )
    }
}
