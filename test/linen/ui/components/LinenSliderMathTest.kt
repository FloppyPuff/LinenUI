package linen.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinenSliderMathTest {

    private val range = 0f..1f

    @Test
    fun `fraction clamps below range above range and degenerate span`() {
        assertEquals(0f, sliderFractionOf(-0.5f, range), 0f)
        assertEquals(1f, sliderFractionOf(1.5f, range), 0f)
        assertEquals(0.5f, sliderFractionOf(0.5f, range), 1e-6f)
        assertEquals(0f, sliderFractionOf(10f, 10f..10f), 0f)
        assertTrue(sliderFractionOf(Float.NaN, range).isFinite())
    }

    @Test
    fun `advance grows proportionally to drag delta over usable width`() {
        val next = sliderAdvanceValue(
            currentValue = 0.2f,
            deltaPx = 25f,
            usableWidthPx = 100f,
            valueRange = range,
        )
        assertEquals(0.45f, next, 1e-6f)
    }

    @Test
    fun `dragging past endpoint clamps without accumulating overscroll debt`() {
        var value = 0.9f
        // 连续向外拖 500px：每帧都钳位在终点，不累计欠账
        repeat(20) {
            value = sliderAdvanceValue(value, deltaPx = 25f, usableWidthPx = 100f, valueRange = range)
        }
        assertEquals(1f, value, 0f)

        // 反向拖 1px 立即跟手回落，而不是先「还账」500px
        val reversed = sliderAdvanceValue(value, deltaPx = -1f, usableWidthPx = 100f, valueRange = range)
        assertEquals(0.99f, reversed, 1e-5f)
    }

    @Test
    fun `advance handles low endpoint reversal and non zero start`() {
        var value = 42f
        val nodeRange = 42f..84f
        repeat(10) {
            value = sliderAdvanceValue(value, deltaPx = -30f, usableWidthPx = 200f, valueRange = nodeRange)
        }
        assertEquals(42f, value, 0f)
        val right = sliderAdvanceValue(value, deltaPx = 10f, usableWidthPx = 200f, valueRange = nodeRange)
        assertEquals(42f + 10f / 200f * 42f, right, 1e-4f)
    }

    @Test
    fun `advance is safe for zero width and non finite delta`() {
        val zeroWidth = sliderAdvanceValue(0.5f, deltaPx = 10f, usableWidthPx = 0f, valueRange = range)
        assertEquals(1f, zeroWidth, 0f)
        val negWidth = sliderAdvanceValue(0.5f, deltaPx = 0f, usableWidthPx = -20f, valueRange = range)
        assertEquals(0.5f, negWidth, 0f)
        val nanDelta = sliderAdvanceValue(0.5f, deltaPx = Float.NaN, usableWidthPx = 100f, valueRange = range)
        assertEquals(0.5f, nanDelta, 0f)
    }

    @Test
    fun `haptic buckets stay bounded and tolerate invalid bucket counts`() {
        assertEquals(0, sliderHapticBucketOf(-1f, 20))
        assertEquals(20, sliderHapticBucketOf(2f, 20))
        assertEquals(10, sliderHapticBucketOf(0.5f, 20))
        assertEquals(0, sliderHapticBucketOf(0.5f, 0))
        assertEquals(0, sliderHapticBucketOf(0.5f, -5))
        assertEquals(1, sliderHapticBucketOf(1f, 1))
    }

    @Test
    fun `thumb stays within control bounds even when scaled to 1_12`() {
        val width = 320f
        val radius = 9.5f * 3f // ~28.5px @3x
        val edgeInset = radius + 1.5f * 3f
        val scale = 1.12f

        listOf(-1f, 0f, 0.37f, 0.5f, 1f, 2f).forEach { fraction ->
            val left = sliderThumbLeftPx(width, edgeInset, radius, fraction)
            val center = left + radius
            val visualLeft = center - radius * scale
            val visualRight = center + radius * scale
            assertTrue("fraction=$fraction visualLeft=$visualLeft", visualLeft >= -0.001f)
            assertTrue("fraction=$fraction visualRight=$visualRight", visualRight <= width + 0.001f)
            assertTrue(left >= 0f)
            assertTrue(left <= width - radius * 2f + 0.001f)
        }
    }

    @Test
    fun `thumb position aligns endpoints to track insets`() {
        val width = 300f
        val radius = 20f
        val edgeInset = 24f
        assertEquals(edgeInset - radius, sliderThumbLeftPx(width, edgeInset, radius, 0f), 1e-4f)
        assertEquals(width - edgeInset - radius, sliderThumbLeftPx(width, edgeInset, radius, 1f), 1e-4f)
        assertEquals(0f, sliderThumbLeftPx(0f, edgeInset, radius, 0.5f), 0f)
    }

    @Test
    fun `rtl fraction mirroring and drag delta direction match layout direction`() {
        assertEquals(0.25f, sliderEffectiveFraction(0.25f, isRtl = false), 1e-6f)
        assertEquals(0.75f, sliderEffectiveFraction(0.25f, isRtl = true), 1e-6f)
        assertEquals(1f, sliderEffectiveFraction(-0.5f, isRtl = true), 1e-6f)
        assertEquals(0f, sliderEffectiveFraction(1.5f, isRtl = true), 1e-6f)
        assertEquals(1f, sliderEffectiveFraction(Float.NaN, isRtl = true), 1e-6f)
        assertEquals(12f, sliderDirectionalDeltaPx(12f, isRtl = false), 0f)
        assertEquals(-12f, sliderDirectionalDeltaPx(12f, isRtl = true), 0f)
    }

    @Test
    fun `safe range normalizes reversed and non finite bounds without throwing`() {
        val reversed = sliderSafeRange(10f..2f)
        assertEquals(2f, reversed.start, 0f)
        assertEquals(10f, reversed.endInclusive, 0f)
        assertEquals(0.5f, sliderFractionOf(6f, 10f..2f), 1e-6f)
        assertEquals(6f, sliderAdvanceValue(6f, Float.NaN, 100f, 10f..2f), 1e-6f)
        val nanBounds = sliderSafeRange(Float.NaN..Float.POSITIVE_INFINITY)
        assertEquals(0f, nanBounds.start, 0f)
        assertEquals(1f, nanBounds.endInclusive, 0f)
    }
}
