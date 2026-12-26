package linen.ui.components

/**
 * 纯 Kotlin 快速可分离 3-pass BoxBlur（近似高斯模糊）。
 *
 * 设计原因：
 * - 完全离线且跨 API 26..37 一致，不依赖已废弃的 RenderScript；
 * - 仅在用户选图或松开模糊滑块时在后台对 0.25x 降采样位图执行一次，结果静态缓存，
 *   保障主课表 120Hz 翻周滑动零每帧实时模糊开销。
 */
object FastBitmapBlur {

    fun blurArgbPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        passes: Int = 3,
    ): IntArray {
        val totalPixelsLong = width.toLong() * height.toLong()
        if (width <= 1 || height <= 1 || radius <= 0 || totalPixelsLong > Int.MAX_VALUE || pixels.size < totalPixelsLong.toInt()) {
            return pixels.copyOf()
        }
        val totalPixels = totalPixelsLong.toInt()
        val clampedRadius = radius.coerceIn(1, 40)
        var src = pixels.copyOf()
        var dst = IntArray(totalPixels)

        repeat(passes.coerceIn(1, 3)) {
            boxBlurHorizontal(src, dst, width, height, clampedRadius)
            boxBlurVertical(dst, src, width, height, clampedRadius)
        }
        return src
    }

    private fun boxBlurHorizontal(
        src: IntArray,
        dst: IntArray,
        width: Int,
        height: Int,
        radius: Int,
    ) {
        val window = radius * 2 + 1
        // 16-bit fixed-point reciprocal eliminates 4 integer divisions per pixel in inner loop.
        val invWindow = ((1L shl 16) / window).toInt()
        val half = window / 2
        val maxX = width - 1
        for (y in 0 until height) {
            val rowOffset = y * width
            var aSum = 0
            var rSum = 0
            var gSum = 0
            var bSum = 0

            for (i in -radius..radius) {
                val p = src[rowOffset + i.coerceIn(0, maxX)]
                aSum += (p ushr 24) and 0xFF
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }

            for (x in 0 until width) {
                val a = (((aSum + half) * invWindow) ushr 16).coerceIn(0, 255)
                val r = (((rSum + half) * invWindow) ushr 16).coerceIn(0, 255)
                val g = (((gSum + half) * invWindow) ushr 16).coerceIn(0, 255)
                val b = (((bSum + half) * invWindow) ushr 16).coerceIn(0, 255)
                dst[rowOffset + x] = (a shl 24) or (r shl 16) or (g shl 8) or b

                val removeIdx = (x - radius).coerceIn(0, maxX)
                val addIdx = (x + radius + 1).coerceIn(0, maxX)
                val pRemove = src[rowOffset + removeIdx]
                val pAdd = src[rowOffset + addIdx]

                aSum += ((pAdd ushr 24) and 0xFF) - ((pRemove ushr 24) and 0xFF)
                rSum += ((pAdd ushr 16) and 0xFF) - ((pRemove ushr 16) and 0xFF)
                gSum += ((pAdd ushr 8) and 0xFF) - ((pRemove ushr 8) and 0xFF)
                bSum += (pAdd and 0xFF) - (pRemove and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(
        src: IntArray,
        dst: IntArray,
        width: Int,
        height: Int,
        radius: Int,
    ) {
        val window = radius * 2 + 1
        val invWindow = ((1L shl 16) / window).toInt()
        val half = window / 2
        val maxY = height - 1
        for (x in 0 until width) {
            var aSum = 0
            var rSum = 0
            var gSum = 0
            var bSum = 0

            for (i in -radius..radius) {
                val p = src[i.coerceIn(0, maxY) * width + x]
                aSum += (p ushr 24) and 0xFF
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }

            for (y in 0 until height) {
                val a = (((aSum + half) * invWindow) ushr 16).coerceIn(0, 255)
                val r = (((rSum + half) * invWindow) ushr 16).coerceIn(0, 255)
                val g = (((gSum + half) * invWindow) ushr 16).coerceIn(0, 255)
                val b = (((bSum + half) * invWindow) ushr 16).coerceIn(0, 255)
                dst[y * width + x] = (a shl 24) or (r shl 16) or (g shl 8) or b

                val removeY = (y - radius).coerceIn(0, maxY)
                val addY = (y + radius + 1).coerceIn(0, maxY)
                val pRemove = src[removeY * width + x]
                val pAdd = src[addY * width + x]

                aSum += ((pAdd ushr 24) and 0xFF) - ((pRemove ushr 24) and 0xFF)
                rSum += ((pAdd ushr 16) and 0xFF) - ((pRemove ushr 16) and 0xFF)
                gSum += ((pAdd ushr 8) and 0xFF) - ((pRemove ushr 8) and 0xFF)
                bSum += (pAdd and 0xFF) - (pRemove and 0xFF)
            }
        }
    }
}
