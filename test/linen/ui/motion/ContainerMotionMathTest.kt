package linen.ui.motion

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.IntSize
import linen.ui.theme.LinenMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ContainerMotionMathTest {

    @Test
    fun `SharedMotionKeys generates unique deterministic keys for repeated courses across slots and screens`() {
        val monMorning = SharedMotionKeys.item("week", id = 42L, slot = "1:1")
        val wedAfternoon = SharedMotionKeys.item("week", id = 42L, slot = "3:6")
        val todayMorning = SharedMotionKeys.item("today", id = 42L, slot = "1:1")
        val monMorningRepeat = SharedMotionKeys.item("week", id = 42L, slot = "1:1")

        assertEquals(monMorning, monMorningRepeat)
        assertNotEquals(monMorning, wedAfternoon)
        assertNotEquals(monMorning, todayMorning)
        assertNotEquals(SharedMotionKeys.settingItem("appearance"), SharedMotionKeys.settingItem("reminder"))
        assertNotEquals(SharedMotionKeys.createAction("week_topbar"), SharedMotionKeys.createAction("week_cell"))
    }

    @Test
    fun `container and real source alpha crossfade in symmetric handoff windows`() {
        // 容器整体：展开 0 -> 1 在 0..0.015；收起 1 -> 0 在 0.025..0
        assertEquals(0f, ContainerMotionTokens.computeContainerAlpha(0f, isClosing = false), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeContainerAlpha(0.0075f, isClosing = false), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeContainerAlpha(0.015f, isClosing = false), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeContainerAlpha(0.025f, isClosing = true), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeContainerAlpha(0.0125f, isClosing = true), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeContainerAlpha(0f, isClosing = true), 0.0001f)

        // 真实源控件：展开 1.5% 前恒 1，0.015..0.035 退；收起 0.045..0.025 亮
        assertEquals(1f, ContainerMotionTokens.computeSourceControlAlpha(0f, isClosing = false), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeSourceControlAlpha(0.015f, isClosing = false), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeSourceControlAlpha(0.025f, isClosing = false), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeSourceControlAlpha(0.035f, isClosing = false), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeSourceControlAlpha(0.045f, isClosing = true), 0.000f)
        assertEquals(0.5f, ContainerMotionTokens.computeSourceControlAlpha(0.035f, isClosing = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSourceControlAlpha(0.025f, isClosing = true), 0.000f)
        assertEquals(1f, ContainerMotionTokens.computeSourceControlAlpha(0f, isClosing = true), 0.0001f)

        // 严格不交叉：任意 p 的容器 + 真实源控件 PD 合成 alpha 必须 >= 0.99
        for (step in 0..1000) {
            val p = step / 1000f
            listOf(false, true).forEach { closing ->
                val container = ContainerMotionTokens.computeContainerAlpha(p, isClosing = closing)
                val source = ContainerMotionTokens.computeSourceControlAlpha(p, isClosing = closing)
                val composite = 1f - (1f - container) * (1f - source)
                assertTrue(
                    "PD alpha hole at p=$p closing=$closing (container=$container, source=$source, composite=$composite)",
                    composite >= 0.99f,
                )
            }
        }
    }

    @Test
    fun `today add anchor keys stay unique per date and identify empty state`() {
        val first = LocalDate.of(2026, 12, 11)
        val second = first.plusDays(1)

        assertNotEquals(
            SharedMotionKeys.pagedAction("topbar_add", first),
            SharedMotionKeys.pagedAction("topbar_add", second),
        )
        assertNotEquals(
            SharedMotionKeys.emptyStateAction(first),
            SharedMotionKeys.emptyStateAction(second),
        )
        assertTrue(SharedMotionKeys.isEmptyStateAction(SharedMotionKeys.emptyStateAction(first)))
        assertFalse(SharedMotionKeys.isEmptyStateAction(SharedMotionKeys.pagedAction("topbar_add", first)))
        assertFalse(SharedMotionKeys.isEmptyStateAction(null))
    }

    @Test
    fun `MotionSpeedPreset maps all three tiers to expected physics stiffness and reduced-motion degradation`() {
        val elegant = ContainerMotionTokens.profileFor(MotionSpeedPreset.ELEGANT)
        val smooth = ContainerMotionTokens.profileFor(MotionSpeedPreset.SMOOTH)
        val snappy = ContainerMotionTokens.profileFor(MotionSpeedPreset.SNAPPY)
        val reduced = ContainerMotionTokens.profileFor(MotionSpeedPreset.SMOOTH, reducedMotion = true)

        val elegantEnter = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, MotionSpeedPreset.ELEGANT)
        val smoothEnter = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, MotionSpeedPreset.SMOOTH)
        val snappyEnter = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, MotionSpeedPreset.SNAPPY)
        assertEquals(elegantEnter.stiffness, elegant.boundsSpring.stiffness, 0.01f)
        assertEquals(elegantEnter.dampingRatio, elegant.boundsSpring.dampingRatio, 0.001f)
        assertEquals(smoothEnter.stiffness, smooth.boundsSpring.stiffness, 0.01f)
        assertEquals(smoothEnter.dampingRatio, smooth.boundsSpring.dampingRatio, 0.001f)
        assertEquals(snappyEnter.stiffness, snappy.boundsSpring.stiffness, 0.01f)
        assertEquals(snappyEnter.dampingRatio, snappy.boundsSpring.dampingRatio, 0.001f)

        assertEquals(LinenMotion.responseToStiffness(0.285f), smooth.boundsSpring.stiffness, 0.01f)
        assertEquals(1.00f, smooth.boundsSpring.dampingRatio, 0.001f)
        assertEquals(1.95f, smooth.openInitialVelocity, 0.001f)
        assertEquals(LinenMotion.responseToStiffness(0.335f), smooth.closeSpring.stiffness, 0.01f)
        assertEquals(1.00f, smooth.closeSpring.dampingRatio, 0.001f)
        assertTrue(smooth.boundsSpring.stiffness in 460f..520f)
        assertTrue(smooth.closeSpring.stiffness in 340f..365f)
        assertEquals(LinenMotion.responseToStiffness(0.285f * 1.18f), elegant.boundsSpring.stiffness, 0.01f)
        assertEquals(1.00f, elegant.boundsSpring.dampingRatio, 0.001f)
        assertEquals(1.37f, elegant.openInitialVelocity, 0.001f)
        assertEquals(LinenMotion.responseToStiffness(0.335f * 1.18f), elegant.closeSpring.stiffness, 0.01f)
        assertEquals(LinenMotion.responseToStiffness(0.285f * 0.78f), snappy.boundsSpring.stiffness, 0.01f)
        assertEquals(1.00f, snappy.boundsSpring.dampingRatio, 0.001f)
        assertEquals(2.30f, snappy.openInitialVelocity, 0.001f)
        assertEquals(0.003f, ContainerMotionTokens.CLOSE_VISIBILITY_THRESHOLD, 0.00001f)

        // 收起弹簧：ContainerExit，比入场更干脆
        val elegantExit = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerExit, MotionSpeedPreset.ELEGANT)
        val smoothExit = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerExit, MotionSpeedPreset.SMOOTH)
        val snappyExit = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerExit, MotionSpeedPreset.SNAPPY)
        assertEquals(elegantExit.stiffness, elegant.closeSpring.stiffness, 0.01f)
        assertEquals(elegantExit.dampingRatio, elegant.closeSpring.dampingRatio, 0.001f)
        assertEquals(ContainerMotionTokens.CLOSE_VISIBILITY_THRESHOLD, elegant.closeSpring.visibilityThreshold ?: 0f, 0.00001f)
        assertEquals(smoothExit.stiffness, smooth.closeSpring.stiffness, 0.01f)
        assertEquals(smoothExit.dampingRatio, smooth.closeSpring.dampingRatio, 0.001f)
        assertEquals(ContainerMotionTokens.CLOSE_VISIBILITY_THRESHOLD, smooth.closeSpring.visibilityThreshold ?: 0f, 0.00001f)
        assertEquals(snappyExit.stiffness, snappy.closeSpring.stiffness, 0.01f)
        assertEquals(snappyExit.dampingRatio, snappy.closeSpring.dampingRatio, 0.001f)
        assertEquals(ContainerMotionTokens.CLOSE_VISIBILITY_THRESHOLD, snappy.closeSpring.visibilityThreshold ?: 0f, 0.00001f)
        listOf(elegant, smooth, snappy).forEach { profile ->
            assertEquals(
                ContainerMotionTokens.CLOSE_VISIBILITY_THRESHOLD,
                profile.predictiveCommitSpring.visibilityThreshold ?: 0f,
                0.00001f,
            )
        }
        // 收起弹簧同样严格零过冲
        listOf(elegant, smooth, snappy).forEach { profile ->
            assertTrue(
                "closeSpring must not overshoot for ${profile.preset}",
                analyticSpringPeak(
                    stiffness = profile.closeSpring.stiffness,
                    dampingRatio = profile.closeSpring.dampingRatio,
                    initialVelocity = 0f,
                ) <= 1.005f,
            )
        }

        // 展开正向爆发初速：v0² < stiffness（零过冲必要条件）+ 解析轨迹峰值 <= 1.005f
        listOf(elegant, smooth, snappy).forEach { profile ->
            val v0 = profile.openInitialVelocity
            assertTrue("v0 must be positive", v0 > 0f)
            assertTrue("v0² < stiffness must hold", v0 * v0 < profile.boundsSpring.stiffness)
            assertTrue("v0 < sqrt(stiffness) must hold", v0 < kotlin.math.sqrt(profile.boundsSpring.stiffness))
            assertTrue(
                "spring must not overshoot",
                analyticSpringPeak(
                    stiffness = profile.boundsSpring.stiffness,
                    dampingRatio = profile.boundsSpring.dampingRatio,
                    initialVelocity = v0,
                ) <= 1.005f,
            )
        }
        assertEquals(0f, reduced.openInitialVelocity, 0.0001f)

        // 周期 SNAPPY < SMOOTH < ELEGANT，对应刚度 SNAPPY > SMOOTH > ELEGANT
        assertTrue(snappy.boundsSpring.stiffness > smooth.boundsSpring.stiffness)
        assertTrue(smooth.boundsSpring.stiffness > elegant.boundsSpring.stiffness)
        assertTrue(snappy.tabExpandSpring.stiffness > smooth.tabExpandSpring.stiffness)
        assertTrue(smooth.tabExpandSpring.stiffness > elegant.tabExpandSpring.stiffness)

        // Default BoundsSpring matches new default SMOOTH tier
        assertEquals(smooth.boundsSpring.stiffness, ContainerMotionTokens.BoundsSpring.stiffness, 0.01f)

        // 系统「移除动画」不占用用户档位：禁用容器形变与景深模糊，退化为 120ms 轻量淡入淡出
        assertTrue(elegant.isContainerTransformEnabled && elegant.isDepthBlurEnabled)
        assertTrue(smooth.isContainerTransformEnabled && smooth.isDepthBlurEnabled)
        assertTrue(snappy.isContainerTransformEnabled && snappy.isDepthBlurEnabled)
        assertTrue(!reduced.isContainerTransformEnabled)
        assertTrue(!reduced.isDepthBlurEnabled)
        assertEquals(120, reduced.fadeDurationMs)

        // 起飞即并发的静默滚动时长：随档位收紧，系统移除动画时归零
        assertEquals(360, elegant.silentScrollMs)
        assertEquals(300, smooth.silentScrollMs)
        assertEquals(240, snappy.silentScrollMs)
        assertEquals(0, reduced.silentScrollMs)
    }

    @Test
    fun `staggered crossfade eliminates dual-title ghosting while keeping surface opaque down to 0_06f`() {
        // High-contrast opening: source fades 0 -> 0.19 (EaseOut); target enters 0.18 -> 0.54 (EaseOutCubic)
        assertEquals(1f, ContainerMotionTokens.computeSourceContentAlpha(0f, isClosing = false), 0.001f)
        assertEquals(0.25f, ContainerMotionTokens.computeSourceContentAlpha(0.095f, isClosing = false), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeSourceContentAlpha(0.19f, isClosing = false), 0.001f)

        assertEquals(0f, ContainerMotionTokens.computeTargetContentAlpha(0.18f, isClosing = false), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeTargetContentAlpha(0.54f, isClosing = false), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeTargetContentAlpha(0.80f, isClosing = false), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeTargetContentAlpha(1f, isClosing = false), 0.001f)

        // High-contrast closing: target 0.90 -> 0.315; source snapshot 0.34 -> 0.18 (EaseOut fast reveal)
        assertEquals(1f, ContainerMotionTokens.computeTargetContentAlpha(0.90f, isClosing = true), 0.001f)
        assertEquals(0.5f, ContainerMotionTokens.computeTargetContentAlpha(0.6075f, isClosing = true), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeTargetContentAlpha(0.315f, isClosing = true), 0.001f)

        assertEquals(0f, ContainerMotionTokens.computeSourceContentAlpha(0.34f, isClosing = true), 0.001f)
        assertEquals(0.75f, ContainerMotionTokens.computeSourceContentAlpha(0.26f, isClosing = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSourceContentAlpha(0.18f, isClosing = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSourceContentAlpha(0.02f, isClosing = true), 0.001f)

        // Low-contrast opening: source 0 -> 0.24, target 0.14 -> 0.56
        assertEquals(0.25f, ContainerMotionTokens.computeSourceContentAlpha(0.12f, isClosing = false, isHighContrast = false), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeSourceContentAlpha(0.24f, isClosing = false, isHighContrast = false), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeTargetContentAlpha(0.14f, isClosing = false, isHighContrast = false), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeTargetContentAlpha(0.56f, isClosing = false, isHighContrast = false), 0.001f)

        // Low-contrast closing: target 0.90 -> 0.34, source 0.50 -> 0.20 (eliminates 1-frame empty solid shell)
        assertEquals(
            0f,
            ContainerMotionTokens.computeTargetContentAlpha(0.34f, isClosing = true, isHighContrast = false),
            0.001f,
        )
        assertEquals(
            0.5f,
            ContainerMotionTokens.computeTargetContentAlpha(0.62f, isClosing = true, isHighContrast = false),
            0.001f,
        )
        assertEquals(
            0f,
            ContainerMotionTokens.computeSourceContentAlpha(0.50f, isClosing = true, isHighContrast = false),
            0.001f,
        )
        assertEquals(
            0.5f,
            ContainerMotionTokens.computeSourceContentAlpha(0.35f, isClosing = true, isHighContrast = false),
            0.001f,
        )
        assertEquals(
            1f,
            ContainerMotionTokens.computeSourceContentAlpha(0.20f, isClosing = true, isHighContrast = false),
            0.001f,
        )

        // Zero source ghosting throughout the main flight window (0.19..0.95 on open; 0.34..0.95 on close)
        for (step in 19..95) {
            val p = step / 100f
            assertEquals(
                "No source ghosting at p=$p when opening",
                0f,
                ContainerMotionTokens.computeSourceContentAlpha(p, isClosing = false),
                0.001f,
            )
        }
        for (step in 34..95) {
            val p = step / 100f
            assertEquals(
                "No source ghosting at p=$p when closing",
                0f,
                ContainerMotionTokens.computeSourceContentAlpha(p, isClosing = true),
                0.001f,
            )
        }

        // Solid (non-dashed) cards keep opaque surface strictly 1f for all p >= 0f when anchor is valid
        assertEquals(1f, ContainerMotionTokens.computeContainerSurfaceAlpha(0.50f, hasValidAnchor = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeContainerSurfaceAlpha(0.10f, hasValidAnchor = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeContainerSurfaceAlpha(0.05f, hasValidAnchor = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeContainerSurfaceAlpha(0.02f, hasValidAnchor = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeContainerSurfaceAlpha(0f, hasValidAnchor = true), 0.001f)
    }

    @Test
    fun `opening fade-through hands off with no overlapping high alpha`() {
        for (step in 0..200) {
            val p = step / 200f
            val src = ContainerMotionTokens.computeSourceContentAlpha(p, isClosing = false, isHighContrast = true)
            val tgt = ContainerMotionTokens.computeTargetContentAlpha(p, isClosing = false, isHighContrast = true)
            assertTrue(
                "High-contrast opening source/target overlap at p=$p (src=$src, tgt=$tgt)",
                src <= 0.05f || tgt <= 0.05f,
            )
        }
        assertEquals(0f, ContainerMotionTokens.computeSourceContentAlpha(0.19f, isClosing = false, isHighContrast = true), 0.001f)
        assertTrue(ContainerMotionTokens.computeTargetContentAlpha(0.19f, isClosing = false, isHighContrast = true) > 0f)
    }

    @Test
    fun `low and high contrast open and close curves eliminate blank dead zones and compress gray bridge`() {
        // 低色差同色系源（Bento / Chronos 列表行 / 课表卡 / + / 设置行）：展开与收起全程零空窗且低透明度区交接不叠字
        for (step in 0..400) {
            val p = step / 400f
            val openSrc = ContainerMotionTokens.computeSourceContentAlpha(p, isClosing = false, isHighContrast = false)
            val openTgt = ContainerMotionTokens.computeTargetContentAlpha(p, isClosing = false, isHighContrast = false)
            assertTrue(
                "Low-contrast opening blank dead zone at p=$p (src=$openSrc, tgt=$openTgt)",
                maxOf(openSrc, openTgt) >= 0.10f,
            )
            assertTrue(
                "Low-contrast opening dual-text overlap at p=$p (src=$openSrc, tgt=$openTgt)",
                minOf(openSrc, openTgt) <= 0.15f,
            )

            val closeSrc = ContainerMotionTokens.computeSourceContentAlpha(p, isClosing = true, isHighContrast = false)
            val closeTgt = ContainerMotionTokens.computeTargetContentAlpha(p, isClosing = true, isHighContrast = false)
            assertTrue(
                "Low-contrast closing blank shell at p=$p (src=$closeSrc, tgt=$closeTgt)",
                maxOf(closeSrc, closeTgt) >= 0.08f,
            )
            assertTrue(
                "Low-contrast closing dual-text overlap at p=$p (src=$closeSrc, tgt=$closeTgt)",
                minOf(closeSrc, closeTgt) <= 0.10f,
            )
        }

        // 高反差反色源（深色白色 Hero 卡 / + 添加课程）：展开与收起全程零灰空帧且无高透明叠字
        for (step in 0..400) {
            val p = step / 400f
            val openSrc = ContainerMotionTokens.computeSourceContentAlpha(p, isClosing = false, isHighContrast = true)
            val openTgt = ContainerMotionTokens.computeTargetContentAlpha(p, isClosing = false, isHighContrast = true)
            assertTrue(
                "High-contrast opening blank dead zone at p=$p (src=$openSrc, tgt=$openTgt)",
                maxOf(openSrc, openTgt) > 0.0005f,
            )
            assertTrue(
                "High-contrast opening text clash at p=$p (src=$openSrc, tgt=$openTgt)",
                minOf(openSrc, openTgt) <= 0.05f,
            )

            val closeSrc = ContainerMotionTokens.computeSourceContentAlpha(p, isClosing = true, isHighContrast = true)
            val closeTgt = ContainerMotionTokens.computeTargetContentAlpha(p, isClosing = true, isHighContrast = true)
            assertTrue(
                "High-contrast closing blank gray frame at p=$p (src=$closeSrc, tgt=$closeTgt)",
                maxOf(closeSrc, closeTgt) > 0.004f,
            )
            assertTrue(
                "High-contrast closing text clash at p=$p (src=$closeSrc, tgt=$closeTgt)",
                minOf(closeSrc, closeTgt) <= 0.01f,
            )
        }
    }

    @Test
    fun `source snapshot scale never exceeds 1_0x for narrow 7-column course cards`() {
        // 7-column narrow card (144px wide) inside wide mid-flight container (420px / 1080px): MUST stay clamped at 1.0x!
        assertEquals(1f, ContainerMotionTokens.computeSourceSnapshotScale(containerWidthPx = 420f, sourceWidthPx = 144f), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeSourceSnapshotScale(containerWidthPx = 1080f, sourceWidthPx = 144f), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeSourceSnapshotScale(containerWidthPx = 144f, sourceWidthPx = 144f), 0.0001f)
        // Only scales down if container is somehow narrower than source
        assertEquals(0.5f, ContainerMotionTokens.computeSourceSnapshotScale(containerWidthPx = 72f, sourceWidthPx = 144f), 0.0001f)
        assertEquals(0.01f, ContainerMotionTokens.computeSourceSnapshotScale(containerWidthPx = 0f, sourceWidthPx = 144f), 0.0001f)
        // 大尺寸卡片允许轻微舒展到 1.04x
        assertEquals(
            1.04f,
            ContainerMotionTokens.computeSourceSnapshotScale(
                containerWidthPx = 200f,
                sourceWidthPx = 144f,
                maxScale = 1.04f,
            ),
            0.0001f,
        )
    }

    @Test
    fun `bottom-occluded course cards clip cleanly above floating tab bar and freeze bar top during depth scale`() {
        val registry = MotionAnchorRegistry()
        val viewport = Size(1080f, 2400f)
        val gridViewport = Rect(0f, 260f, 1080f, 2320f)
        val floatingBarTopPx = 2120f
        val bottomItemKey = SharedMotionKeys.item("week_13", id = 99L, slot = "5:8")

        // Register stationary bottom floating bar top
        registry.updateBottomOccludingTopPx(floatingBarTopPx)

        // Course card spans y=1900..2260 (partially behind the floating tab bar at y=2120)
        registry.registerOrUpdate(
            key = bottomItemKey,
            boundsInRoot = Rect(740f, 1900f, 890f, 2260f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = gridViewport,
            respectBottomOccludingBar = true,
        )

        val clipped = registry.resolveValidBounds(bottomItemKey, viewport)
        assertNotNull(clipped)
        assertEquals(1900f, clipped!!.top, 0.01f)
        assertEquals(floatingBarTopPx, clipped.bottom, 0.01f)

        // During depth scale freeze, shifted floating bar top (e.g. 2060f) MUST NOT overwrite stationary top
        registry.bindFreezeUpdatesProvider { true }
        registry.updateBottomOccludingTopPx(2060f)
        assertEquals(floatingBarTopPx, registry.getBottomOccludingTopPx()!!, 0.01f)
        assertEquals(floatingBarTopPx, registry.resolveValidBounds(bottomItemKey, viewport)!!.bottom, 0.01f)

        // Card completely hidden below floating bar -> returns null for safe shrink-fade fallback
        registry.bindFreezeUpdatesProvider { false }
        registry.registerOrUpdate(
            key = bottomItemKey,
            boundsInRoot = Rect(740f, 2115f, 890f, 2340f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = gridViewport,
            respectBottomOccludingBar = true,
        )
        assertNull(registry.resolveValidBounds(bottomItemKey, viewport))
    }

    @Test
    fun `flight corner radius interpolates smoothly from source to screen and respects container height cap`() {
        val screenCorner = 38f
        val start = ContainerMotionTokens.computeFlightCornerRadiusDp(
            progress = 0f,
            sourceCornerDp = 12f,
            screenCornerDp = screenCorner,
        )
        val mid = ContainerMotionTokens.computeFlightCornerRadiusDp(
            progress = 0.5f,
            sourceCornerDp = 12f,
            screenCornerDp = screenCorner,
        )
        val end = ContainerMotionTokens.computeFlightCornerRadiusDp(
            progress = 1f,
            sourceCornerDp = 12f,
            screenCornerDp = screenCorner,
        )

        assertEquals(12f, start, 0.01f)
        assertEquals(25f, mid, 0.01f) // 12 + (38 - 12) * smoothstep(0.5) = 25，无 28dp 强跳变
        assertEquals(screenCorner, end, 0.01f)

        // Flat screen (0dp physical corner) interpolates directly without forced 28dp arch
        val flatMid = ContainerMotionTokens.computeFlightCornerRadiusDp(
            progress = 0.5f,
            sourceCornerDp = 10f,
            screenCornerDp = 0f,
        )
        val flatEnd = ContainerMotionTokens.computeFlightCornerRadiusDp(
            progress = 1f,
            sourceCornerDp = 10f,
            screenCornerDp = 0f,
        )
        assertEquals(5f, flatMid, 0.01f)
        assertEquals(0f, flatEnd, 0.01f)

        // 设置行小高度时圆角必须受当前容器高度一半（48dp -> 24dp）约束，不能跳成扁胶囊
        val smallRowMid = ContainerMotionTokens.computeFlightCornerRadiusDp(
            progress = 0.5f,
            sourceCornerDp = 16f,
            screenCornerDp = screenCorner,
            containerHeightPx = 48f * 3f,
            density = 3f,
        )
        assertEquals(24f, smallRowMid, 0.01f)
    }

    @Test
    fun `container rect uses independent four edge interpolation and exact source endpoints`() {
        val source = Rect(1216f, 612f, 1260f, 656f)
        val full = Rect(0f, 0f, 1272f, 2768f)

        assertEquals(source, ContainerMotionTokens.computeContainerRect(source, full, 0f))
        assertEquals(full, ContainerMotionTokens.computeContainerRect(source, full, 1f))

        assertEquals(0f, ContainerMotionTokens.computeGeometricAxisProgress(source.width, full.width, 0f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeGeometricAxisProgress(source.width, full.width, 1f), 0.001f)
        val axis = ContainerMotionTokens.computeGeometricAxisProgress(source.width, full.width, 0.10f)
        assertTrue("geometric axis must stay near source at p=0.1", axis in 0f..0.05f)

        val half = ContainerMotionTokens.computeContainerRect(source, full, 0.5f)
        // 几何比例映射：p=0.5 时两轴都明显比简单线性中点更贴近源矩形
        assertTrue(half.height < (source.height + full.height) / 2f)
        assertTrue(half.width < (source.width + full.width) / 2f)

        // 圆形源（38dp × 38dp，19dp 圆角）：比例主导圆角，0 严格等于 19dp，1 严格等于屏圆角 38dp，中段保持液态圆球
        val circle38 = Rect(360f, 52f, 398f, 90f)
        val screenDp = Rect(0f, 0f, 412f, 896f)
        val circleHalf = ContainerMotionTokens.computeContainerRect(circle38, screenDp, 0.5f)
        assertEquals(
            19f,
            ContainerMotionTokens.computeContainerCornerRadiusDp(
                sourceCornerDp = 19f,
                screenCornerDp = 38f,
                progress = 0f,
                sourceRect = circle38,
                targetRect = screenDp,
                currentRect = circle38,
                density = 1f,
            ),
            0.001f,
        )
        assertEquals(
            38f,
            ContainerMotionTokens.computeContainerCornerRadiusDp(
                sourceCornerDp = 19f,
                screenCornerDp = 38f,
                progress = 1f,
                sourceRect = circle38,
                targetRect = screenDp,
                currentRect = screenDp,
                density = 1f,
            ),
            0.001f,
        )
        val midCorner = ContainerMotionTokens.computeContainerCornerRadiusDp(
            sourceCornerDp = 19f,
            screenCornerDp = 38f,
            progress = 0.5f,
            sourceRect = circle38,
            targetRect = screenDp,
            currentRect = circleHalf,
            density = 1f,
        )
        assertEquals(28.5f, midCorner, 0.01f)
        assertTrue(midCorner <= minOf(circleHalf.width, circleHalf.height) / 2f + 0.01f)

        // 缩回中段目标内容仍未清零（0.34 才完全退净）
        assertTrue(ContainerMotionTokens.computeTargetContentAlpha(0.5f, isClosing = true) > 0f)

        // 落地阴影 0.04 -> 0.22 提前归零
        assertEquals(0f, ContainerMotionTokens.computeLandingShadowFade(0.04f), 0.001f)
        assertTrue(ContainerMotionTokens.computeLandingShadowFade(0.13f) in 0.45f..0.55f)
        assertEquals(1f, ContainerMotionTokens.computeLandingShadowFade(0.22f), 0.001f)
    }

    @Test
    fun `narrow vertical course card corner radius stays below sausage ratio cap and converges smoothly`() {
        // 模拟 PMW110 7 列窄竖课表卡（54dp × 130dp，12dp 圆角）展开至全屏（412dp × 896dp，38dp 屏圆角）
        val density = 3f
        val narrowCard = Rect(60f * density, 220f * density, 114f * density, 350f * density)
        val fullScreen = Rect(0f, 0f, 412f * density, 896f * density)
        val sourceCorner = 12f
        val screenCorner = 38f
        val expectedMaxRatio = maxOf((sourceCorner / 54f).coerceIn(0.08f, 0.32f) + 0.04f, 0.24f)

        assertEquals(
            sourceCorner,
            ContainerMotionTokens.computeContainerCornerRadiusDp(
                sourceCornerDp = sourceCorner,
                screenCornerDp = screenCorner,
                progress = 0f,
                sourceRect = narrowCard,
                targetRect = fullScreen,
                currentRect = narrowCard,
                density = density,
            ),
            0.001f,
        )
        assertEquals(
            screenCorner,
            ContainerMotionTokens.computeContainerCornerRadiusDp(
                sourceCornerDp = sourceCorner,
                screenCornerDp = screenCorner,
                progress = 1f,
                sourceRect = narrowCard,
                targetRect = fullScreen,
                currentRect = fullScreen,
                density = density,
            ),
            0.001f,
        )

        var prevCorner = sourceCorner
        for (step in 1..200) {
            val p = step / 200f
            val curRect = ContainerMotionTokens.computeContainerRect(narrowCard, fullScreen, p)
            val curMinorDp = minOf(curRect.width, curRect.height) / density
            val corner = ContainerMotionTokens.computeContainerCornerRadiusDp(
                sourceCornerDp = sourceCorner,
                screenCornerDp = screenCorner,
                progress = p,
                sourceRect = narrowCard,
                targetRect = fullScreen,
                currentRect = curRect,
                density = density,
            )
            val ratio = corner / curMinorDp
            assertTrue(
                "Narrow card turned sausage-like at p=$p (corner=$corner, curMinor=$curMinorDp, ratio=$ratio)",
                ratio <= expectedMaxRatio + 0.001f,
            )
            // 落位尾段（p <= 0.20）单步变化平滑无硬切
            if (p <= 0.20f) {
                assertTrue(
                    "Landing corner jump too steep at p=$p (prev=$prevCorner, cur=$corner)",
                    kotlin.math.abs(corner - prevCorner) <= 0.5f,
                )
            }
            prevCorner = corner
        }
    }

    @Test
    fun `circle and pill sources interpolate corners smoothly toward screen corner without forced 28dp jump`() {
        val density = 3f
        // 顶栏 42dp 圆形 + 按钮 & 140×42dp 空态「+ 添加课程」胶囊
        val circlePlus = Rect(354f * density, 52f * density, 396f * density, 94f * density)
        val addPill = Rect(136f * density, 360f * density, 276f * density, 402f * density)
        val fullScreen = Rect(0f, 0f, 412f * density, 896f * density)

        listOf(circlePlus to 21f, addPill to 21f).forEach { (srcRect, srcCorner) ->
            val rectAt25 = ContainerMotionTokens.computeContainerRect(srcRect, fullScreen, 0.25f)
            val minorAt25Dp = minOf(rectAt25.width, rectAt25.height) / density
            val cornerAt25 = ContainerMotionTokens.computeContainerCornerRadiusDp(
                sourceCornerDp = srcCorner,
                screenCornerDp = 38f,
                progress = 0.25f,
                sourceRect = srcRect,
                targetRect = fullScreen,
                currentRect = rectAt25,
                density = density,
            )
            val eased25 = 0.25f * 0.25f * (3f - 2f * 0.25f)
            val expected = minOf(srcCorner + (38f - srcCorner) * eased25, minorAt25Dp / 2f)
            assertEquals(expected, cornerAt25, 0.01f)
            assertTrue(
                "Corner must stay bounded by half of current minor side",
                cornerAt25 <= minorAt25Dp / 2f + 0.001f,
            )
            assertEquals(
                srcCorner,
                ContainerMotionTokens.computeContainerCornerRadiusDp(
                    sourceCornerDp = srcCorner,
                    screenCornerDp = 38f,
                    progress = 0f,
                    sourceRect = srcRect,
                    targetRect = fullScreen,
                    currentRect = srcRect,
                    density = density,
                ),
                0.001f,
            )
            assertEquals(
                38f,
                ContainerMotionTokens.computeContainerCornerRadiusDp(
                    sourceCornerDp = srcCorner,
                    screenCornerDp = 38f,
                    progress = 1f,
                    sourceRect = srcRect,
                    targetRect = fullScreen,
                    currentRect = fullScreen,
                    density = density,
                ),
                0.001f,
            )
        }
    }

    @Test
    fun `high scale-ratio axis converges tighter at low progress while remaining monotonic`() {
        // 低缩放比轴（如设置行宽度 380 -> 412，约 1.08x）与高缩放比轴（如设置行高度 52 -> 896，约 17.2x / 胶囊 42 -> 896，约 21.3x）
        val lowRatioProgress = ContainerMotionTokens.computeGeometricAxisProgress(srcSize = 380f, dstSize = 412f, p = 0.20f)
        val highRatioProgress = ContainerMotionTokens.computeGeometricAxisProgress(srcSize = 42f, dstSize = 896f, p = 0.20f)
        assertTrue(
            "High scale-ratio axis ($highRatioProgress) should converge significantly tighter at p=0.20 than low-ratio axis ($lowRatioProgress)",
            highRatioProgress < lowRatioProgress * 0.35f,
        )

        // 20x 胶囊与 16x 设置单行、5x 课表卡在低进度段更紧凑，彻底压实下方空底尾巴
        val pillHeightAt20 = 42f + (896f - 42f) * highRatioProgress
        assertTrue("20x pill height at p=0.20 should stay sleek (< 64dp), was $pillHeightAt20", pillHeightAt20 < 64f)

        val rowHeightAt15 = 52f + (896f - 52f) * ContainerMotionTokens.computeGeometricAxisProgress(52f, 896f, 0.15f)
        assertTrue("16x setting row height at p=0.15 should compress tightly (< 69dp), was $rowHeightAt15", rowHeightAt15 < 69f)

        val cardHeightAt15 = 130f + (896f - 130f) * ContainerMotionTokens.computeGeometricAxisProgress(130f, 896f, 0.15f)
        assertTrue("6.9x course card height at p=0.15 should compress tightly (< 166dp), was $cardHeightAt15", cardHeightAt15 < 166f)

        // 全区间端点精确且严格单调
        var prev = 0f
        for (step in 0..200) {
            val p = step / 200f
            val v = ContainerMotionTokens.computeGeometricAxisProgress(42f, 896f, p)
            assertTrue("Must be monotonic at p=$p", v >= prev - 0.0001f)
            prev = v
        }
        assertEquals(0f, ContainerMotionTokens.computeGeometricAxisProgress(42f, 896f, 0f), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeGeometricAxisProgress(42f, 896f, 1f), 0.0001f)
    }

    @Test
    fun `high contrast pill close fills container bounds smoothly without nested double pill`() {
        val density = 3f
        val addPill = Rect(136f * density, 360f * density, 276f * density, 402f * density)
        val fullScreen = Rect(0f, 0f, 412f * density, 896f * density)

        assertTrue(
            ContainerMotionTokens.isPillOrCircleSource(
                sourceCornerDp = 21f,
                sourceWidthPx = addPill.width,
                sourceHeightPx = addPill.height,
                density = density,
            ),
        )
        assertFalse(
            ContainerMotionTokens.isPillOrCircleSource(
                sourceCornerDp = 13f,
                sourceWidthPx = 54f * density,
                sourceHeightPx = 130f * density,
                density = density,
            ),
        )

        // 收起中段 p=0.28..0.00：源胶囊等比覆盖当前容器四边，外层圆角裁切后无双边界套娃，p=0 严格回到 1f
        var prevScale = Float.MAX_VALUE
        for (step in 28 downTo 0) {
            val p = step / 100f
            val cur = ContainerMotionTokens.computeContainerRect(addPill, fullScreen, p)
            val scale = ContainerMotionTokens.computeHighContrastPillSnapshotScale(
                containerWidthPx = cur.width,
                containerHeightPx = cur.height,
                sourceWidthPx = addPill.width,
                sourceHeightPx = addPill.height,
            )
            assertTrue("Scale must cover container width at p=$p", addPill.width * scale >= cur.width - 0.5f)
            assertTrue("Scale must cover container height at p=$p", addPill.height * scale >= cur.height - 0.5f)
            assertTrue("Scale must shrink monotonically during close at p=$p", scale <= prevScale + 0.001f)
            prevScale = scale
        }
        assertEquals(
            1f,
            ContainerMotionTokens.computeHighContrastPillSnapshotScale(
                containerWidthPx = addPill.width,
                containerHeightPx = addPill.height,
                sourceWidthPx = addPill.width,
                sourceHeightPx = addPill.height,
            ),
            0.0001f,
        )
    }

    @Test
    fun `close depth anchor starts at one for regular back and keeps predictive dim`() {
        // 静止全屏普通返回：即使当前 effectiveDepth 被读成 0，也必须从 1f 起步
        assertEquals(
            1f,
            ContainerMotionTokens.computeCloseDepthAnchor(1f, 0f, 0f, blurEnabled = true),
            0.001f,
        )
        // 已跟手减轻模糊：继承当前有效深度，不反向加重
        assertEquals(
            0.42f,
            ContainerMotionTokens.computeCloseDepthAnchor(1f, 0.30f, 0.42f, blurEnabled = true),
            0.001f,
        )
        assertEquals(
            0f,
            ContainerMotionTokens.computeCloseDepthAnchor(1f, 0f, 1f, blurEnabled = false),
            0.001f,
        )
    }

    @Test
    fun `first predictive event ignores stale drag rect and keeps full screen continuity`() {
        val rootW = 1080f
        val rootH = 2400f
        val expected = ContainerMotionTokens.computePredictiveBackRect(
            progress = 0.01f,
            swipeEdge = 1,
            touchYDeltaPx = 0f,
            rootWidthPx = rootW,
            rootHeightPx = rootH,
        )
        val actual = ContainerMotionTokens.computePredictiveDragRect(
            predictiveProgress = 0.01f,
            swipeEdge = 1,
            touchYDeltaPx = 0f,
            rootWidthPx = rootW,
            rootHeightPx = rootH,
            flightBoundsProgress = 1f,
            openingAxisProgress = 1f,
            dragStartRect = Rect.Zero,
        )
        assertEquals(expected, actual)
        assertTrue("first predictive frame must not jump half-screen", actual.width > rootW * 0.95f)
        assertEquals(
            "zero first-frame touch delta must keep the window vertically centered",
            (rootH - actual.height) / 2f,
            actual.top,
            0.001f,
        )
    }

    @Test
    fun `depth blur quantizes cleanly and releases completely at rest`() {
        assertEquals(0f, ContainerMotionTokens.computeDepthBlurDp(0f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeDepthBlurDp(0.001f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeDepthBlurDp(0.003f), 0.001f)
        assertEquals(9f, ContainerMotionTokens.computeDepthBlurDp(0.5f), 0.001f)
        assertEquals(18f, ContainerMotionTokens.computeDepthBlurDp(1f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeDepthScale(0f), 0.001f)
        assertEquals(0.945f, ContainerMotionTokens.computeDepthScale(1f), 0.001f)
        // 浅色模式 scrim 上限 0.10 保持通透不发脏，深色维持 0.32 基线
        assertEquals(0.10f, ContainerMotionTokens.computeDepthScrimAlpha(1f, isDark = false), 0.001f)
        assertEquals(0.32f, ContainerMotionTokens.computeDepthScrimAlpha(1f, isDark = true), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeDepthScrimAlpha(0f, isDark = false), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeDepthScrimAlpha(0f, isDark = true), 0.001f)
        assertTrue(
            ContainerMotionTokens.computeDepthScrimAlpha(1f, isDark = true) >
                ContainerMotionTokens.computeDepthScrimAlpha(1f, isDark = false),
        )
    }

    @Test
    fun `bounds progress keeps early flight intact and settles to full screen by 0_985f`() {
        assertEquals(0f, ContainerMotionTokens.computeContainerBoundsProgress(0f), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeContainerBoundsProgress(0.5f), 0.0001f)
        assertEquals(0.88f, ContainerMotionTokens.computeContainerBoundsProgress(0.88f), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeContainerBoundsProgress(0.985f), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeContainerBoundsProgress(1f), 0.0001f)

        var previous = 0f
        for (step in 0..200) {
            val mapped = ContainerMotionTokens.computeContainerBoundsProgress(step / 200f)
            assertTrue("mapping must stay monotonic at p=$step", mapped >= previous - 0.0001f)
            assertTrue("mapping must never exceed 1f at p=$step", mapped <= 1f + 0.0001f)
            previous = mapped
        }

        // Tail compression: by p=0.95 the frame is already closer to full than the raw progress
        val tail = ContainerMotionTokens.computeContainerBoundsProgress(0.95f)
        assertTrue(tail > 0.95f && tail < 1f)

        // C1 continuity at the 0.88f join
        val justBefore = ContainerMotionTokens.computeContainerBoundsProgress(0.8799f)
        val justAfter = ContainerMotionTokens.computeContainerBoundsProgress(0.8801f)
        assertTrue(kotlin.math.abs(justAfter - justBefore) < 0.002f)
    }

    @Test
    fun `container surface deadlocks fully opaque for solid cards and keeps dashed fade rules`() {
        // 非虚线卡在有有效锚点时，对 p >= 0f 全程严格 1f 绝对不透明（防止首帧门控或收起末段透底重影）
        listOf(0f, 0.02f, 0.05f, 0.10f, 0.50f, 1f).forEach { p ->
            assertEquals(
                "Solid card must stay strictly opaque at p=$p",
                1f,
                ContainerMotionTokens.computeContainerSurfaceAlpha(
                    progress = p,
                    hasValidAnchor = true,
                    contentVisible = false,
                    isDashedCard = false,
                ),
                0.0001f,
            )
        }
        // 虚线卡保留低进度平滑交接语义
        assertEquals(
            1f,
            ContainerMotionTokens.computeContainerSurfaceAlpha(0f, hasValidAnchor = true, contentVisible = true, isDashedCard = true),
            0.0001f,
        )
        assertEquals(
            0.5f,
            ContainerMotionTokens.computeContainerSurfaceAlpha(0.03f, hasValidAnchor = true, contentVisible = false, isDashedCard = true),
            0.0001f,
        )
        assertEquals(
            1f,
            ContainerMotionTokens.computeContainerSurfaceAlpha(0.06f, hasValidAnchor = true, contentVisible = false, isDashedCard = true),
            0.0001f,
        )
        assertEquals(
            0f,
            ContainerMotionTokens.computeContainerSurfaceAlpha(0f, hasValidAnchor = true, contentVisible = false, isDashedCard = true),
            0.0001f,
        )
        // Anchor-less fallback keeps fading with raw progress even when content is visible
        assertEquals(
            0.5f,
            ContainerMotionTokens.computeContainerSurfaceAlpha(0.5f, hasValidAnchor = false, contentVisible = true),
            0.0001f,
        )
    }

    @Test
    fun `target top inset compensation cancels statusBar padding when tucked below status bar and zeroes smoothly at fullscreen`() {
        // 满屏贴顶 (p=1 或 containerTop=0) 严格归零，保留完整状态栏避让
        assertEquals(0f, ContainerMotionTokens.computeTargetTopInsetCompensationPx(300f, 120f, 1f), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeTargetTopInsetCompensationPx(0f, 120f, 0f), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeTargetTopInsetCompensationPx(-20f, 120f, 0.2f), 0.0001f)

        // 缩回态 (top=300, statusBar=120, p=0) 返回 -120f；当 top < statusBar 时受 min(top, statusBar) 钳制
        assertEquals(-120f, ContainerMotionTokens.computeTargetTopInsetCompensationPx(300f, 120f, 0f), 0.0001f)
        assertEquals(-80f, ContainerMotionTokens.computeTargetTopInsetCompensationPx(80f, 120f, 0f), 0.0001f)
        assertEquals(-60f, ContainerMotionTokens.computeTargetTopInsetCompensationPx(300f, 120f, 0.5f), 0.0001f)

        // 随 progress 从 0 -> 1 单调平滑递增归零（-120f -> 0f）
        var prev = Float.NEGATIVE_INFINITY
        for (step in 0..100) {
            val p = step / 100f
            val comp = ContainerMotionTokens.computeTargetTopInsetCompensationPx(300f, 120f, p)
            assertTrue("Compensation must be non-positive at p=$p", comp <= 0.0001f)
            assertTrue("Compensation must increase monotonically toward 0 at p=$p", comp >= prev - 0.0001f)
            prev = comp
        }
        assertEquals(0f, prev, 0.0001f)
    }

    @Test
    fun `surface color keeps source tint until landing and dashed backing fades only in final 0_14f`() {
        // 高反差源：展开 0.08..0.26，收起 0.24..0.36（紧贴源胶囊切黑完成段）
        assertEquals(0f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.08f, isClosing = false, isHighContrast = true), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.17f, isClosing = false, isHighContrast = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.26f, isClosing = false, isHighContrast = true), 0.0001f)

        assertEquals(0f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.24f, isClosing = true, isHighContrast = true), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.30f, isClosing = true, isHighContrast = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.36f, isClosing = true, isHighContrast = true), 0.0001f)

        // 低色差源：展开 0.00..0.30，收起 0.16..0.68（彩色课程块落地前提前恢复原本淡彩底色）
        assertEquals(0f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0f, isClosing = false, isHighContrast = false), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.15f, isClosing = false, isHighContrast = false), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.30f, isClosing = false, isHighContrast = false), 0.0001f)

        assertEquals(0f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.16f, isClosing = true, isHighContrast = false), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.42f, isClosing = true, isHighContrast = false), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeSurfaceColorBlendProgress(0.68f, isClosing = true, isHighContrast = false), 0.0001f)

        // Dashed non-current-week card: solid backing held above 0.14f, then smoothstep down to zero
        assertEquals(1f, ContainerMotionTokens.computeDashedSurfaceFillAlpha(0.50f), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeDashedSurfaceFillAlpha(0.14f), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeDashedSurfaceFillAlpha(0.07f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeDashedSurfaceFillAlpha(0f), 0.0001f)
    }

    @Test
    fun `bottom bar shadow inset clips anchors once without touching the sampled bar top`() {
        val viewport = Rect(0f, 0f, 1080f, 2400f)
        val barTop = 2120f
        val card = Rect(100f, 1900f, 300f, 2260f)

        val clipped = ContainerMotionTokens.clipAnchorToVisibleBounds(
            rawBounds = card,
            viewportClipRect = viewport,
            bottomOccludingTopPx = barTop,
            bottomInsetPx = 15f,
        )
        assertNotNull(clipped)
        assertEquals(barTop - 15f, clipped!!.bottom, 0.01f)

        // Default inset preserves legacy behavior exactly
        val legacy = ContainerMotionTokens.clipAnchorToVisibleBounds(card, viewport, barTop)
        assertEquals(barTop, legacy!!.bottom, 0.01f)

        // Card entirely inside the shadow safety band -> safe shrink-fade fallback
        assertNull(
            ContainerMotionTokens.clipAnchorToVisibleBounds(
                rawBounds = Rect(100f, 2118f, 300f, 2300f),
                viewportClipRect = viewport,
                bottomOccludingTopPx = barTop,
                bottomInsetPx = 15f,
            ),
        )
    }

    @Test
    fun `anchor registry applies bottom inset only for bar-respecting anchors`() {
        val registry = MotionAnchorRegistry()
        val viewport = Size(1080f, 2400f)
        val key = SharedMotionKeys.item("week_13", id = 123L, slot = "4:8")
        registry.updateBottomOccludingTopPx(2120f)

        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(740f, 1900f, 890f, 2260f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = Rect(0f, 260f, 1080f, 2320f),
            respectBottomOccludingBar = true,
            bottomOccludingInsetPx = 15f,
        )
        assertEquals(2120f - 15f, registry.resolveValidBounds(key, viewport)!!.bottom, 0.01f)

        // Non-bar anchors ignore the inset entirely
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(740f, 1900f, 890f, 2260f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            respectBottomOccludingBar = false,
            bottomOccludingInsetPx = 15f,
        )
        assertEquals(2260f, registry.resolveValidBounds(key, viewport)!!.bottom, 0.01f)
    }

    @Test
    fun `2D predictive back shifts opposite to swipe edge and applies damped vertical follow`() {
        val leftSwipe = ContainerMotionTokens.computePredictiveBackRect(
            progress = 0.5f,
            swipeEdge = 0, // EDGE_LEFT -> shifts right
            touchYDeltaPx = 120f,
            rootWidthPx = 1080f,
            rootHeightPx = 2400f,
        )
        val rightSwipe = ContainerMotionTokens.computePredictiveBackRect(
            progress = 0.5f,
            swipeEdge = 1, // EDGE_RIGHT -> shifts left
            touchYDeltaPx = -120f,
            rootWidthPx = 1080f,
            rootHeightPx = 2400f,
        )

        assertTrue(leftSwipe.center.x > 540f)
        assertTrue(leftSwipe.center.y > 1200f)
        assertTrue(rightSwipe.center.x < 540f)
        assertTrue(rightSwipe.center.y < 1200f)
        assertTrue(leftSwipe.width < 1080f && leftSwipe.width >= 1080f * 0.88f)
        val fullDrag = ContainerMotionTokens.computePredictiveBackRect(
            progress = 1f,
            swipeEdge = 0,
            touchYDeltaPx = 0f,
            rootWidthPx = 1080f,
            rootHeightPx = 2400f,
        )
        assertEquals(1080f * 0.88f, fullDrag.width, 0.1f)
    }

    @Test
    fun `MotionAnchorRegistry rejects unregistered or offscreen bounds for safe fallback`() {
        val registry = MotionAnchorRegistry()
        val viewport = Size(1080f, 2400f)
        val key = SharedMotionKeys.settingItem("appearance")

        assertNull(registry.resolveValidBounds(key, viewport))

        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(40f, 600f, 1040f, 750f),
            cornerRadiusDp = 16f,
            surfaceColor = Color.White,
            accentColor = Color.Transparent,
            graphicsLayer = null,
        )
        assertNotNull(registry.resolveValidBounds(key, viewport))

        // Offscreen after scrolling or switching tab -> must return null instead of flying offscreen
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(1200f, 600f, 2200f, 750f),
            cornerRadiusDp = 16f,
            surfaceColor = Color.White,
            accentColor = Color.Transparent,
            graphicsLayer = null,
        )
        assertNull(registry.resolveValidBounds(key, viewport))

        // Deleted / disposed -> must return null
        registry.unregister(key)
        assertNull(registry.resolveValidBounds(key, viewport))

        // Single source of truth hidden key switches atomically with zero stale hidden rows
        var activeKey: String? = SharedMotionKeys.settingItem("schedule_manager")
        registry.bindHiddenKeyProvider { activeKey }
        assertTrue(registry.isHidden(SharedMotionKeys.settingItem("schedule_manager")))
        assertTrue(!registry.isHidden(SharedMotionKeys.settingItem("time_templates")))

        activeKey = SharedMotionKeys.settingItem("time_templates")
        assertTrue(!registry.isHidden(SharedMotionKeys.settingItem("schedule_manager")))
        assertTrue(registry.isHidden(SharedMotionKeys.settingItem("time_templates")))
    }

    @Test
    fun `MotionAnchorRegistry freezes bounds during depth scale and honors dual-layer priority`() {
        val registry = MotionAnchorRegistry()
        val viewport = Size(1080f, 2400f)
        val itemKey = SharedMotionKeys.item("week_13", id = 7L, slot = "1:1")
        val addKey = SharedMotionKeys.createAction("week_topbar_add")
        val stationaryRect = Rect(120f, 300f, 260f, 520f)
        val scaledDepthRect = Rect(145f, 340f, 278f, 549f)

        // Register stationary resting bounds
        registry.registerOrUpdate(itemKey, stationaryRect, 12f, Color.White, Color.Blue, null)
        assertEquals(stationaryRect, registry.resolveValidBounds(itemKey, viewport))

        // Freeze updates during 0.95x depth scale -> shifted bounds must NOT overwrite resting slot
        var frozen = true
        registry.bindFreezeUpdatesProvider { frozen }
        registry.registerOrUpdate(itemKey, scaledDepthRect, 12f, Color.White, Color.Blue, null)
        assertEquals(stationaryRect, registry.resolveValidBounds(itemKey, viewport))

        // Dual-layer hidden priority: Z=2 editor takes precedence, restoring Z=1 detail anchor upon editor dismiss
        var primaryHidden: String? = itemKey
        var editorHidden: String? = addKey
        registry.bindHiddenKeyProvider { editorHidden ?: primaryHidden }
        assertTrue(registry.isHidden(addKey))
        assertTrue(!registry.isHidden(itemKey))

        editorHidden = null
        assertTrue(registry.isHidden(itemKey))

        // Deleting course while frozen still unregisters anchor so closing degrades safely
        registry.unregister(itemKey)
        assertNull(registry.resolveValidBounds(itemKey, viewport))
        frozen = false
    }

    @Test
    fun `silent reveal delta keeps fully visible cards still and honors breathing margin`() {
        val safe = Rect(0f, 272f, 1080f, 2120f)
        val fullyVisible = Rect(100f, 600f, 300f, 1200f)
        assertEquals(
            0f,
            ContainerMotionTokens.computeSilentRevealScrollDeltaPx(fullyVisible, safe, 12f),
            0.01f,
        )
        // 恰好落在安全区边界（呼吸留白外沿）也视为已完全可见
        val touchingSafeBottom = Rect(100f, 600f, 300f, 2108f)
        assertEquals(
            0f,
            ContainerMotionTokens.computeSilentRevealScrollDeltaPx(touchingSafeBottom, safe, 12f),
            0.01f,
        )
        // 压进呼吸留白带 -> 仅上推恢复 12dp 呼吸的最小增量
        val intoBreathingBand = Rect(100f, 600f, 300f, 2112f)
        assertEquals(
            4f,
            ContainerMotionTokens.computeSilentRevealScrollDeltaPx(intoBreathingBand, safe, 12f),
            0.01f,
        )
    }

    @Test
    fun `silent reveal delta pulls bottom occlusion up and top occlusion down`() {
        val safe = Rect(0f, 272f, 1080f, 2120f)
        // 底部被悬浮底栏遮挡：向上滚入最小正增量（safeBottom = 2120 - 12 = 2108）
        val bottomOccluded = Rect(100f, 1900f, 300f, 2260f)
        assertEquals(
            152f,
            ContainerMotionTokens.computeSilentRevealScrollDeltaPx(bottomOccluded, safe, 12f),
            0.01f,
        )
        // 顶部被表头遮挡：向下滚回（safeTop = 272 + 12 = 284）
        val topOccluded = Rect(100f, 100f, 300f, 500f)
        assertEquals(
            -184f,
            ContainerMotionTokens.computeSilentRevealScrollDeltaPx(topOccluded, safe, 12f),
            0.01f,
        )
    }

    @Test
    fun `silent reveal delta aligns tall back-to-back cards to the safe top edge`() {
        // safeHeight = 2108 - 284 = 1824
        val safe = Rect(0f, 272f, 1080f, 2120f)
        // 超长连堂卡：顶边已被表头压住 -> 向下回滚对齐安全顶边
        val tallAboveTop = Rect(100f, 100f, 300f, 2300f)
        assertEquals(
            -184f,
            ContainerMotionTokens.computeSilentRevealScrollDeltaPx(tallAboveTop, safe, 12f),
            0.01f,
        )
        // 超长卡顶边仍在安全区下方 -> 优先上推对齐安全顶边，保证顶部不压表头
        val tallBelowTop = Rect(100f, 400f, 300f, 2600f)
        assertEquals(
            116f,
            ContainerMotionTokens.computeSilentRevealScrollDeltaPx(tallBelowTop, safe, 12f),
            0.01f,
        )
    }

    @Test
    fun `silent reveal clamp keeps actual delta and math-shifted bounds exact`() {
        val raw = Rect(100f, 2600f, 300f, 2960f)
        val safe = Rect(0f, 272f, 1080f, 2120f)
        val requested = ContainerMotionTokens.computeSilentRevealScrollDeltaPx(raw, safe, 12f)
        assertEquals(852f, requested, 0.01f)

        // 触底钳制：请求 852 但最多只能再滚 300
        val clampedTarget = MotionConcurrencyPolicy.clampSilentScrollTarget(
            before = 1200,
            deltaPx = requested,
            maxValue = 1500,
        )
        assertEquals(1500, clampedTarget)
        val actualDelta = (clampedTarget - 1200).toFloat()
        assertEquals(300f, actualDelta, 0.01f)

        // 归位基准按实测增量数学平移，剩余越界交给收起期安全视口裁切兜底
        val shifted = raw.translate(0f, -actualDelta)
        assertEquals(2300f, shifted.top, 0.01f)
        assertEquals(2660f, shifted.bottom, 0.01f)
        assertTrue(shifted.bottom > safe.bottom - 12f)

        // 触顶钳制
        assertEquals(
            0,
            MotionConcurrencyPolicy.clampSilentScrollTarget(before = 100, deltaPx = -500f, maxValue = 1000),
        )
    }

    @Test
    fun `resolveOpenBounds keeps the full uncropped card while resolveValidBounds still clips`() {
        val registry = MotionAnchorRegistry()
        val root = Size(1080f, 2400f)
        val viewport = Rect(0f, 260f, 1080f, 2320f)
        val key = SharedMotionKeys.item("week_13", id = 99L, slot = "5:8")
        registry.updateBottomOccludingTopPx(2120f)
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(740f, 1900f, 890f, 2260f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewport,
            respectBottomOccludingBar = true,
        )

        // 起飞 / 归位：完整原始矩形（不压扁、不硬裁）
        assertEquals(2260f, registry.resolveOpenBounds(key, root)!!.bottom, 0.01f)
        // 旧的裁剪解析仍保持原语义（裁切兜底与既有测试不变）
        assertEquals(2120f, registry.resolveValidBounds(key, root)!!.bottom, 0.01f)

        // 完全被底栏遮住 -> 两者都失效
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(740f, 2125f, 890f, 2340f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewport,
            respectBottomOccludingBar = true,
        )
        assertNull(registry.resolveOpenBounds(key, root))
        assertNull(registry.resolveValidBounds(key, root))
    }

    @Test
    fun `silent reveal shift moves sibling anchors of the same scroll container only while frozen`() {
        val registry = MotionAnchorRegistry()
        val viewport = Rect(0f, 260f, 1080f, 2320f)
        val sameProvider: () -> Rect? = { viewport }
        val otherProvider: () -> Rect? = { Rect(0f, 100f, 1080f, 1600f) }
        val keyA = SharedMotionKeys.item("week_1", id = 1L, slot = "1:8")
        val keyB = SharedMotionKeys.item("week_1", id = 2L, slot = "1:9")
        val otherKey = SharedMotionKeys.item("week_2", id = 3L, slot = "2:1")

        registry.registerOrUpdate(
            key = keyA,
            boundsInRoot = Rect(0f, 1900f, 100f, 2100f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewport,
            viewportProvider = sameProvider,
        )
        registry.registerOrUpdate(
            key = keyB,
            boundsInRoot = Rect(0f, 2200f, 100f, 2400f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewport,
            viewportProvider = sameProvider,
        )
        registry.registerOrUpdate(
            key = otherKey,
            boundsInRoot = Rect(0f, 300f, 100f, 500f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = Rect(0f, 100f, 1080f, 1600f),
            viewportProvider = otherProvider,
        )

        // 冻结期（母页 0.95f 景深缩放）也必须可写：静默滚动只能靠数学平移
        registry.bindFreezeUpdatesProvider { true }
        registry.applySilentRevealShift(keyA, 200f)

        assertEquals(1700f, registry.snapshot(keyA)!!.boundsInRoot.top, 0.01f)
        assertEquals(2000f, registry.snapshot(keyB)!!.boundsInRoot.top, 0.01f)
        // 其他滚动容器（离屏周页 / 其他 Tab）绝不被平移
        assertEquals(300f, registry.snapshot(otherKey)!!.boundsInRoot.top, 0.01f)
    }

    @Test
    fun `silent reveal ledger claims each transition exactly once`() {
        val ledger = SilentRevealLedger()
        assertTrue(ledger.tryClaim(7L))
        assertTrue(!ledger.tryClaim(7L))
        assertTrue(ledger.tryClaim(8L))
    }

    @Test
    fun `silent reveal measures the unclipped card height below the scroll viewport`() {
        val registry = MotionAnchorRegistry()
        val root = Size(1080f, 2400f)
        val viewport = Rect(0f, 260f, 1080f, 2400f)
        val key = SharedMotionKeys.item("week_1", id = 55L, slot = "4:8")
        val coordinates = ClippingLayoutCoordinates(
            clippedBounds = Rect(120f, 900f, 260f, 2400f),
            unclippedBounds = Rect(120f, 900f, 260f, 2650f),
        )
        registry.updateBottomOccludingTopPx(2120f)
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = coordinates.boundsInRoot(),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewport,
            respectBottomOccludingBar = true,
            coordinates = coordinates,
            viewportProvider = { viewport },
        )

        // boundsInRoot() 被 verticalScroll 隐式截断（clipBounds = true）——静默滚动幅度偏小的根因
        assertEquals(2400f, coordinates.boundsInRoot().bottom, 0.01f)
        // 起飞补采与实时读数必须拿到完整真实高度（bottom 在屏幕之外也要保留）
        val openBounds = registry.prepareAnchorForOpen(key, root)!!
        assertEquals(2650f, openBounds.bottom, 0.01f)
        assertEquals(2650f, registry.liveBounds(key)!!.bottom, 0.01f)

        // 安全底边 = 悬浮底栏上沿 - 阴影安全距，绝不能是滚动容器位于底栏后方的底边
        val safeViewport = registry.deriveRevealSafeViewport(key)!!
        assertEquals(2120f, safeViewport.bottom, 0.01f)

        val delta = ContainerMotionTokens.computeSilentRevealScrollDeltaPx(
            rawBounds = openBounds,
            safeViewport = safeViewport,
            breathingMarginPx = 12f,
        )
        // 完整增量 = 2650 - (2120 - 12) = 542，而非被截断后的 2400 - 2108 = 292
        assertEquals(542f, delta, 0.01f)
        val shifted = openBounds.translate(0f, -delta)
        assertTrue(shifted.bottom <= safeViewport.bottom - 12f + 0.01f)
    }

    @Test
    fun `overlay vertical clip protects the bar at low progress and releases smoothly`() {
        // 展开：0..0.05 完全收束，0.135 半释放，0.22 后完全释放
        assertEquals(0f, ContainerMotionTokens.computeOverlayVerticalClipProgress(0f, isClosing = false), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeOverlayVerticalClipProgress(0.05f, isClosing = false), 0.0001f)
        assertEquals(0.5f, ContainerMotionTokens.computeOverlayVerticalClipProgress(0.135f, isClosing = false), 0.005f)
        assertEquals(1f, ContainerMotionTokens.computeOverlayVerticalClipProgress(0.22f, isClosing = false), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeOverlayVerticalClipProgress(1f, isClosing = false), 0.0001f)

        // 收起：1.0..0.24 完全释放，0.135 半收束，0.04 后完全收束
        assertEquals(1f, ContainerMotionTokens.computeOverlayVerticalClipProgress(1f, isClosing = true), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeOverlayVerticalClipProgress(0.24f, isClosing = true), 0.0001f)
        assertEquals(0.4625f, ContainerMotionTokens.computeOverlayVerticalClipProgress(0.135f, isClosing = true), 0.01f)
        assertEquals(0f, ContainerMotionTokens.computeOverlayVerticalClipProgress(0.04f, isClosing = true), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeOverlayVerticalClipProgress(0f, isClosing = true), 0.0001f)

        // 单调性：展开随 p 单调释放，收起随 p 单调释放（p 越小越收束）
        var previousOpen = 0f
        var previousClose = 0f
        for (step in 0..200) {
            val p = step / 200f
            val open = ContainerMotionTokens.computeOverlayVerticalClipProgress(p, isClosing = false)
            val close = ContainerMotionTokens.computeOverlayVerticalClipProgress(p, isClosing = true)
            assertTrue("open clip must be monotonic at p=$p", open >= previousOpen - 0.0001f)
            assertTrue("close clip must be monotonic at p=$p", close >= previousClose - 0.0001f)
            previousOpen = open
            previousClose = close
        }
    }

    @Test
    fun `silent scroll tracker flushes only pending deltas during interruption and preemption`() {
        val tracker = SilentScrollTracker()
        assertEquals(0f, tracker.takePendingDelta(0f), 0.001f)
        assertEquals(120f, tracker.takePendingDelta(120f), 0.001f)
        // 同一增量重复同步 -> 无重复平移
        assertEquals(0f, tracker.takePendingDelta(120f), 0.001f)
        // 滚动在打断后继续跑到 320 -> 只补差 200
        assertEquals(200f, tracker.takePendingDelta(320f), 0.001f)
        tracker.reset()
        assertEquals(320f, tracker.takePendingDelta(320f), 0.001f)

        // 半途打断：归位矩形按 liveDelta 纯数学平移，不读任何缩放坐标
        val raw = Rect(100f, 1900f, 300f, 2400f)
        val tracked = raw.translate(0f, -120f)
        assertEquals(1780f, tracked.top, 0.01f)
        assertEquals(2280f, tracked.bottom, 0.01f)
    }

    @Test
    fun `incremental silent flush shifts sibling anchors by the total live delta`() {
        val registry = MotionAnchorRegistry()
        val viewport = Rect(0f, 260f, 1080f, 2400f)
        val provider: () -> Rect? = { viewport }
        val keyA = SharedMotionKeys.item("week_1", id = 1L, slot = "4:8")
        val keyB = SharedMotionKeys.item("week_1", id = 2L, slot = "4:9")
        registry.registerOrUpdate(
            key = keyA,
            boundsInRoot = Rect(100f, 1900f, 300f, 2200f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewport,
            viewportProvider = provider,
        )
        registry.registerOrUpdate(
            key = keyB,
            boundsInRoot = Rect(100f, 2200f, 300f, 2500f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewport,
            viewportProvider = provider,
        )

        // 半途打断 flush 120，随后正常完成再 flush 200（tracker 只给差值），兄弟锚点累计平移 320
        registry.applySilentRevealShift(keyA, 120f)
        registry.applySilentRevealShift(keyA, 200f)
        assertEquals(1580f, registry.snapshot(keyA)!!.boundsInRoot.top, 0.01f)
        assertEquals(1880f, registry.snapshot(keyB)!!.boundsInRoot.top, 0.01f)
    }

    @Test
    fun `visual overlay mask uses raw bar top while scroll safe viewport subtracts shadow inset`() {
        val registry = MotionAnchorRegistry()
        val viewport = Rect(0f, 260f, 1080f, 2400f)
        val key = SharedMotionKeys.item("week_1", id = 8L, slot = "4:11")
        registry.updateBottomOccludingTopPx(2120f)
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(100f, 1900f, 300f, 2200f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewport,
            respectBottomOccludingBar = true,
            bottomOccludingInsetPx = 14f,
        )

        // 滚动安全区扣 5dp 阴影安全距；视觉防穿模掩膜用真实 bar top（不多减，杜绝 5dp 缝隙）
        assertEquals(2106f, registry.deriveRevealSafeViewport(key)!!.bottom, 0.01f)
        val mask = registry.deriveOverlayMaskBounds(key)!!
        assertEquals(2120f, mask.bottom, 0.01f)
        assertEquals(260f, mask.top, 0.01f)

        // bar top 未上报：避让底栏的锚点宁可不裁切，也不误用滚动容器底边
        val noBarRegistry = MotionAnchorRegistry()
        noBarRegistry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(100f, 1900f, 300f, 2200f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewport,
            respectBottomOccludingBar = true,
        )
        assertNull(noBarRegistry.deriveOverlayMaskBounds(key))
        assertNull(noBarRegistry.deriveRevealSafeViewport(key))
    }

    @Test
    fun `axis lead progress stays monotonic with exact endpoints and decoupled rect lerp`() {
        assertEquals(0f, ContainerMotionTokens.computeAxisLeadProgress(0f, 0.05f), 0.0001f)
        assertEquals(1f, ContainerMotionTokens.computeAxisLeadProgress(1f, 0.05f), 0.0001f)
        // 展开 t=0.35 宽度领先约 4.55% → 39.55%
        assertEquals(0.3955f, ContainerMotionTokens.computeAxisLeadProgress(0.35f, 0.05f), 0.001f)
        // 收起 t=0.5 高度领先约 6% → 56%
        assertEquals(0.56f, ContainerMotionTokens.computeAxisLeadProgress(0.5f, 0.06f), 0.001f)

        var previous = 0f
        for (step in 0..200) {
            val mapped = ContainerMotionTokens.computeAxisLeadProgress(step / 200f, 0.06f)
            assertTrue("axis lead must be monotonic at step=$step", mapped >= previous - 0.0001f)
            assertTrue("axis lead must stay <= 1", mapped <= 1f + 0.0001f)
            previous = mapped
        }

        val start = Rect(100f, 200f, 300f, 500f)
        val end = Rect(0f, 0f, 1080f, 2400f)
        assertEquals(start, ContainerMotionTokens.lerpRectAxis(start, end, 0f, 0f))
        assertEquals(end, ContainerMotionTokens.lerpRectAxis(start, end, 1f, 1f))
        // 只走宽度：上下边缘保持不动
        val widthHalf = ContainerMotionTokens.lerpRectAxis(start, end, 0.5f, 0f)
        assertEquals(50f, widthHalf.left, 0.01f)
        assertEquals(690f, widthHalf.right, 0.01f)
        assertEquals(200f, widthHalf.top, 0.01f)
        assertEquals(500f, widthHalf.bottom, 0.01f)
        // 只走高度：左右边缘保持不动
        val heightHalf = ContainerMotionTokens.lerpRectAxis(start, end, 0f, 0.5f)
        assertEquals(100f, heightHalf.left, 0.01f)
        assertEquals(300f, heightHalf.right, 0.01f)
        assertEquals(100f, heightHalf.top, 0.01f)
        assertEquals(1450f, heightHalf.bottom, 0.01f)
    }

    @Test
    fun `depth early blur and early clear stay continuous across direction flips without NaN`() {
        assertEquals(0f, ContainerMotionTokens.computeDepthOpenCurve(0.04f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeDepthOpenCurve(0.08f), 0.001f)
        assertTrue(ContainerMotionTokens.computeDepthOpenCurve(0.50f) in 0.35f..0.39f)
        assertTrue(ContainerMotionTokens.computeDepthOpenCurve(0.55f) in 0.42f..0.44f)
        assertEquals(1f, ContainerMotionTokens.computeDepthOpenCurve(0.92f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeDepthOpenCurve(1f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeDepthCloseCurve(0.055f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeDepthCloseCurve(0.10f), 0.001f)
        assertTrue(ContainerMotionTokens.computeDepthCloseCurve(0.50f) in 0.28f..0.31f)
        assertEquals(1f, ContainerMotionTokens.computeDepthCloseCurve(1f), 0.001f)

        // 展开 p0=0.45 打断转收起：翻转瞬间严格承接，随后早清到 0
        val openAtFlip = ContainerMotionTokens.computeDepthOpenCurve(0.45f)
        assertEquals(
            openAtFlip,
            ContainerMotionTokens.computeAnchoredDepthProgress(0.45f, true, 0.45f, openAtFlip),
            0.001f,
        )
        assertEquals(
            0f,
            ContainerMotionTokens.computeAnchoredDepthProgress(0.008f, true, 0.45f, openAtFlip),
            0.001f,
        )
        assertEquals(
            0f,
            ContainerMotionTokens.computeAnchoredDepthProgress(0f, true, 0.45f, openAtFlip),
            0.001f,
        )

        // 收起 p0=0.65 空中接住重开：旧实现 fOpen(0.65)=1 会 0/0 NaN；镜像分支必须连续且无 NaN
        val closeAtFlip = ContainerMotionTokens.computeDepthCloseCurve(0.65f)
        val reopenedAtFlip = ContainerMotionTokens.computeAnchoredDepthProgress(0.65f, false, 0.65f, closeAtFlip)
        assertTrue(!reopenedAtFlip.isNaN())
        assertEquals(closeAtFlip, reopenedAtFlip, 0.001f)
        assertEquals(
            1f,
            ContainerMotionTokens.computeAnchoredDepthProgress(1f, false, 0.65f, closeAtFlip),
            0.001f,
        )
        assertTrue(
            ContainerMotionTokens.computeAnchoredDepthProgress(0.66f, false, 0.65f, closeAtFlip) >=
                reopenedAtFlip - 0.0001f,
        )

        // 极晚打断（aP≈1）同样不得出现 NaN
        val late = ContainerMotionTokens.computeAnchoredDepthProgress(0.95f, false, 0.95f, 1f)
        assertTrue(!late.isNaN())
        assertEquals(1f, late, 0.001f)
    }

    @Test
    fun `footer only staggers on opening and stays opaque during close and predictive gestures`() {
        assertEquals(0f, ContainerMotionTokens.computeFooterProgress(0.32f, 0f), 0.001f)
        assertEquals(0.5f, ContainerMotionTokens.computeFooterProgress(0.52f, 0f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeFooterProgress(0.72f, 0f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeFooterProgress(1f, 0f), 0.001f)
        // 侧滑 / 收起 / 提交均由宿主整页 targetContentAlpha 淡出，底栏保持 1f 防止闪灰被快照定格
        assertEquals(1f, ContainerMotionTokens.computeFooterProgress(1f, 0.60f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeFooterProgress(0.20f, 0.30f), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeFooterProgress(0.92f, 0f, isClosing = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeFooterProgress(0.70f, 0f, isClosing = true), 0.001f)
        assertEquals(1f, ContainerMotionTokens.computeFooterProgress(0.48f, 0f, isClosing = true), 0.001f)
        assertEquals(
            1f,
            ContainerMotionTokens.computeFooterProgress(1f, 0f, isPredictiveCommitClosing = true),
            0.001f,
        )
        assertEquals(
            1f,
            ContainerMotionTokens.computeFooterProgress(0.48f, 0f, isPredictiveCommitClosing = true),
            0.001f,
        )
    }

    @Test
    fun `dark flight rim peaks mid flight and survives predictive drag`() {
        assertEquals(0f, ContainerMotionTokens.computeFlightRimAlpha(0f, 0f), 0.001f)
        assertEquals(0.10f, ContainerMotionTokens.computeFlightRimAlpha(0.5f, 0f), 0.001f)
        assertEquals(0f, ContainerMotionTokens.computeFlightRimAlpha(1f, 0f), 0.001f)
        // 预测性侧滑（p 恒为 1）仍需受光轮廓
        assertEquals(0.10f, ContainerMotionTokens.computeFlightRimAlpha(1f, 0.2f), 0.001f)
        assertEquals(0.05f, ContainerMotionTokens.computeFlightRimAlpha(0f, 0.11f), 0.005f)
    }

    @Test
    fun `light flight rim and ambient shadow zero out at rest and activate mid-flight and predictive drag`() {
        // 落位态 (p=0) 与静止全屏态 (p=1, pBack=0) 严格归零
        assertEquals(0f, ContainerMotionTokens.computeFlightRimStrength(0f, 0f), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeLightFlightRimAlpha(0f, 0f), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeLightFlightShadowAlpha(0f, 0f), 0.0001f)

        assertEquals(0f, ContainerMotionTokens.computeFlightRimStrength(1f, 0f), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeLightFlightRimAlpha(1f, 0f), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computeLightFlightShadowAlpha(1f, 0f), 0.0001f)

        // 飞行中段 (p=0.5, pBack=0) 达到柔和峰值
        assertEquals(1f, ContainerMotionTokens.computeFlightRimStrength(0.5f, 0f), 0.001f)
        assertEquals(0.06f, ContainerMotionTokens.computeLightFlightRimAlpha(0.5f, 0f), 0.001f)
        assertEquals(0.025f, ContainerMotionTokens.computeLightFlightShadowAlpha(0.5f, 0f), 0.001f)
        assertTrue(ContainerMotionTokens.LIGHT_FLIGHT_SHADOW_PEAK_ALPHA <= 0.03f)

        // 预测性侧滑拖拽悬窗期 (p=1, pBack=0.25) 轮廓线与微投影均激活 (> 0f)
        assertTrue(ContainerMotionTokens.computeLightFlightRimAlpha(1f, 0.25f) > 0f)
        assertTrue(ContainerMotionTokens.computeLightFlightShadowAlpha(1f, 0.25f) > 0f)
        assertEquals(0.06f, ContainerMotionTokens.computeLightFlightRimAlpha(1f, 0.25f), 0.001f)
        assertEquals(0.025f, ContainerMotionTokens.computeLightFlightShadowAlpha(1f, 0.25f), 0.001f)
    }

    @Test
    fun `predictive back rect returns exact fullscreen at zero progress regardless of vertical delta`() {
        val rect = ContainerMotionTokens.computePredictiveBackRect(
            progress = 0f,
            swipeEdge = 0,
            touchYDeltaPx = 240f,
            rootWidthPx = 1080f,
            rootHeightPx = 2400f,
        )
        assertEquals(Rect(0f, 0f, 1080f, 2400f), rect)
    }

    @Test
    fun `predictive back commit first frame matches drag end rect within half a pixel`() {
        val rootW = 1272f
        val rootH = 2768f
        val anchorRect = Rect(60f, 920f, 1212f, 1082f)

        // 覆盖 pBack = 0.25f / 0.50f 以及满屏侧滑 (flightP=1f) 与展开半途侧滑 (flightP=0.72f)
        val cases = listOf(
            Triple(0.25f, 0, 1.0f),
            Triple(0.50f, 0, 1.0f),
            Triple(0.25f, 1, 1.0f),
            Triple(0.50f, 1, 1.0f),
            Triple(0.25f, 1, 0.72f),
            Triple(0.50f, 0, 0.72f),
        )
        for ((pBack, edge, flightP) in cases) {
            val touchY = if (edge == 0) 140f else -110f
            val dragEndRect = ContainerMotionTokens.computePredictiveDragRect(
                predictiveProgress = pBack,
                swipeEdge = edge,
                touchYDeltaPx = touchY,
                rootWidthPx = rootW,
                rootHeightPx = rootH,
                flightBoundsProgress = flightP,
                openingAxisProgress = flightP,
                dragStartRect = anchorRect,
            )

            // 提交首帧 (t=0 => flightProgress=1f => axisT=0f => widthP=0f, heightP=0f)
            val commitFirstFrameRect = ContainerMotionTokens.lerpRectAxis(
                start = dragEndRect,
                end = anchorRect,
                widthProgress = 0f,
                heightProgress = ContainerMotionTokens.computeAxisLeadProgress(0f, ContainerMotionTokens.CLOSE_HEIGHT_LEAD),
            )

            assertTrue(kotlin.math.abs(commitFirstFrameRect.left - dragEndRect.left) < 0.5f)
            assertTrue(kotlin.math.abs(commitFirstFrameRect.top - dragEndRect.top) < 0.5f)
            assertTrue(kotlin.math.abs(commitFirstFrameRect.right - dragEndRect.right) < 0.5f)
            assertTrue(kotlin.math.abs(commitFirstFrameRect.bottom - dragEndRect.bottom) < 0.5f)
            // 悬窗严格小于全屏，绝不回弹到全屏尺寸
            assertTrue("Suspended window must be smaller than fullscreen", commitFirstFrameRect.width < rootW - 40f)
        }

        // 预测性提交初速：正向推进取反并按 0.35x 收敛至 [-2.2f, 0f]，回拉或停稳归 0
        assertEquals(0f, ContainerMotionTokens.computePredictiveReleaseVelocity(0f), 0.0001f)
        assertEquals(0f, ContainerMotionTokens.computePredictiveReleaseVelocity(-3.2f), 0.0001f)
        assertEquals(-1.05f, ContainerMotionTokens.computePredictiveReleaseVelocity(3.0f), 0.001f)
        assertEquals(-2.2f, ContainerMotionTokens.computePredictiveReleaseVelocity(12.0f), 0.001f)
    }

    /** 近临界阻尼弹簧解析轨迹峰值（含初速度），用于零过冲校核 */
    private fun analyticSpringPeak(stiffness: Float, dampingRatio: Float, initialVelocity: Float): Float {
        val omega = kotlin.math.sqrt(stiffness)
        val zeta = dampingRatio
        val omegaD = omega * kotlin.math.sqrt(1f - zeta * zeta)
        var peak = 0f
        val steps = 4000
        val dt = 2f / steps
        for (i in 0..steps) {
            val t = i * dt
            val decay = kotlin.math.exp(-zeta * omega * t)
            val x = 1f - decay * (
                kotlin.math.cos(omegaD * t) +
                    ((zeta * omega - initialVelocity) / omegaD) * kotlin.math.sin(omegaD * t)
                )
            if (x > peak) peak = x
        }
        return peak
    }

    private class ClippingLayoutCoordinates(
        private val clippedBounds: Rect,
        private val unclippedBounds: Rect,
    ) : LayoutCoordinates {
        override val isAttached: Boolean = true
        override val size: IntSize
            get() = IntSize(unclippedBounds.width.toInt(), unclippedBounds.height.toInt())
        override val parentLayoutCoordinates: LayoutCoordinates? get() = null
        override val parentCoordinates: LayoutCoordinates? get() = null
        override val providedAlignmentLines: Set<AlignmentLine> get() = emptySet()

        override fun get(alignmentLine: AlignmentLine): Int = 0
        override fun windowToLocal(relativeToWindow: Offset): Offset = relativeToWindow
        override fun localToWindow(relativeToLocal: Offset): Offset = relativeToLocal
        override fun localToRoot(relativeToLocal: Offset): Offset =
            relativeToLocal + Offset(unclippedBounds.left, unclippedBounds.top)

        override fun localPositionOf(
            sourceCoordinates: LayoutCoordinates,
            relativeToSource: Offset,
        ): Offset = relativeToSource

        override fun localBoundingBoxOf(
            sourceCoordinates: LayoutCoordinates,
            clipBounds: Boolean,
        ): Rect = if (clipBounds) clippedBounds else unclippedBounds
    }
}
