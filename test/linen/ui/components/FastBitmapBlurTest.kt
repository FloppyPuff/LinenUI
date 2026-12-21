package linen.ui.components

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FastBitmapBlurTest {

    @Test
    fun `zero radius leaves pixels untouched`() {
        val src = intArrayOf(
            0xFFFF0000.toInt(), 0xFF00FF00.toInt(),
            0xFF0000FF.toInt(), 0xFFFFFFFF.toInt(),
        )
        val out = FastBitmapBlur.blurArgbPixels(src, 2, 2, radius = 0)
        assertArrayEquals(src, out)
    }

    @Test
    fun `uniform color image stays invariant after blur`() {
        val color = 0xFF3B5BFD.toInt()
        val src = IntArray(16 * 16) { color }
        val out = FastBitmapBlur.blurArgbPixels(src, 16, 16, radius = 4)
        assertEquals(src.size, out.size)
        out.forEach { pixel ->
            assertEquals(color, pixel)
        }
    }

    @Test
    fun `bright center pixel diffuses smoothly to neighbors`() {
        val w = 9
        val h = 9
        val src = IntArray(w * h) { 0xFF000000.toInt() }
        src[4 * w + 4] = 0xFFFFFFFF.toInt()

        val out = FastBitmapBlur.blurArgbPixels(src, w, h, radius = 2)
        val centerR = (out[4 * w + 4] ushr 16) and 0xFF
        val neighborR = (out[4 * w + 5] ushr 16) and 0xFF
        val cornerR = (out[0] ushr 16) and 0xFF

        assertTrue("Center should attenuate below 255", centerR in 1..200)
        assertTrue("Direct neighbor should receive diffused energy", neighborR in 1..centerR)
        assertTrue("Center should remain brighter than far corner", centerR > cornerR)
    }
}
