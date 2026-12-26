package linen.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinenTabPagerTransitionTest {

    @Test
    fun `centered page stays at full scale full alpha and zero drop`() {
        val frame = computeTabPagerTransitionFrame(pagePosition = 1f, page = 1)
        assertEquals(1f, frame.scale, 1e-6f)
        assertEquals(1f, frame.alpha, 1e-6f)
        assertEquals(0f, frame.translationYDp, 1e-6f)
    }

    @Test
    fun `adjacent pages settle cleanly to min scale min alpha and max drop`() {
        val left = computeTabPagerTransitionFrame(pagePosition = 1f, page = 0)
        val right = computeTabPagerTransitionFrame(pagePosition = 1f, page = 2)
        assertEquals(0.935f, left.scale, 1e-6f)
        assertEquals(0.35f, left.alpha, 1e-6f)
        assertEquals(14f, left.translationYDp, 1e-6f)
        assertEquals(left, right)
    }

    @Test
    fun `midpoint uses symmetric smoothstep and non finite input falls back safely`() {
        val mid = computeTabPagerTransitionFrame(pagePosition = 0.5f, page = 0)
        assertEquals((0.935f + 1f) * 0.5f, mid.scale, 1e-5f)
        assertEquals((0.35f + 1f) * 0.5f, mid.alpha, 1e-5f)
        assertEquals(7f, mid.translationYDp, 1e-5f)

        val nan = computeTabPagerTransitionFrame(pagePosition = Float.NaN, page = 0)
        assertEquals(1f, nan.scale, 0f)
        assertEquals(1f, nan.alpha, 0f)
        assertEquals(0f, nan.translationYDp, 0f)

        val far = computeTabPagerTransitionFrame(pagePosition = 5f, page = 0)
        assertTrue(far.scale == 0.935f && far.alpha == 0.35f && far.translationYDp == 14f)
    }
}
