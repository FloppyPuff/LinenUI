package linen.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class JellyPhysicsTest {

    @Test
    fun `rubberBand is monotonic odd function bounded strictly by maxOffset`() {
        assertEquals(0f, JellyPhysics.rubberBand(0f, maxOffsetPx = 30f, dampingFactorPx = 90f), 1e-6f)

        val small = JellyPhysics.rubberBand(20f, 30f, 90f)
        val medium = JellyPhysics.rubberBand(90f, 30f, 90f)
        val huge = JellyPhysics.rubberBand(2000f, 30f, 90f)
        val negHuge = JellyPhysics.rubberBand(-2000f, 30f, 90f)

        assertTrue(small > 0f && small < medium && medium < huge)
        assertTrue(huge <= 30f)
        assertEquals(-huge, negHuge, 1e-5f)
    }

    @Test
    fun `circular stretch conserves exact area across 360 degree drag directions`() {
        val right = JellyPhysics.computeDirectionalStretch(
            dx = 30f,
            dy = 0f,
            maxOffsetPx = 30f,
            maxStretch = 0.14f,
            areaMode = JellyAreaMode.CIRCULAR,
        )
        assertEquals(0f, right.angleDegrees, 1e-3f)
        assertEquals(1.14f, right.scaleAlong, 1e-4f)
        assertEquals(1f, right.scaleAlong * right.scalePerp, 1e-4f)

        val diag = JellyPhysics.computeDirectionalStretch(
            dx = -15f,
            dy = 15f,
            maxOffsetPx = 30f,
            maxStretch = 0.14f,
            areaMode = JellyAreaMode.CIRCULAR,
        )
        assertEquals(135f, diag.angleDegrees, 1e-3f)
        assertEquals(1f, diag.scaleAlong * diag.scalePerp, 1e-4f)
    }

    @Test
    fun `text capsule stretch uses square-root perpendicular squash to protect text legibility`() {
        val stretch = JellyPhysics.computeDirectionalStretch(
            dx = 15f,
            dy = 0f,
            maxOffsetPx = 15f,
            maxStretch = 0.07f,
            areaMode = JellyAreaMode.TEXT_CAPSULE,
        )
        assertEquals(1.07f, stretch.scaleAlong, 1e-4f)
        assertEquals(1f / sqrt(1.07f), stretch.scalePerp, 1e-4f)
        assertTrue(stretch.scalePerp > 1f / 1.07f)
    }

    @Test
    fun `isWithinHitSlop honors 24dp expanded buffer and cancels outside clicks`() {
        assertTrue(JellyPhysics.isWithinHitSlop(50f, 20f, width = 100f, height = 40f, slopPx = 24f))
        assertTrue(JellyPhysics.isWithinHitSlop(-24f, 64f, width = 100f, height = 40f, slopPx = 24f))
        assertFalse(JellyPhysics.isWithinHitSlop(-25f, 20f, width = 100f, height = 40f, slopPx = 24f))
        assertFalse(JellyPhysics.isWithinHitSlop(50f, 65f, width = 100f, height = 40f, slopPx = 24f))
    }

    @Test
    fun `tab velocity stretch scales smoothly between rest and subtle peak 1_045x by 0_97y`() {
        val (restX, restY) = JellyPhysics.computeTabVelocityStretch(0f)
        assertEquals(1f, restX, 1e-5f)
        assertEquals(1f, restY, 1e-5f)

        val (peakX, peakY) = JellyPhysics.computeTabVelocityStretch(1.5f)
        assertEquals(1.045f, peakX, 1e-5f)
        assertEquals(0.97f, peakY, 1e-5f)
    }

    @Test
    fun `normalizeExpandWeights conserves total bar width across overshoot and rapid switches`() {
        val out = FloatArray(3)
        // 模拟快速连点过程中某一项过冲 > 1 且另一项微负
        JellyPhysics.normalizeExpandWeights(floatArrayOf(0.42f, -0.05f, 1.08f), out)
        assertEquals(1f, out[0] + out[1] + out[2], 1e-5f)
        assertEquals(0f, out[1], 1e-5f)
        assertTrue(out[2] > out[0])

        // 全零兜底不除零、总和仍恒为 1
        JellyPhysics.normalizeExpandWeights(floatArrayOf(0f, 0f, 0f), out)
        assertEquals(1f, out[0] + out[1] + out[2], 1e-5f)
    }

    @Test
    fun `computeExpandTextAlpha stays hidden below 45 percent and fades in cleanly before full expand`() {
        assertEquals(0f, JellyPhysics.computeExpandTextAlpha(0f), 1e-5f)
        assertEquals(0f, JellyPhysics.computeExpandTextAlpha(0.45f), 1e-5f)
        val mid = JellyPhysics.computeExpandTextAlpha(0.65f)
        assertTrue(mid in 0.45f..0.55f)
        assertEquals(1f, JellyPhysics.computeExpandTextAlpha(0.90f), 1e-5f)
        assertEquals(1f, JellyPhysics.computeExpandTextAlpha(1.0f), 1e-5f)
    }
}
