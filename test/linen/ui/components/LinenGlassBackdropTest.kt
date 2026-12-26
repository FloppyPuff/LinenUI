package linen.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinenGlassBackdropTest {

    @Test
    fun `all glass presets have valid positive blur radius and overscan`() {
        LinenGlassPreset.entries.forEach { preset ->
            assertTrue("${preset.name} blurRadiusDp must be > 0", preset.blurRadiusDp > 0.dp)
            assertTrue("${preset.name} overscanDp must be > 0", preset.overscanDp > 0.dp)
            assertTrue(
                "${preset.name} overscanDp should stay proportional to blurRadiusDp",
                preset.overscanDp <= preset.blurRadiusDp,
            )
        }
    }

    @Test
    fun `all glass presets keep tint and sheen alphas within valid translucent bounds`() {
        LinenGlassPreset.entries.forEach { preset ->
            assertTrue("${preset.name} lightTopAlpha out of range", preset.lightTopAlpha in 0.25f..0.85f)
            assertTrue("${preset.name} lightBottomAlpha out of range", preset.lightBottomAlpha in 0.25f..0.85f)
            assertTrue("${preset.name} darkTopAlpha out of range", preset.darkTopAlpha in 0.25f..0.85f)
            assertTrue("${preset.name} darkBottomAlpha out of range", preset.darkBottomAlpha in 0.25f..0.85f)
            assertTrue("${preset.name} lightSheenAlpha out of range", preset.lightSheenAlpha in 0f..0.5f)
            assertTrue("${preset.name} darkSheenAlpha out of range", preset.darkSheenAlpha in 0f..0.5f)
            assertFalse(
                "${preset.name} should not enable both full specular rim and top-only rim",
                preset.drawSpecularRim && preset.drawTopRim,
            )
        }
    }

    @Test
    fun `surface blur geometry includes overscan and halves resolution`() {
        val geometry = computeGlassBlurLayerGeometry(
            widthPx = 201f,
            heightPx = 81f,
            overscanPx = 15f,
            downscale = 0.5f,
            minHalfPx = 2,
        )
        assertEquals(231f, geometry.paddedWidthPx, 0f)
        assertEquals(111f, geometry.paddedHeightPx, 0f)
        assertEquals(116, geometry.halfWidthPx)
        assertEquals(56, geometry.halfHeightPx)
    }

    @Test
    fun `scrim geometry without overscan matches half screen size`() {
        val geometry = computeGlassBlurLayerGeometry(
            widthPx = 1272f,
            heightPx = 2768f,
            overscanPx = 0f,
            downscale = 0.5f,
            minHalfPx = 1,
        )
        assertEquals(636, geometry.halfWidthPx)
        assertEquals(1384, geometry.halfHeightPx)
        assertEquals(636f * 2f, geometry.paddedWidthPx, 0f)
        assertEquals(1384f * 2f, geometry.paddedHeightPx, 0f)
    }

    @Test
    fun `geometry never collapses to zero sized layer for tiny or invalid input`() {
        val tiny = computeGlassBlurLayerGeometry(0f, -4f, 0f, 0.5f, 2)
        assertTrue(tiny.paddedWidthPx >= 2f)
        assertTrue(tiny.paddedHeightPx >= 2f)
        assertTrue(tiny.halfWidthPx >= 2)
        assertTrue(tiny.halfHeightPx >= 2)

        val negativeOverscan = computeGlassBlurLayerGeometry(40f, 40f, -10f, 0.5f, 1)
        assertEquals(40f, negativeOverscan.paddedWidthPx, 0f)
        assertEquals(20, negativeOverscan.halfWidthPx)
    }

    @Test
    fun `scroll source record throttling skips alternate 120hz frames only while scrolling`() {
        val interval = GLASS_SOURCE_SCROLL_MIN_INTERVAL_NANOS
        val last = 1_000_000_000L
        // 静止态永不节流（保证最终画面 / 长按截帧刷新）
        assertFalse(shouldThrottleGlassSourceRecord(false, last, last + 1_000_000L, interval))
        // 首次录制与无间隔配置不节流
        assertFalse(shouldThrottleGlassSourceRecord(true, 0L, last, interval))
        assertFalse(shouldThrottleGlassSourceRecord(true, last, last + 1_000_000L, 0L))
        // 120Hz 隔帧（约 8.3ms）在窗口内跳过，达到最小间隔后恢复录制
        if (interval > 8_300_000L) {
            assertTrue(shouldThrottleGlassSourceRecord(true, last, last + 8_300_000L, interval))
        }
        assertTrue(shouldThrottleGlassSourceRecord(true, last, last + interval - 1L, interval))
        assertFalse(shouldThrottleGlassSourceRecord(true, last, last + interval, interval))
        assertFalse(shouldThrottleGlassSourceRecord(true, last, last + interval * 2, interval))
        // 时钟回拨 / 负间隔安全退化：不节流
        assertFalse(shouldThrottleGlassSourceRecord(true, last, last - 5_000_000L, interval))
    }

    @Test
    fun `half resolution blur radius scales and clamps safely`() {
        assertEquals(7.5f, glassHalfResBlurRadiusPx(15f, 0.5f, 4f, 44f), 0f)
        assertEquals(4f, glassHalfResBlurRadiusPx(2f, 0.5f, 4f, 44f), 0f)
        assertEquals(44f, glassHalfResBlurRadiusPx(200f, 0.5f, 4f, 44f), 0f)
        assertEquals(4f, glassHalfResBlurRadiusPx(Float.NaN, 0.5f, 4f, 44f), 0f)
        assertEquals(4f, glassHalfResBlurRadiusPx(15f, Float.POSITIVE_INFINITY, 4f, 44f), 0f)
        // scrim 预设 min=1、无上限
        assertEquals(10f, glassHalfResBlurRadiusPx(20f, 0.5f, 1f, Float.MAX_VALUE), 0f)
        assertEquals(1f, glassHalfResBlurRadiusPx(0f, 0.5f, 1f, Float.MAX_VALUE), 0f)
    }

    @Test
    fun `system optical blur tiers separate floating lens refraction from large creamy surfaces`() {
        val lensPresets = setOf(
            LinenGlassPreset.FLOATING_DOCK,
            LinenGlassPreset.FLOATING_CAPSULE,
            LinenGlassPreset.PEBBLE_BUTTON,
            LinenGlassPreset.ANCHOR_BUTTON,
            LinenGlassPreset.TOAST,
        )
        LinenGlassPreset.entries.forEach { preset ->
            assertTrue("${preset.name} must use system-grade blur >= 24dp", preset.blurRadiusDp >= 24.dp)
            if (preset in lensPresets) {
                assertTrue("${preset.name} should enable lens refraction", preset.enableLensRefraction)
            } else {
                assertFalse("${preset.name} should keep pure creamy blur without lens distortion", preset.enableLensRefraction)
            }
        }
        assertTrue(GLASS_LENS_RECORD_DOWNSCALE > GLASS_SURFACE_RECORD_DOWNSCALE)
    }

    @Test
    fun `progressive edge stage ranges stay monotonic and non-degenerate for top and bottom`() {
        val top = computeProgressiveStageRange(ProgressiveGlassEdge.TOP, visibleHeightPx = 100f, insetPx = 10f)
        assertTrue("TOP mid stage must progress upward", top.midStartY > top.midEndY)
        assertTrue("TOP deep stage must progress upward", top.deepStartY > top.deepEndY)
        assertTrue("TOP deep stage must sit higher than mid start", top.deepStartY < top.midStartY)

        val bottom = computeProgressiveStageRange(ProgressiveGlassEdge.BOTTOM, visibleHeightPx = 100f, insetPx = 10f)
        assertTrue("BOTTOM mid stage must progress downward", bottom.midEndY > bottom.midStartY)
        assertTrue("BOTTOM deep stage must progress downward", bottom.deepEndY > bottom.deepStartY)
        assertTrue("BOTTOM deep stage must sit lower than mid start", bottom.deepStartY > bottom.midStartY)

        val tiny = computeProgressiveStageRange(ProgressiveGlassEdge.TOP, visibleHeightPx = 0f, insetPx = 0f)
        assertTrue(kotlin.math.abs(tiny.midEndY - tiny.midStartY) >= 1f)
        assertTrue(kotlin.math.abs(tiny.deepEndY - tiny.deepStartY) >= 1f)

        // 高顶栏（如今日页含日历条）传固定物理羽化高度时，核心区底部之前必须已达 100% 奶油满糊
        val tallTop = computeProgressiveStageRange(
            edge = ProgressiveGlassEdge.TOP,
            visibleHeightPx = 200f,
            insetPx = 10f,
            featherHeightPx = 30f,
        )
        assertTrue("Tall top bar deep blur must cover core header", tallTop.deepEndY <= 10f + 170f)
        assertTrue("Tall top bar deep blur must stay localized near feather", tallTop.deepEndY >= 10f + 150f)
    }

    @Test
    fun `button glass mode restricts realtime sampling to enabled non-card overlays`() {
        assertEquals(
            ButtonGlassMode.REALTIME_GLASS,
            resolveButtonGlassMode(
                hasBackdrop = true,
                blurEnabled = true,
                reducedMotion = false,
                onCardSurface = false,
                sdkInt = 35,
                enabled = true,
            ),
        )
        // 卡片内按钮严禁实时背景采样（防 Vulkan 自引用与滚动掉帧），统一走零离屏拟态玻璃
        assertEquals(
            ButtonGlassMode.SPECULAR_GLASS,
            resolveButtonGlassMode(
                hasBackdrop = true,
                blurEnabled = true,
                reducedMotion = false,
                onCardSurface = true,
                sdkInt = 35,
                enabled = true,
            ),
        )
        // 关闭模糊 / 减弱动态效果 / 无兄弟源 / 低版本均安全降级为拟态玻璃
        assertEquals(
            ButtonGlassMode.SPECULAR_GLASS,
            resolveButtonGlassMode(true, false, false, false, 35, true),
        )
        assertEquals(
            ButtonGlassMode.SPECULAR_GLASS,
            resolveButtonGlassMode(true, true, true, false, 35, true),
        )
        assertEquals(
            ButtonGlassMode.SPECULAR_GLASS,
            resolveButtonGlassMode(false, true, false, false, 35, true),
        )
        assertEquals(
            ButtonGlassMode.SPECULAR_GLASS,
            resolveButtonGlassMode(true, true, false, false, 30, true),
        )
        // 关闭「玻璃按钮」开关时无论是否开启背景模糊均切回原版实体卵石
        assertEquals(
            ButtonGlassMode.CLASSIC_PEBBLE,
            resolveButtonGlassMode(
                hasBackdrop = true,
                blurEnabled = true,
                reducedMotion = false,
                onCardSurface = false,
                sdkInt = 35,
                enabled = true,
                glassButtonsEnabled = false,
            ),
        )
        assertEquals(
            ButtonGlassMode.CLASSIC_PEBBLE,
            resolveButtonGlassMode(
                hasBackdrop = false,
                blurEnabled = false,
                reducedMotion = false,
                onCardSurface = true,
                sdkInt = 35,
                enabled = true,
                glassButtonsEnabled = false,
            ),
        )
        // 禁用态统一走平态
        assertEquals(
            ButtonGlassMode.DISABLED_FLAT,
            resolveButtonGlassMode(true, true, false, false, 35, false, true),
        )
        assertEquals(
            ButtonGlassMode.DISABLED_FLAT,
            resolveButtonGlassMode(true, true, false, false, 35, false, false),
        )
    }

    @Test
    fun `glass layer record cache skips only when version geometry color and effect match`() {
        val cache = GlassLayerRecordCache()
        val effectA = Any()
        val effectB = Any()
        val paper = Color.White

        // 首次与 sourceVersion == 0 必须录制
        assertTrue(cache.needsRecord(0L, 10f, 20f, 100, 60, paper, effectA))
        assertTrue(cache.needsRecord(1L, 10f, 20f, 100, 60, paper, effectA))

        cache.markRecorded(1L, 10f, 20f, 100, 60, paper, effectA)
        // 完全一致（含亚像素取整不变）直接跳过重录
        assertFalse(cache.needsRecord(1L, 10.2f, 19.8f, 100, 60, paper, effectA))
        // 源版本变化、坐标变化、尺寸变化、底色变化或 RenderEffect 引用变更均必须重录
        assertTrue(cache.needsRecord(2L, 10f, 20f, 100, 60, paper, effectA))
        assertTrue(cache.needsRecord(1L, 11f, 20f, 100, 60, paper, effectA))
        assertTrue(cache.needsRecord(1L, 10f, 21f, 100, 60, paper, effectA))
        assertTrue(cache.needsRecord(1L, 10f, 20f, 101, 60, paper, effectA))
        assertTrue(cache.needsRecord(1L, 10f, 20f, 100, 61, paper, effectA))
        assertTrue(cache.needsRecord(1L, 10f, 20f, 100, 60, Color.Black, effectA))
        assertTrue(cache.needsRecord(1L, 10f, 20f, 100, 60, paper, effectB))
        assertTrue(cache.needsRecord(1L, Float.NaN, 20f, 100, 60, paper, effectA))

        cache.reset()
        assertTrue(cache.needsRecord(1L, 10f, 20f, 100, 60, paper, effectA))
    }

    @Test
    fun `glass layer record cache invalidates when non finite position is marked`() {
        val cache = GlassLayerRecordCache()
        val effect = Any()
        cache.markRecorded(3L, 0f, 0f, 80, 40, Color.White, effect)
        assertFalse(cache.needsRecord(3L, 0f, 0f, 80, 40, Color.White, effect))
        cache.markRecorded(3L, Float.POSITIVE_INFINITY, 0f, 80, 40, Color.White, effect)
        assertTrue(cache.needsRecord(3L, 0f, 0f, 80, 40, Color.White, effect))
    }
}
