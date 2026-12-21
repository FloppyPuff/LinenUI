package linen.ui.motion

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class TransitionRefactorMathTest {

    @Test
    fun `scene A crossfade curves are pure functions of p with tight reversible overlap`() {
        // 场景 A（今日横卡 / 设置通栏行）：源 1 - p/0.26；目标 (p-0.16)/0.36
        assertEquals(1f, ContainerMotionTokens.computeFadeThroughSourceAlpha(0f, isClosing = false), 0.001f)
        assertEquals(0.5f, ContainerMotionTokens.computeFadeThroughSourceAlpha(0.13f, isClosing = false), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeFadeThroughSourceAlpha(0.26f, isClosing = false), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeFadeThroughSourceAlpha(0.50f, isClosing = false), 0.001f)

        assertEquals(0f, ContainerMotionTokens.computeFadeThroughTargetAlpha(0.16f, isClosing = false), 0.001f)
        assertEquals(0.5f, ContainerMotionTokens.computeFadeThroughTargetAlpha(0.34f, isClosing = false), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeFadeThroughTargetAlpha(0.52f, isClosing = false), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeFadeThroughTargetAlpha(1f, isClosing = false), 0.001f)

        // 展开/收起共用同一 p 纯函数，任何折返都严格可逆
        for (step in 0..400) {
            val p = step / 400f
            assertEquals(
                ContainerMotionTokens.computeFadeThroughSourceAlpha(p, isClosing = false),
                ContainerMotionTokens.computeFadeThroughSourceAlpha(p, isClosing = true),
                0.0001f,
            )
            assertEquals(
                ContainerMotionTokens.computeFadeThroughTargetAlpha(p, isClosing = false),
                ContainerMotionTokens.computeFadeThroughTargetAlpha(p, isClosing = true),
                0.0001f,
            )
            val maxAlpha = maxOf(
                ContainerMotionTokens.computeFadeThroughSourceAlpha(p, isClosing = false),
                ContainerMotionTokens.computeFadeThroughTargetAlpha(p, isClosing = false),
            )
            assertTrue("scene A must not have blank window at p=$p", maxAlpha > 0.0001f)
        }
    }

    @Test
    fun `scene B compact crossfade blends surface color caps target scale and staggers content alpha`() {
        // 场景 B（课表窄竖格 / 顶部 +）：源 p∈[0,0.22] 快速淡出
        assertEquals(1f, ContainerMotionTokens.computeSceneBSourceAlpha(0f), 0.001f)
        assertEquals(0.5f, ContainerMotionTokens.computeSceneBSourceAlpha(0.11f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeSceneBSourceAlpha(0.22f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeSceneBSourceAlpha(0.8f), 0.001f)

        // 目标内容 p∈[0.18,0.55] 淡入
        assertEquals(0f, ContainerMotionTokens.computeSceneBTargetAlpha(0.18f), 0.001f)
        assertEquals(0.5f, ContainerMotionTokens.computeSceneBTargetAlpha(0.365f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSceneBTargetAlpha(0.55f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSceneBTargetAlpha(1f), 0.001f)

        // 目标缩放限制 lerp(0.84, 1.0, p)，不再按容器宽度微缩成 0.13x~0.15x
        assertEquals(0.84f, ContainerMotionTokens.computeSceneBTargetScale(0f), 0.001f)
        assertEquals(0.92f, ContainerMotionTokens.computeSceneBTargetScale(0.5f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSceneBTargetScale(1f), 0.001f)
        assertTrue(ContainerMotionTokens.computeSceneBTargetScale(0.1f) >= 0.84f)

        // 底板颜色融合按 p/0.45 线性夹紧
        assertEquals(0f, ContainerMotionTokens.computeSceneBBackgroundBlend(0f), 0.001f)
        assertEquals(0.5f, ContainerMotionTokens.computeSceneBBackgroundBlend(0.225f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSceneBBackgroundBlend(0.45f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSceneBBackgroundBlend(0.8f), 0.001f)

        // 两道透明度均为 p 纯函数，收起折返可逆
        for (step in 0..400) {
            val p = step / 400f
            assertEquals(
                (1f - p / 0.22f).coerceIn(0f, 1f),
                ContainerMotionTokens.computeSceneBSourceAlpha(p),
                0.0001f,
            )
            assertEquals(
                ((p - 0.18f) / 0.37f).coerceIn(0f, 1f),
                ContainerMotionTokens.computeSceneBTargetAlpha(p),
                0.0001f,
            )
            val maxAlpha = maxOf(
                ContainerMotionTokens.computeSceneBSourceAlpha(p),
                ContainerMotionTokens.computeSceneBTargetAlpha(p),
            )
            assertTrue("scene B must not have blank window at p=$p", maxAlpha > 0.0001f)
            // 同一进度反向即按同一公式自然回退（纯函数可逆）
            assertEquals(
                ContainerMotionTokens.computeSceneBTargetAlpha(p),
                ContainerMotionTokens.computeSceneBTargetAlpha(1f - (1f - p)),
                0.0001f,
            )
        }
    }

    @Test
    fun `source geometry gate relaxes to light extreme ratio protection`() {
        // 完全贴合 / 容器更小 -> 门控 1；放大 10% 边界内仍 1
        assertEquals(1f, ContainerMotionTokens.computeSourceGeometryRevealGate(300f, 120f, 300f, 120f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSourceGeometryRevealGate(280f, 110f, 300f, 120f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSourceGeometryRevealGate(330f, 132f, 300f, 120f), 0.001f)
        // 极端比例 >= 2.20x 才完全隐藏，中段 1.65x 仍可见（不再死锁返回白光块）
        assertEquals(0f, ContainerMotionTokens.computeSourceGeometryRevealGate(660f, 264f, 300f, 120f), 0.001f)
        assertTrue(ContainerMotionTokens.computeSourceGeometryRevealGate(495f, 198f, 300f, 120f) > 0.2f)
        // 1.46x（设置行 p≈0.20）门控保持足够可见
        assertTrue(ContainerMotionTokens.computeSourceGeometryRevealGate(438f, 175f, 300f, 120f) > 0.25f)

        var prev = 1f
        for (step in 0..100) {
            val excess = 0.10f + 1.10f * (step / 100f)
            val gate = ContainerMotionTokens.computeSourceGeometryRevealGate(
                containerWidthPx = 200f * (1f + excess),
                containerHeightPx = 100f * (1f + excess),
                sourceWidthPx = 200f,
                sourceHeightPx = 100f,
            )
            assertTrue("gate must be monotonic non-increasing", gate <= prev + 0.001f)
            prev = gate
        }
    }

    @Test
    fun `bottom edge feather fades out before container reaches target height`() {
        assertEquals(1f, ContainerMotionTokens.computeBottomEdgeFeatherAlpha(500f, 1000f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeBottomEdgeFeatherAlpha(720f, 1000f), 0.001f)
        assertEquals(0.5f, ContainerMotionTokens.computeBottomEdgeFeatherAlpha(800f, 1000f), 0.01f)
        assertEquals(0f, ContainerMotionTokens.computeBottomEdgeFeatherAlpha(880f, 1000f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeBottomEdgeFeatherAlpha(1000f, 1000f), 0.001f)
    }

    @Test
    fun `closing visual progress remaps convergence threshold to zero continuously`() {
        val eps = ContainerMotionTokens.SOURCE_CONVERGENCE_PROGRESS
        assertEquals(1f, ContainerMotionTokens.computeClosingVisualProgress(1f), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeClosingVisualProgress(eps), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeClosingVisualProgress(0f), 0.0001f)
        assertEquals(
            0.5f,
            ContainerMotionTokens.computeClosingVisualProgress((1f + eps) / 2f),
            0.001f,
        )
        var prev = 0f
        for (step in 0..400) {
            val raw = step / 400f
            val visual = ContainerMotionTokens.computeClosingVisualProgress(raw)
            assertTrue("closing visual progress must be monotonic", visual >= prev - 0.0001f)
            prev = visual
            if (raw <= eps) assertEquals(0f, visual, 0.0001f)
            // 景深/底色在收敛点之后必须精确为零，避免 finishDismiss 硬切
            if (raw <= eps) {
                assertEquals(
                    0f,
                    ContainerMotionTokens.computeUnifiedDepthProgress(visual, true, 1f, 1f),
                    0.0001f,
                )
            }
        }
    }

    @Test
    fun `unified depth progress uses perceptual dead-zone curves and stays continuous across flips`() {
        // 常规去程 / 返程使用带死区与幂次的非线性感知曲线
        for (step in 0..100) {
            val p = step / 100f
            val expectedOpen = ((p - 0.08f) / 0.84f).coerceIn(0f, 1f).pow(1.45f)
            val expectedClose = ((p - 0.10f) / 0.90f).coerceIn(0f, 1f).pow(1.50f)
            assertEquals(
                expectedOpen,
                ContainerMotionTokens.computeUnifiedDepthProgress(
                    progress = p,
                    isClosing = false,
                    anchorProgress = 0f,
                    anchorDepth = 0f,
                ),
                0.001f,
            )
            assertEquals(
                expectedClose,
                ContainerMotionTokens.computeUnifiedDepthProgress(
                    progress = p,
                    isClosing = true,
                    anchorProgress = 1f,
                    anchorDepth = 1f,
                ),
                0.001f,
            )
        }
        // 启动/落地死区
        assertEquals(
            0f,
            ContainerMotionTokens.computeUnifiedDepthProgress(0.08f, false, 0f, 0f),
            0.0001f,
        )
        assertEquals(
            0f,
            ContainerMotionTokens.computeUnifiedDepthProgress(0.10f, true, 1f, 1f),
            0.0001f,
        )
        // 方向翻转连续且无 NaN
        val flipped = ContainerMotionTokens.computeUnifiedDepthProgress(0.45f, true, 0.45f, 0.45f)
        assertEquals(0.45f, flipped, 0.001f)
        assertEquals(
            0f,
            ContainerMotionTokens.computeUnifiedDepthProgress(0f, true, 0.45f, 0.45f),
            0.001f,
        )
        val reopened = ContainerMotionTokens.computeUnifiedDepthProgress(0.65f, false, 0.65f, 0.65f)
        assertFalse(reopened.isNaN())
        assertEquals(0.65f, reopened, 0.001f)
        assertEquals(
            1f,
            ContainerMotionTokens.computeUnifiedDepthProgress(1f, false, 1f, 1f),
            0.001f,
        )
    }

    @Test
    fun `per-corner radii preserve asymmetric grouped row corners at both endpoints`() {
        // 设置页「课表管理」首行：仅顶部两角 24dp，底部直角；目标全屏 38dp 屏幕圆角
        val source = CornerRadiiDp(topStartDp = 24f, topEndDp = 24f, bottomEndDp = 0f, bottomStartDp = 0f)
        val srcRect = Rect(50f, 400f, 1170f, 560f)
        val full = Rect(0f, 0f, 1272f, 2768f)
        val atSource = ContainerMotionTokens.computeContainerCornerRadiiDp(
            sourceRadii = source,
            screenCornerDp = 38f,
            progress = 0f,
            sourceRect = srcRect,
            targetRect = full,
            currentRect = srcRect,
            density = 3f,
        )
        assertEquals(source, atSource)

        val atFull = ContainerMotionTokens.computeContainerCornerRadiiDp(
            sourceRadii = source,
            screenCornerDp = 38f,
            progress = 1f,
            sourceRect = srcRect,
            targetRect = full,
            currentRect = full,
            density = 3f,
        )
        assertEquals(CornerRadiiDp.all(38f), atFull)

        val midRect = ContainerMotionTokens.computeContainerRect(srcRect, full, 0.5f)
        val mid = ContainerMotionTokens.computeContainerCornerRadiiDp(
            sourceRadii = source,
            screenCornerDp = 38f,
            progress = 0.5f,
            sourceRect = srcRect,
            targetRect = full,
            currentRect = midRect,
            density = 3f,
        )
        val halfMinor = minOf(midRect.width, midRect.height) / 3f / 2f
        listOf(mid.topStartDp, mid.topEndDp, mid.bottomEndDp, mid.bottomStartDp).forEach { r ->
            assertTrue(!r.isNaN() && r >= 0f && r <= halfMinor + 0.001f)
        }
        assertTrue("top corner identity should stay >= bottom corner", mid.topStartDp >= mid.bottomStartDp)

        // 中间行直角源：起点严格 0，终点严格全屏圆角，中段平滑浮起
        val square = CornerRadiiDp.all(0f)
        assertEquals(
            square,
            ContainerMotionTokens.computeContainerCornerRadiiDp(
                sourceRadii = square,
                screenCornerDp = 38f,
                progress = 0f,
                sourceRect = srcRect,
                targetRect = full,
                currentRect = srcRect,
                density = 3f,
            ),
        )
    }

    @Test
    fun `full-round source keeps natural pill corner while growing toward full screen`() {
        val density = 3f
        val source = Rect(360f * density, 52f * density, 402f * density, 94f * density) // 42dp 正圆
        val full = Rect(0f, 0f, 412f * density, 896f * density)
        val radii = CornerRadiiDp.all(21f)

        val rectAt25 = ContainerMotionTokens.computeContainerRect(source, full, 0.25f)
        val halfMinor = minOf(rectAt25.width, rectAt25.height) / density / 2f
        val corner = ContainerMotionTokens.computeContainerCornerRadiiDp(
            sourceRadii = radii,
            screenCornerDp = 38f,
            progress = 0.25f,
            sourceRect = source,
            targetRect = full,
            currentRect = rectAt25,
            density = density,
        )
        // 从源槽位实际圆角 21dp 随进度 p 平滑插值至屏幕 38dp，不做强制 28dp 跳变，且受当前短边一半约束
        val eased25 = 0.25f * 0.25f * (3f - 2f * 0.25f)
        val expectedCorner = minOf(21f + (38f - 21f) * eased25, halfMinor)
        assertEquals(expectedCorner, corner.topStartDp, 0.01f)
        assertEquals(expectedCorner, corner.bottomEndDp, 0.01f)
        assertTrue("corner must not jump above interpolated source->screen value", corner.topStartDp <= 38f)

        assertEquals(
            radii,
            ContainerMotionTokens.computeContainerCornerRadiiDp(
                sourceRadii = radii,
                screenCornerDp = 38f,
                progress = 0f,
                sourceRect = source,
                targetRect = full,
                currentRect = source,
                density = density,
            ),
        )
        assertEquals(
            CornerRadiiDp.all(38f),
            ContainerMotionTokens.computeContainerCornerRadiiDp(
                sourceRadii = radii,
                screenCornerDp = 38f,
                progress = 1f,
                sourceRect = source,
                targetRect = full,
                currentRect = full,
                density = density,
            ),
        )
    }

    @Test
    fun `registry preserves per-corner radii metadata`() {
        val registry = MotionAnchorRegistry()
        val key = SharedMotionKeys.settingItem("schedule_manager")
        val radii = CornerRadiiDp(topStartDp = 24f, topEndDp = 24f, bottomEndDp = 0f, bottomStartDp = 0f)
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(50f, 400f, 1170f, 560f),
            cornerRadiusDp = 24f,
            surfaceColor = Color.White,
            accentColor = Color.Transparent,
            graphicsLayer = null,
            cornerRadii = radii,
        )
        assertEquals(radii, registry.snapshot(key)?.cornerRadii)

        // 既有调用不传 cornerRadii 时默认四角统一，保持向后兼容
        val legacyKey = SharedMotionKeys.settingItem("appearance")
        registry.registerOrUpdate(
            key = legacyKey,
            boundsInRoot = Rect(50f, 600f, 1170f, 760f),
            cornerRadiusDp = 18f,
            surfaceColor = Color.White,
            accentColor = Color.Transparent,
            graphicsLayer = null,
        )
        assertEquals(CornerRadiiDp.all(18f), registry.snapshot(legacyKey)?.cornerRadii)
    }
}
