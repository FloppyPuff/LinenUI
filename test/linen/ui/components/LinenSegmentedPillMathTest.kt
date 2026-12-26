package linen.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinenSegmentedPillMathTest {

    @Test
    fun thumbBounds_alwaysStayInsideTrackPaddingUnderOvershootAndStretch() {
        val totalW = 960f
        val totalH = 114f // 38dp @3x
        val pad = 10.5f   // 3.5dp @3x

        for (count in 2..5) {
            val progresses = listOf(-0.35f, -0.1f, 0f, 0.5f, (count - 1).toFloat(), count - 1 + 0.1f, count - 1 + 0.35f)
            val widthSlotsList = listOf(0.86f, 1.0f, 1.08f, 1.16f)
            val pressScales = listOf(0.90f, 0.97f, 1.0f, 1.04f, 1.08f)

            for (p in progresses) {
                for (ws in widthSlotsList) {
                    for (ps in pressScales) {
                        val b = computeSegmentedThumbBounds(
                            totalWidthPx = totalW,
                            totalHeightPx = totalH,
                            trackPadPx = pad,
                            count = count,
                            visualProgress = p,
                            widthSlots = ws,
                            pressScale = ps,
                            reducedMotion = false,
                        )
                        assertTrue("count=$count p=$p ws=$ws ps=$ps left=${b.leftPx} < $pad", b.leftPx >= pad - 1e-3f)
                        assertTrue("count=$count p=$p ws=$ws ps=$ps right=${b.rightPx} > ${totalW - pad}", b.rightPx <= totalW - pad + 1e-3f)
                        assertTrue("top=${b.topPx} < $pad", b.topPx >= pad - 1e-3f)
                        assertTrue("bottom=${b.bottomPx} > ${totalH - pad}", b.bottomPx <= totalH - pad + 1e-3f)
                        assertTrue("positive width", b.widthPx > 0f)
                    }
                }
            }
        }
    }

    @Test
    fun thumbBounds_atRestAlignExactlyWithSelectedSlot() {
        val totalW = 960f
        val totalH = 114f
        val pad = 10.5f
        val count = 3
        val slotW = (totalW - pad * 2f) / count

        for (i in 0 until count) {
            val b = computeSegmentedThumbBounds(
                totalWidthPx = totalW,
                totalHeightPx = totalH,
                trackPadPx = pad,
                count = count,
                visualProgress = i.toFloat(),
                widthSlots = 1f,
                pressScale = 1f,
                reducedMotion = false,
            )
            assertEquals(pad + i * slotW, b.leftPx, 1e-3f)
            assertEquals(slotW, b.widthPx, 1e-3f)
            assertEquals(pad, b.topPx, 1e-3f)
            assertEquals(totalH - pad * 2f, b.heightPx, 1e-3f)
        }
    }
}
