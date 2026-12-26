package linen.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import linen.ui.theme.LinenColorScheme
import linen.ui.theme.resolveLinenColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabDockGeometrySyncTest {

    private val slotWidth = 246f // 82dp @3x
    private val count = 3

    private fun compositeOver(fg: Color, bg: Color): Color {
        val a = fg.alpha.coerceIn(0f, 1f)
        return Color(
            red = fg.red * a + bg.red * (1f - a),
            green = fg.green * a + bg.green * (1f - a),
            blue = fg.blue * a + bg.blue * (1f - a),
            alpha = 1f,
        )
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = fg.luminance().toDouble()
        val l2 = bg.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    @Test
    fun `rest progress aligns lens exactly with selected equal slot`() {
        for (i in 0 until count) {
            val g = FloatingTabBarMath.computeEqualSlotGeometry(i.toFloat(), count, slotWidth)
            val slot = g.slots[i]
            assertEquals(slot.leftPx, g.lensLeftPx, 0.01f)
            assertEquals(slot.leftPx + slot.widthPx, g.lensRightPx, 0.01f)
            assertEquals(slot.centerPx, g.lensCenterPx, 0.01f)

            val selfOverlap = FloatingTabBarMath.itemOverlapRatio(slot.centerPx, 32f, g.lensLeftPx, g.lensRightPx)
            assertEquals(1f, selfOverlap, 1e-5f)
            for (j in 0 until count) {
                if (j != i) {
                    val otherOverlap = FloatingTabBarMath.itemOverlapRatio(
                        g.slots[j].centerPx,
                        32f,
                        g.lensLeftPx,
                        g.lensRightPx,
                    )
                    assertEquals(0f, otherOverlap, 1e-5f)
                }
            }
        }
    }

    @Test
    fun `item overlap ratio boundary values are clamped`() {
        assertEquals(0f, FloatingTabBarMath.itemOverlapRatio(0f, 10f, 20f, 40f), 0f)
        assertEquals(1f, FloatingTabBarMath.itemOverlapRatio(30f, 10f, 20f, 40f), 0f)
        assertEquals(0.5f, FloatingTabBarMath.itemOverlapRatio(10f, 10f, 10f, 30f), 1e-5f)
        assertEquals(1f, FloatingTabBarMath.itemOverlapRatio(20f, 10f, 0f, 40f), 0f)
        assertEquals(0f, FloatingTabBarMath.itemOverlapRatio(10f, 10f, 20f, 20f), 0f)
        assertEquals(0f, FloatingTabBarMath.itemOverlapRatio(10f, 0f, 0f, 20f), 0f)
    }

    @Test
    fun `soft solid pill indicator palette maintains AA contrast across all four schemes`() {
        for (scheme in LinenColorScheme.entries) {
            for (isDark in listOf(false, true)) {
                val colors = resolveLinenColors(scheme, isDark)
                val palette = resolveLiquidTabLensPalette(colors)
                val tag = "${scheme.name}/${if (isDark) "dark" else "light"}"

                val dockBg = compositeOver(colors.tabBarSurfaceTop, colors.paper)
                val restComposite = compositeOver(palette.indicatorFill, dockBg)
                val activeComposite = compositeOver(palette.indicatorActiveFill, dockBg)

                val restContrast = contrastRatio(palette.activeContent, restComposite)
                val activeContrast = contrastRatio(palette.activeContent, activeComposite)
                assertTrue("$tag active/rest contrast too low: $restContrast", restContrast >= 4.5)
                assertTrue("$tag active/pressed contrast too low: $activeContrast", activeContrast >= 4.5)
                assertTrue("$tag rest fill must stay subtle translucent mist", palette.indicatorFill.alpha in 0.06f..0.20f)
                assertTrue(
                    "$tag pressed fill must be slightly richer than rest",
                    palette.indicatorActiveFill.alpha > palette.indicatorFill.alpha,
                )
            }
        }
    }
}
