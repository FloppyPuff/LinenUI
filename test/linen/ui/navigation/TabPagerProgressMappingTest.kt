package linen.ui.navigation

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabPagerProgressMappingTest {

    @Test
    fun `maps continuous progress to legal pager page and offset fraction`() {
        val cases = listOf(0f, 0.4f, 0.5f, 0.6f, 1f, 1.5f, 2f)
        for (progress in cases) {
            val (page, offset) = mapContinuousProgressToPager(progress, pageCount = 3)
            assertTrue("p=$progress page=$page in range", page in 0..2)
            assertTrue(
                "p=$progress offset=$offset must be within [-0.5, 0.5]",
                offset in -0.5f..0.5f,
            )
            assertEquals(
                "p=$progress page+offset must restore clamped progress",
                progress,
                page + offset,
                1e-6f,
            )
        }
    }

    @Test
    fun `half page boundary rounds up with negative half offset`() {
        val (pageHalf, offsetHalf) = mapContinuousProgressToPager(0.5f, pageCount = 3)
        assertEquals(1, pageHalf)
        assertEquals(-0.5f, offsetHalf, 0f)

        val (pageOneHalf, offsetOneHalf) = mapContinuousProgressToPager(1.5f, pageCount = 3)
        assertEquals(2, pageOneHalf)
        assertEquals(-0.5f, offsetOneHalf, 0f)
    }

    @Test
    fun `out of range rubber band input clamps to boundary pages`() {
        val negative = mapContinuousProgressToPager(-0.35f, pageCount = 3)
        assertEquals(0, negative.first)
        assertEquals(0f, negative.second, 0f)

        val overflow = mapContinuousProgressToPager(2.4f, pageCount = 3)
        assertEquals(2, overflow.first)
        assertEquals(0f, overflow.second, 0f)

        val huge = mapContinuousProgressToPager(99f, pageCount = 3)
        assertEquals(2, huge.first)
        assertEquals(0f, huge.second, 0f)
        assertTrue(abs(huge.second) <= 0.5f)
    }

    @Test
    fun `degenerate page count and NaN are safe`() {
        assertEquals(0 to 0f, mapContinuousProgressToPager(1.3f, pageCount = 1))
        assertEquals(0 to 0f, mapContinuousProgressToPager(1.3f, pageCount = 0))
        assertEquals(0 to 0f, mapContinuousProgressToPager(1.3f, pageCount = -2))
        assertEquals(0 to 0f, mapContinuousProgressToPager(Float.NaN, pageCount = 3))
        assertEquals(2 to 0f, mapContinuousProgressToPager(Float.POSITIVE_INFINITY, pageCount = 3))
        assertEquals(0 to 0f, mapContinuousProgressToPager(Float.NEGATIVE_INFINITY, pageCount = 3))
    }
}
