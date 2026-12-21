package linen.ui.motion

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionConcurrencyPolicyTest {

    @Test
    fun `tab change ignores spring tail but still dismisses real page changes`() {
        // Owner moved to another tab -> dismiss immediately
        assertTrue(MotionConcurrencyPolicy.shouldDismissForTabChange(0, 1, 1, 0f))
        assertTrue(MotionConcurrencyPolicy.shouldDismissForTabChange(0, 0, 1, 0f))
        // Large residual offset on the owner page -> treat as real page movement
        assertTrue(MotionConcurrencyPolicy.shouldDismissForTabChange(0, 0, 0, 0.1f))
        // Spring tail below 0.06 on the owner page must keep the just-started transition
        assertFalse(MotionConcurrencyPolicy.shouldDismissForTabChange(0, 0, 0, 0.03f))
        assertFalse(MotionConcurrencyPolicy.shouldDismissForTabChange(0, 0, 0, 0f))
        // DeepLink entries (ownerTab = null) never auto-dismiss on tab changes
        assertFalse(MotionConcurrencyPolicy.shouldDismissForTabChange(null, 1, 1, 0.05f))
    }

    @Test
    fun `scroll dismissal requires owned tab and real scroll in progress`() {
        assertTrue(MotionConcurrencyPolicy.shouldDismissForContentMove(0, 0, isMoving = true))
        // Scroll on another tab must not close this tab's page
        assertFalse(MotionConcurrencyPolicy.shouldDismissForContentMove(0, 1, isMoving = true))
        // Layout-induced scroll value changes are never treated as movement
        assertFalse(MotionConcurrencyPolicy.shouldDismissForContentMove(0, 0, isMoving = false))
        assertFalse(MotionConcurrencyPolicy.shouldDismissForContentMove(null, 0, isMoving = true))
    }

    @Test
    fun `open is allowed during spring tail but rejected for real paging or active content`() {
        // current == target with sub-epsilon tail -> allow (caller snaps pager to currentPage first)
        assertFalse(MotionConcurrencyPolicy.shouldRejectOpen(0, 0, 0.03f, false))
        // Real page switch / large residual drag
        assertTrue(MotionConcurrencyPolicy.shouldRejectOpen(0, 1, 0f, false))
        assertTrue(MotionConcurrencyPolicy.shouldRejectOpen(1, 1, 0.1f, false))
        // Active vertical scroll / inner pager source
        assertTrue(MotionConcurrencyPolicy.shouldRejectOpen(1, 1, 0f, true))
        // Fully idle
        assertFalse(MotionConcurrencyPolicy.shouldRejectOpen(1, 1, 0f, false))
    }

    @Test
    fun `pager moving policy separates spring tail from real page movement`() {
        assertFalse(MotionConcurrencyPolicy.shouldTreatPagerAsMoving(1, 1, 0.03f))
        assertFalse(MotionConcurrencyPolicy.shouldTreatPagerAsMoving(1, 1, 0f))
        assertTrue(MotionConcurrencyPolicy.shouldTreatPagerAsMoving(1, 2, 0f))
        assertTrue(MotionConcurrencyPolicy.shouldTreatPagerAsMoving(1, 1, 0.08f))
    }

    @Test
    fun `abandoned entry is cleared only before animation starts and outside closing`() {
        assertTrue(
            MotionConcurrencyPolicy.shouldClearAbandonedEntry(
                entryMatches = true,
                animationStarted = false,
                isClosing = false,
                progress = 0f,
            ),
        )
        // Animation already took off -> dismiss / preemption paths own the cleanup
        assertFalse(
            MotionConcurrencyPolicy.shouldClearAbandonedEntry(
                entryMatches = true,
                animationStarted = true,
                isClosing = false,
                progress = 0f,
            ),
        )
        // Closing must keep the entry alive for the return animation
        assertFalse(
            MotionConcurrencyPolicy.shouldClearAbandonedEntry(
                entryMatches = true,
                animationStarted = false,
                isClosing = true,
                progress = 0f,
            ),
        )
        // Already advanced progress -> never clear
        assertFalse(
            MotionConcurrencyPolicy.shouldClearAbandonedEntry(
                entryMatches = true,
                animationStarted = false,
                isClosing = false,
                progress = 0.2f,
            ),
        )
        // A newer open replaced the entry -> never clear the new one
        assertFalse(
            MotionConcurrencyPolicy.shouldClearAbandonedEntry(
                entryMatches = false,
                animationStarted = false,
                isClosing = false,
                progress = 0f,
            ),
        )
    }

    @Test
    fun `anchor updates freeze for visible entry pager motion or active scroll sources`() {
        assertTrue(MotionConcurrencyPolicy.shouldFreezeAnchorUpdates(true, false, false))
        assertTrue(MotionConcurrencyPolicy.shouldFreezeAnchorUpdates(false, true, false))
        assertTrue(MotionConcurrencyPolicy.shouldFreezeAnchorUpdates(false, false, true))
        assertFalse(MotionConcurrencyPolicy.shouldFreezeAnchorUpdates(false, false, false))
    }

    @Test
    fun `active sources track multiple concurrent tokens per tab and clear on unregister`() {
        val sources = MotionActiveSources()
        val first = Any()
        val second = Any()

        assertFalse(sources.isActive(0))
        sources.register(0, first)
        sources.register(0, second)
        assertTrue(sources.isActive(0))
        assertTrue(sources.isAnyActive())

        // One source stopping must not clear the other concurrent source
        sources.unregister(0, first)
        assertTrue(sources.isActive(0))

        sources.unregister(0, second)
        assertFalse(sources.isActive(0))
        assertFalse(sources.isAnyActive())

        // Tab isolation: an offscreen page disposal cannot lock another tab
        sources.register(1, first)
        assertFalse(sources.isActive(0))
        assertTrue(sources.isActive(1))
        assertTrue(sources.isAnyActive())
        sources.unregister(1, first)
        assertFalse(sources.isAnyActive())
    }

    @Test
    fun `viewport clip honors header top and bar shadow inset together`() {
        val viewport = Rect(0f, 200f, 1080f, 2400f)
        val card = Rect(100f, 100f, 300f, 2300f)

        val clipped = ContainerMotionTokens.clipAnchorToVisibleBounds(
            rawBounds = card,
            viewportClipRect = viewport,
            bottomOccludingTopPx = 2120f,
            bottomInsetPx = 15f,
        )
        assertEquals(200f, clipped!!.top, 0.01f)
        assertEquals(2105f, clipped.bottom, 0.01f)

        // Card entirely above the header top -> safe fallback
        assertNull(
            ContainerMotionTokens.clipAnchorToVisibleBounds(
                rawBounds = Rect(100f, 0f, 300f, 150f),
                viewportClipRect = viewport,
                bottomOccludingTopPx = 2120f,
                bottomInsetPx = 15f,
            ),
        )

        // Card entirely inside the bar shadow safety band -> safe fallback
        assertNull(
            ContainerMotionTokens.clipAnchorToVisibleBounds(
                rawBounds = Rect(100f, 2108f, 300f, 2300f),
                viewportClipRect = viewport,
                bottomOccludingTopPx = 2120f,
                bottomInsetPx = 15f,
            ),
        )
    }

    @Test
    fun `thaw refresh and open sampling recover scrolled coordinates and ignore scaled writes`() {
        val registry = MotionAnchorRegistry()
        val rootSize = Size(1080f, 2400f)
        val viewportRect = Rect(0f, 200f, 1080f, 2120f)
        val key = SharedMotionKeys.item("week_13", id = 77L, slot = "4:8")
        // Simulates the real layout node: mutable bounds model the scroll position without onGloballyPositioned
        val coordinates = FakeLayoutCoordinates(Rect(120f, 800f, 260f, 1020f))

        registry.registerOrUpdate(
            key = key,
            boundsInRoot = coordinates.boundsInRoot(),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewportRect,
            coordinates = coordinates,
            viewportProvider = { viewportRect },
        )
        assertEquals(800f, registry.snapshot(key)!!.boundsInRoot.top, 0.01f)

        // Freeze: a shifted/scaled write must not overwrite the stationary cache
        var frozen = true
        registry.bindFreezeUpdatesProvider { frozen }
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(150f, 810f, 290f, 1030f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewportRect,
            coordinates = coordinates,
            viewportProvider = { viewportRect },
        )
        assertEquals(800f, registry.snapshot(key)!!.boundsInRoot.top, 0.01f)

        // Scroll 600px up; no onGloballyPositioned (frozen). Lazy refresh during freeze must be a no-op.
        coordinates.bounds = Rect(120f, 200f, 260f, 420f)
        registry.refreshAllFromCoordinates()
        assertEquals(800f, registry.snapshot(key)!!.boundsInRoot.top, 0.01f)

        // Thaw -> active refresh picks up the scrolled coordinates
        frozen = false
        registry.refreshAllFromCoordinates()
        assertEquals(200f, registry.snapshot(key)!!.boundsInRoot.top, 0.01f)
        assertEquals(200f, registry.liveBounds(key)!!.top, 0.01f)

        // Stale offscreen cache (post tab switch) would degrade; prepareAnchorForOpen repairs it from live coords
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = Rect(1200f, 800f, 1340f, 1020f),
            cornerRadiusDp = 12f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
            viewportClipRect = viewportRect,
            coordinates = coordinates,
            viewportProvider = { viewportRect },
        )
        assertNull(registry.resolveValidBounds(key, rootSize))
        val prepared = registry.prepareAnchorForOpen(key, rootSize)
        assertNotNull(prepared)
        assertEquals(200f, prepared!!.top, 0.01f)
        assertEquals(200f, registry.snapshot(key)!!.boundsInRoot.top, 0.01f)
    }

    @Test
    fun `programmatic silent scroll is never treated as user scroll dismissal`() {
        assertTrue(MotionConcurrencyPolicy.shouldDismissForContentMove(0, 0, isMoving = true))
        // 幕后静默滚动：即使 isScrollInProgress == true 也必须豁免，绝不误关正在全屏浏览的页面
        assertFalse(
            MotionConcurrencyPolicy.shouldDismissForContentMove(
                ownerTab = 0,
                activeTab = 0,
                isMoving = true,
                isProgrammaticScroll = true,
            ),
        )
    }

    @Test
    fun `silent scroll sessions guard by depth and require a single active container`() {
        val targets = MotionSilentScrollTargets()
        val state = ScrollState(0)

        // 无注册容器 / 无活跃容器：不得开启会话或守卫
        assertNull(targets.beginSession(1, "item:a", 120f))
        targets.register(1, Any(), state) { false }
        assertNull(targets.beginSession(1, "item:a", 120f))
        assertFalse(targets.isProgrammaticScroll(1))

        // 唯一活跃容器：会话固定 start/target，守卫按 Tab 隔离
        targets.register(1, Any(), state) { true }
        val session = targets.beginSession(1, "item:a", 120f)
        assertNotNull(session)
        assertEquals(0, session!!.startValue)
        assertEquals(120, session.targetValue)
        assertEquals(0f, session.liveDelta, 0.01f)
        assertTrue(targets.isProgrammaticScroll(1))
        assertFalse(targets.isProgrammaticScroll(0))

        // 重叠会话（抢占后新会话立即开启）：深度计数，旧会话延迟释放不得误清新守卫
        val second = targets.beginSession(1, "item:b", 80f)
        assertNotNull(second)
        targets.endSession(1)
        assertTrue(targets.isProgrammaticScroll(1))
        targets.endSession(1)
        assertFalse(targets.isProgrammaticScroll(1))

        // 多活跃容器（离屏预加载页误判）：宁可放弃也绝不误滚
        targets.register(1, Any(), ScrollState(0)) { true }
        assertNull(targets.beginSession(1, "item:a", 50f))
        assertFalse(targets.isProgrammaticScroll(1))

        // 基准偏移同步
        targets.noteScrollOffset(1, 640f)
        assertEquals(640f, targets.lastKnownOffset(1), 0.01f)
    }

    @Test
    fun `multi session policy keeps A closing and B opening hidden keys and max depth`() {
        data class FakeSession(
            val id: String,
            val closing: Boolean,
            val hiddenKey: String?,
            val depth: Float,
        )
        val aClosing = FakeSession("A", closing = true, hiddenKey = "item:week:1", depth = 0.72f)
        val bOpening = FakeSession("B", closing = false, hiddenKey = "item:today:2", depth = 0.38f)
        val sessions = listOf(aClosing, bOpening)

        assertEquals(
            setOf("item:week:1", "item:today:2"),
            ContainerSessionPolicy.hiddenAnchorKeys(sessions) { it.hiddenKey },
        )
        assertEquals(0.72f, ContainerSessionPolicy.maxDepthProgress(sessions) { it.depth }, 0.0001f)
        assertTrue(
            ContainerSessionPolicy.shouldBlockUnderlyingTouches(
                hasSession = true,
                topSessionClosing = bOpening.closing,
            ),
        )
        // A 一进入收起立即放行底层触摸；只有顶部活跃 !isClosing Session 拦截
        assertFalse(
            ContainerSessionPolicy.shouldBlockUnderlyingTouches(
                hasSession = true,
                topSessionClosing = aClosing.closing,
            ),
        )
        assertFalse(
            ContainerSessionPolicy.shouldBlockUnderlyingTouches(
                hasSession = false,
                topSessionClosing = false,
            ),
        )
    }

    @Test
    fun `multi session policy evicts oldest closing sessions beyond three and preserves order`() {
        data class FakeSession(val id: String, val closing: Boolean)
        val active = FakeSession("active", closing = false)
        val closing = (1..4).map { FakeSession("close$it", closing = true) }
        val sessions = listOf(closing[0], closing[1], active, closing[2], closing[3])
        // 3 个并发收尾时无需淘汰
        assertEquals(
            emptyList<FakeSession>(),
            ContainerSessionPolicy.closingSessionsToEvict(
                sessions = listOf(closing[0], closing[1], active),
                isClosing = { it.closing },
            ),
        )
        // 第 4 个收尾 Session 出现时淘汰最旧的收尾（close1），不触碰活跃 Session
        val evict = ContainerSessionPolicy.closingSessionsToEvict(
            sessions = sessions,
            isClosing = { it.closing },
        )
        assertEquals(listOf(closing[0]), evict)
        assertEquals(3, ContainerSessionPolicy.MAX_CLOSING_SESSIONS)
    }

    @Test
    fun `motion anchor registry hides all active session keys and exposes zero source alpha`() {
        val registry = MotionAnchorRegistry()
        registry.bindHiddenKeysProvider { setOf("item:a", "setting:b") }
        assertTrue(registry.isHidden("item:a"))
        assertTrue(registry.isHidden("setting:b"))
        assertFalse(registry.isHidden("item:c"))
        assertEquals(0f, registry.sourceAlpha("item:a"), 0.0001f)
        assertEquals(0f, registry.sourceAlpha("setting:b"), 0.0001f)
        assertEquals(1f, registry.sourceAlpha("item:c"), 0.0001f)
        registry.bindSourceAlphaProvider { key -> if (key == "item:c") 0.25f else 1f }
        assertEquals(0.25f, registry.sourceAlpha("item:c"), 0.0001f)
    }

    @Test
    fun `non-finite scroll deltas and pager offsets are handled safely without overflow`() {
        assertEquals(
            1200,
            MotionConcurrencyPolicy.clampSilentScrollTarget(before = 500, deltaPx = Float.POSITIVE_INFINITY, maxValue = 1200),
        )
        assertEquals(
            0,
            MotionConcurrencyPolicy.clampSilentScrollTarget(before = 500, deltaPx = Float.NEGATIVE_INFINITY, maxValue = 1200),
        )
        assertTrue(MotionConcurrencyPolicy.shouldTreatPagerAsMoving(0, 0, Float.NaN))
        assertTrue(MotionConcurrencyPolicy.shouldDismissForTabChange(0, 0, 0, Float.NaN))
    }

    @Test
    fun `owned registry unbind does not clobber newer controller binding`() {
        val registry = MotionAnchorRegistry()
        val oldOwner = Any()
        val newOwner = Any()
        registry.bindHiddenKeysProvider(provider = { setOf("item:old") }, owner = oldOwner)
        registry.bindHiddenKeysProvider(provider = { setOf("item:new") }, owner = newOwner)
        registry.unbindHiddenKeysProvider(owner = oldOwner)
        assertTrue(registry.isHidden("item:new"))
        assertFalse(registry.isHidden("item:old"))
        registry.unbindHiddenKeysProvider(owner = newOwner)
        assertFalse(registry.isHidden("item:new"))
    }

    @Test
    fun `unregister clears pending source capture to prevent stuck press scale freeze`() {
        val registry = MotionAnchorRegistry()
        registry.registerOrUpdate(
            key = "item:temp",
            boundsInRoot = Rect(0f, 0f, 100f, 100f),
            cornerRadiusDp = 16f,
            surfaceColor = Color.White,
            accentColor = Color.Blue,
            graphicsLayer = null,
        )
        registry.unregister("item:temp")
        assertNull(registry.snapshot("item:temp"))
        assertFalse(registry.isCapturingSource)
    }

    private class FakeLayoutCoordinates(var bounds: Rect) : LayoutCoordinates {
        override val isAttached: Boolean = true
        override val size: IntSize get() = IntSize(bounds.width.toInt(), bounds.height.toInt())
        override val parentLayoutCoordinates: LayoutCoordinates? get() = null
        override val parentCoordinates: LayoutCoordinates? get() = null
        override val providedAlignmentLines: Set<AlignmentLine> get() = emptySet()
        override fun get(alignmentLine: AlignmentLine): Int = 0
        override fun windowToLocal(relativeToWindow: Offset): Offset = relativeToWindow
        override fun localToWindow(relativeToLocal: Offset): Offset = relativeToLocal
        override fun localToRoot(relativeToLocal: Offset): Offset = relativeToLocal
        override fun localPositionOf(
            sourceCoordinates: LayoutCoordinates,
            relativeToSource: Offset,
        ): Offset = relativeToSource
        override fun localBoundingBoxOf(
            sourceCoordinates: LayoutCoordinates,
            clipBounds: Boolean,
        ): Rect = bounds
    }
}
