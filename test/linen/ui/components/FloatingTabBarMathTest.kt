package linen.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingTabBarMathTest {

    private val slotW = 246f // 82dp @3x
    private val count = 3

    @Test
    fun equalSlotGeometry_keepsEverySlotFixedAndLensStrictlyInBounds() {
        val expectedTotal = slotW * count
        for (step in 0..200) {
            val p = step / 100f
            val g = FloatingTabBarMath.computeEqualSlotGeometry(p, count, slotW)
            assertEquals(count, g.slots.size)
            assertEquals(expectedTotal, g.totalWidthPx, 1e-3f)
            assertEquals(slotW, g.lensWidthPx, 1e-3f)
            assertTrue("p=$p lensLeft >= 0", g.lensLeftPx >= -1e-4f)
            assertTrue("p=$p lensRight <= total", g.lensRightPx <= expectedTotal + 1e-4f)
            assertEquals((g.lensLeftPx + g.lensRightPx) * 0.5f, g.lensCenterPx, 1e-3f)

            for (i in 0 until count) {
                val slot = g.slots[i]
                assertEquals("slot $i left fixed", i * slotW, slot.leftPx, 1e-4f)
                assertEquals("slot $i width fixed", slotW, slot.widthPx, 1e-4f)
                assertEquals("slot $i center fixed", (i + 0.5f) * slotW, slot.centerPx, 1e-4f)
            }
        }
    }

    @Test
    fun dragProgressFromDelta_isLinearInsideAndRubberBandsOutside() {
        assertEquals(0.5f, FloatingTabBarMath.dragProgressFromDelta(0f, slotW * 0.5f, slotW, 2), 1e-4f)
        assertEquals(1.75f, FloatingTabBarMath.dragProgressFromDelta(1f, slotW * 0.75f, slotW, 2), 1e-4f)

        val leftOver = FloatingTabBarMath.dragProgressFromDelta(0f, -slotW * 2f, slotW, 2)
        assertTrue("left overscroll bounded: $leftOver", leftOver < 0f && leftOver > -FloatingTabBarMath.DRAG_MAX_OVERSCROLL_SLOTS)

        val rightOver = FloatingTabBarMath.dragProgressFromDelta(2f, slotW * 2f, slotW, 2)
        assertTrue("right overscroll bounded: $rightOver", rightOver > 2f && rightOver < 2f + FloatingTabBarMath.DRAG_MAX_OVERSCROLL_SLOTS)
    }

    @Test
    fun resolveDragTargetIndex_respectsFlingVelocityAndClampsBounds() {
        val threshold = 400f
        assertEquals(1, FloatingTabBarMath.resolveDragTargetIndex(0.2f, 650f, threshold, 2))
        assertEquals(0, FloatingTabBarMath.resolveDragTargetIndex(0.8f, -650f, threshold, 2))
        assertEquals(1, FloatingTabBarMath.resolveDragTargetIndex(0.6f, 0f, threshold, 2))
        assertEquals(0, FloatingTabBarMath.resolveDragTargetIndex(-0.2f, -900f, threshold, 2))
        assertEquals(2, FloatingTabBarMath.resolveDragTargetIndex(2.2f, 900f, threshold, 2))
    }

    @Test
    fun resolveTapIndex_mapsFixedEqualSlotsDeterministically() {
        assertEquals(0, FloatingTabBarMath.resolveTapIndex(-20f, slotW, count))
        assertEquals(0, FloatingTabBarMath.resolveTapIndex(slotW * 0.5f, slotW, count))
        assertEquals(1, FloatingTabBarMath.resolveTapIndex(slotW * 1.01f, slotW, count))
        assertEquals(2, FloatingTabBarMath.resolveTapIndex(slotW * 2.5f, slotW, count))
        assertEquals(2, FloatingTabBarMath.resolveTapIndex(slotW * 5f, slotW, count))
    }

    @Test
    fun capsuleStretchAndSquish_conserveAreaAndClampAtMax() {
        assertEquals(1f, FloatingTabBarMath.capsuleStretch(0f), 1e-5f)
        assertEquals(1f, FloatingTabBarMath.capsuleSquish(1f), 1e-5f)
        val maxS = FloatingTabBarMath.capsuleStretch(10_000f)
        assertEquals(1f + FloatingTabBarMath.MAX_STRETCH, maxS, 1e-5f)
        val squish = FloatingTabBarMath.capsuleSquish(maxS)
        assertTrue(squish in 0.9f..1f)
    }

    @Test
    fun labelRevealFromOverlap_hidesUnselectedAndRevealsSmoothlyWhenSelected() {
        assertEquals(0f, FloatingTabBarMath.labelRevealFromOverlap(0f), 1e-5f)
        assertEquals(0f, FloatingTabBarMath.labelRevealFromOverlap(0.35f), 1e-5f)
        assertTrue(FloatingTabBarMath.labelRevealFromOverlap(0.625f) in 0.4f..0.6f)
        assertEquals(1f, FloatingTabBarMath.labelRevealFromOverlap(0.90f), 1e-5f)
        assertEquals(1f, FloatingTabBarMath.labelRevealFromOverlap(1f), 1e-5f)
    }

    @Test
    fun rtlHelpers_mirrorTrackSlotAndProgressSymmetrically() {
        val total = slotW * count
        assertEquals(40f, FloatingTabBarMath.toTrackX(40f, total, isRtl = false), 1e-4f)
        assertEquals(total - 40f, FloatingTabBarMath.toTrackX(40f, total, isRtl = true), 1e-4f)
        assertEquals(40f, FloatingTabBarMath.toTrackX(FloatingTabBarMath.toTrackX(40f, total, true), total, true), 1e-4f)

        assertEquals(0, FloatingTabBarMath.visualSlotIndex(0, count, isRtl = false))
        assertEquals(2, FloatingTabBarMath.visualSlotIndex(0, count, isRtl = true))
        assertEquals(1, FloatingTabBarMath.visualSlotIndex(1, count, isRtl = true))
        assertEquals(0, FloatingTabBarMath.visualSlotIndex(2, count, isRtl = true))

        assertEquals(0.4f, FloatingTabBarMath.visualProgress(0.4f, count, isRtl = false), 1e-5f)
        assertEquals(1.6f, FloatingTabBarMath.visualProgress(0.4f, count, isRtl = true), 1e-5f)
        assertEquals(0f, FloatingTabBarMath.visualProgress(0.5f, 1, isRtl = true), 1e-5f)
    }

    @Test
    fun clampedPillBounds_alwaysStayStrictlyInsideInnerTrackAndCenteredVertically() {
        val trackW = slotW * count
        val trackH = 132f // 44dp @3x
        val centers = listOf(-40f, 0f, slotW * 0.5f, trackW * 0.5f, trackW - slotW * 0.5f, trackW, trackW + 40f)
        val scaleXs = listOf(0.8f, 0.975f, 1.0f, 1.065f, 1.11f, 1.3f)
        val scaleYs = listOf(0.8f, 0.95f, 1.0f, 1.065f, 1.2f)

        for (c in centers) {
            for (sx in scaleXs) {
                for (sy in scaleYs) {
                    val b = FloatingTabBarMath.computeClampedPillBounds(
                        lensCenterPx = c,
                        lensWidthPx = slotW,
                        trackWidthPx = trackW,
                        trackHeightPx = trackH,
                        scaleX = sx,
                        scaleY = sy,
                    )
                    assertTrue("left >= 0 for c=$c sx=$sx: ${b.leftPx}", b.leftPx >= -1e-4f)
                    assertTrue("right <= trackW for c=$c sx=$sx: ${b.rightPx}", b.rightPx <= trackW + 1e-4f)
                    assertTrue("top >= 0 for sy=$sy: ${b.topPx}", b.topPx >= -1e-4f)
                    assertTrue("bottom <= trackH for sy=$sy: ${b.bottomPx}", b.bottomPx <= trackH + 1e-4f)
                    assertEquals(
                        "vertically centered for sy=$sy",
                        b.topPx,
                        trackH - b.bottomPx,
                        1e-3f,
                    )
                }
            }
        }
    }
}
