package linen.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.runtime.DisposableEffect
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

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private fun buildLinenMaterialTypography(typography: LinenTypography): Typography = Typography(
    displayLarge = typography.heroFigure,
    displayMedium = typography.statFigure,
    displaySmall = typography.largeTitle,
    headlineLarge = typography.largeTitle,
    headlineMedium = typography.sectionHead,
    headlineSmall = typography.cardTitle,
    titleLarge = typography.cardTitle,
    titleMedium = typography.optionTitle,
    titleSmall = typography.rowLabel,
    bodyLarge = typography.rowLabel,
    bodyMedium = typography.body,
    bodySmall = typography.rowSub,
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
 * 1. 支持「系统级经典 / 北欧圣诞」两套明暗配色体系与 `跟随系统 / 浅色 / 深色` 三档外观模式；
 * 2. `LocalOverscrollFactory provides null` 保持 120Hz 零 Stretch FBO 开销；
 * 3. 联动全局触感反馈、实时玻璃开关与动画速度档位；
 * 4. 可通过 [updateSystemBars] 控制是否同步宿主 Activity 状态栏/导航栏与窗口底色（子树预览可传 `false`）。
 */
@Composable
fun LinenCobaltTheme(
    themeMode: LinenThemeMode = LinenThemeMode.SYSTEM,
    colorScheme: LinenColorScheme = LinenColorScheme.CLASSIC,
    displayFont: LinenDisplayFont = LinenDisplayFont.Default,
    hapticsEnabled: Boolean = true,
    motionSpeed: MotionSpeedPreset = MotionSpeedPreset.SMOOTH,
    glassBlurEnabled: Boolean = true,
    glassButtonsEnabled: Boolean = true,
    updateSystemBars: Boolean = true,
    strings: LinenStrings = LinenStrings.Chinese,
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
                primary = colors.cobaltFill,
                onPrimary = colors.onCobalt,
                primaryContainer = colors.cobaltSoft,
                onPrimaryContainer = colors.cobalt,
                secondary = colors.cardActionAccentFg,
                onSecondary = colors.onCobalt,
                secondaryContainer = colors.well,
                onSecondaryContainer = colors.ink,
                tertiary = colors.success,
                onTertiary = colors.onCobalt,
                background = colors.paper,
                onBackground = colors.ink,
                surface = colors.card,
                onSurface = colors.ink,
                surfaceVariant = colors.well,
                onSurfaceVariant = colors.secondary,
                surfaceContainerLowest = colors.paper,
                surfaceContainerLow = colors.card,
                surfaceContainer = colors.card,
                surfaceContainerHigh = colors.well,
                surfaceContainerHighest = colors.bgPressed,
                outline = colors.borderControl,
                outlineVariant = colors.hairline,
                error = colors.danger,
                onError = colors.onCobalt,
                errorContainer = colors.dangerSoft,
                onErrorContainer = colors.danger,
            )
        } else {
            lightColorScheme(
                primary = colors.cobalt,
                onPrimary = colors.onCobalt,
                primaryContainer = colors.cobaltSoft,
                onPrimaryContainer = colors.cobalt,
                secondary = colors.cardActionAccentFg,
                onSecondary = colors.onCobalt,
                secondaryContainer = colors.well,
                onSecondaryContainer = colors.ink,
                tertiary = colors.success,
                onTertiary = colors.onCobalt,
                background = colors.paper,
                onBackground = colors.ink,
                surface = colors.card,
                onSurface = colors.ink,
                surfaceVariant = colors.well,
                onSurfaceVariant = colors.secondary,
                surfaceContainerLowest = colors.card,
                surfaceContainerLow = colors.paper,
                surfaceContainer = colors.well,
                surfaceContainerHigh = colors.bgPressed,
                surfaceContainerHighest = colors.borderControl,
                outline = colors.borderControl,
                outlineVariant = colors.hairline,
                error = colors.danger,
                onError = colors.onCobalt,
                errorContainer = colors.dangerSoft,
                onErrorContainer = colors.danger,
            )
        }
    }

    val view = LocalView.current
    if (updateSystemBars && !view.isInEditMode) {
        // 仅在 view / 明暗 / 画布底色变化时同步窗口栏与背景，避免无关重组重复分配 ColorDrawable
        DisposableEffect(view, dark, colors.paper) {
            val window = view.context.findActivity()?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
                window.setBackgroundDrawable(ColorDrawable(colors.paper.toArgb()))
            }
            onDispose {}
        }
    }

    CompositionLocalProvider(
        LocalLinenColors provides colors,
        LocalColorScheme provides colorScheme,
        LocalDarkTheme provides dark,
        LocalDisplayFontFamily provides displayFontFamily,
        LocalLinenTypography provides typography,
        LocalLinenStrings provides strings,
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
