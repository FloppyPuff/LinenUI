package linen.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * 全站 4 套主题色票 × 12 套卡片色盘 WCAG 2.1 相对亮度对比度回归守护。
 */
class PaletteContrastTest {

    private fun linearize(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)

    private fun blend(fg: Color, bg: Color): Color {
        val a = fg.alpha
        return Color(
            red = fg.red * a + bg.red * (1f - a),
            green = fg.green * a + bg.green * (1f - a),
            blue = fg.blue * a + bg.blue * (1f - a),
            alpha = 1f,
        )
    }

    private fun contrast(fg: Color, bg: Color): Double {
        val effectiveFg = if (fg.alpha < 1f) blend(fg, bg) else fg
        val l1 = relativeLuminance(effectiveFg)
        val l2 = relativeLuminance(bg)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun assertContrastAtLeast(label: String, fg: Color, bg: Color, minRatio: Double) {
        val ratio = contrast(fg, bg)
        assertTrue(
            "$label contrast was %.2f:1 (required >= %.2f:1)".format(ratio, minRatio),
            ratio >= minRatio,
        )
    }

    @Test
    fun `all four theme palettes pass WCAG AA contrast for text, accents, and semantics`() {
        for (scheme in LinenColorScheme.entries) {
            for (isDark in listOf(false, true)) {
                val c = resolveLinenColors(scheme = scheme, isDark = isDark)
                val tag = "${scheme.name}/${if (isDark) "dark" else "light"}"

                assertContrastAtLeast("$tag ink/paper", c.ink, c.paper, 4.5)
                assertContrastAtLeast("$tag ink/card", c.ink, c.card, 4.5)
                assertContrastAtLeast("$tag secondary/paper", c.secondary, c.paper, 4.5)
                assertContrastAtLeast("$tag secondary/card", c.secondary, c.card, 4.5)
                assertContrastAtLeast("$tag tertiary/paper", c.tertiary, c.paper, 3.0)
                assertContrastAtLeast("$tag tertiary/card", c.tertiary, c.card, 3.0)
                assertContrastAtLeast("$tag onCobalt/cobaltFill", c.onCobalt, c.cobaltFill, 4.5)
                assertContrastAtLeast("$tag invertedInk/invertedBg", c.invertedInk, c.invertedBg, 4.5)
                assertContrastAtLeast("$tag cardActionNeutral", c.cardActionNeutralFg, c.cardActionNeutralBg, 4.5)
                assertContrastAtLeast("$tag cardActionAccent", c.cardActionAccentFg, c.cardActionAccentBg, 4.5)

                assertContrastAtLeast("$tag danger/card", c.danger, c.card, 4.5)
                assertContrastAtLeast("$tag danger/dangerSoft", c.danger, blend(c.dangerSoft, c.card), 4.5)
                assertContrastAtLeast("$tag success/card", c.success, c.card, 4.5)
                assertContrastAtLeast("$tag warning/card", c.warning, c.card, 4.5)

                assertContrastAtLeast("$tag switchOnThumb/switchOnTrack", c.switchOnThumb, c.switchOnTrack, 4.5)
            }
        }
    }

    @Test
    fun `all twelve card palette presets pass AA contrast for titles and subtitles`() {
        for (scheme in listOf(LinenColorScheme.CLASSIC, LinenColorScheme.CHRISTMAS)) {
            for (isDark in listOf(false, true)) {
                val baseColors = resolveLinenColors(scheme = scheme, isDark = isDark)
                for (hex in LinenCardPalette.presetHexColors) {
                    val style = LinenCardPalette.resolveCardStyle(
                        colorHex = hex,
                        isDark = isDark,
                        cardAlpha = 1f,
                        scheme = scheme,
                    )
                    val tag = "${scheme.name}/${if (isDark) "dark" else "light"}/$hex"
                    val effectiveBg = blend(style.container, baseColors.paper)
                    assertContrastAtLeast("$tag title", style.titleColor, effectiveBg, 4.5)
                    assertContrastAtLeast("$tag subtitle", style.subtitleColor, effectiveBg, 4.5)
                }
            }
        }
    }

    @Test
    fun `color scheme accent previews match resolved palette tokens and classic invariants hold`() {
        assertTrue(LinenColorScheme.CLASSIC.darkAccentPreview == ClassicDarkColors.cobalt)
        assertTrue(LinenColorScheme.CHRISTMAS.darkAccentPreview == ChristmasDarkColors.cobalt)
        assertTrue(LinenColorScheme.CLASSIC.lightAccentPreview == ClassicLightColors.cobalt)
        assertTrue(LinenColorScheme.CHRISTMAS.lightAccentPreview == ChristmasLightColors.cobalt)

        // 系统级经典配色不变量：浅色 iOS/ColorOS 分组灰无阴影浮卡；深色 OLED 纯黑画布
        assertTrue(!ClassicLightColors.lightCardHasShadow)
        assertTrue(!ClassicDarkColors.lightCardHasShadow)
        assertTrue(ClassicLightColors.paper == Color(0xFFF2F2F7))
        assertTrue(ClassicDarkColors.paper == Color(0xFF000000))
    }
}
