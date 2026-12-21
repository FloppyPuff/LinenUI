package linen.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinenProgressMathTest {

    @Test
    fun `clampProgress handles out-of-range and non-finite inputs`() {
        assertEquals(0f, LinenProgressMath.clampProgress(-0.5f), 0f)
        assertEquals(1f, LinenProgressMath.clampProgress(1.8f), 0f)
        assertEquals(0f, LinenProgressMath.clampProgress(Float.NaN), 0f)
        assertEquals(0f, LinenProgressMath.clampProgress(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0.42f, LinenProgressMath.clampProgress(0.42f), 0.0001f)
    }

    @Test
    fun `indeterminateSpan stays strictly inside unit interval`() {
        val (s0, e0) = LinenProgressMath.indeterminateSpan(0f)
        assertEquals(0f, s0, 0f)
        assertEquals(0f, e0, 0f)

        val (sm, em) = LinenProgressMath.indeterminateSpan(0.5f)
        assertTrue(sm in 0f..1f && em in 0f..1f && em > sm)

        val (s1, e1) = LinenProgressMath.indeterminateSpan(1f)
        assertEquals(1f, s1, 0.0001f)
        assertEquals(1f, e1, 0.0001f)
    }
}
