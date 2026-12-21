package linen.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 路线 B 极简深墨 Tab Dock Token 验收：
 * - 6 套色票（3 主题 × 浅/深）选中胶囊图文对比度 >= 7:1；
 * - 未选中图标合成到外层容器后对比度 >= 3:1（非文字图标可读性）；
 * - 深色主题共享的 `anchorGrad*`（CTA / Hero 珍珠白锚点）保持高亮不被 Tab 栏配色误伤。
 */
class TabDockPaletteTest {

    private fun linearize(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)

    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = relativeLuminance(a)
        val l2 = relativeLuminance(b)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun compositeOver(foreground: Color, background: Color): Color {
        val alpha = foreground.alpha.coerceIn(0f, 1f)
        return Color(
            red = foreground.red * alpha + background.red * (1f - alpha),
            green = foreground.green * alpha + background.green * (1f - alpha),
            blue = foreground.blue * alpha + background.blue * (1f - alpha),
            alpha = 1f,
        )
    }

    @Test
    fun `tab dock foregrounds and borders meet contrast across all palettes`() {
        for (scheme in LinenColorScheme.entries) {
            for (isDark in listOf(false, true)) {
                val colors = resolveLinenColors(scheme, isDark)
                val label = "$scheme/${if (isDark) "dark" else "light"}"

                val selectedTopContrast = contrastRatio(colors.tabSelectedFg, colors.tabDockSelectedTop)
                val selectedBottomContrast = contrastRatio(colors.tabSelectedFg, colors.tabDockSelectedBottom)
                assertTrue(
                    "$label selected top contrast=$selectedTopContrast must be >= 7",
                    selectedTopContrast >= 7.0,
                )
                assertTrue(
                    "$label selected bottom contrast=$selectedBottomContrast must be >= 7",
                    selectedBottomContrast >= 7.0,
                )

                val surface = compositeOver(colors.tabBarSurfaceTop, colors.paper)
                val unselectedComposite = compositeOver(colors.tabUnselectedFg, surface)
                val unselectedContrast = contrastRatio(unselectedComposite, surface)
                assertTrue(
                    "$label unselected contrast=$unselectedContrast must be >= 3",
                    unselectedContrast >= 3.0,
                )

                assertTrue("$label dock border must be visible", colors.tabDockBorder.alpha >= 0.08f)
                assertTrue(
                    "$label selected rim alpha=${colors.tabDockSelectedRim.alpha} out of range",
                    colors.tabDockSelectedRim.alpha in 0.10f..0.18f,
                )
                assertTrue("$label selected capsule must be opaque", colors.tabDockSelectedTop.alpha == 1f)
                assertTrue("$label selected capsule must be opaque", colors.tabDockSelectedBottom.alpha == 1f)

                if (isDark) {
                    // 共享高反差锚点（深色 CTA/Hero 珍珠白）应保持原样
                    assertTrue(
                        "$label shared anchorGradTop should remain bright for CTAs",
                        relativeLuminance(colors.anchorGradTop) > 0.6,
                    )
                    assertEquals("$label dark rim top alpha", 0.15f, colors.tabDockSelectedRim.alpha, 0.001f)
                }
                if (scheme == LinenColorScheme.PURE_MONO && !isDark) {
                    assertEquals(Color(0xFFFFFFFF), colors.tabBarSurfaceTop)
                    assertEquals(Color(0xFFE2E8F0), colors.tabDockBorder)
                }
            }
        }
    }
}
