package linen.ui.motion

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 容器变形与「主 Tab 切换 / 页面纵向滚动 / 内层翻页」并发的统一裁决策略。
 * 全部为纯函数，便于 JVM 单测；所有阈值集中在此，避免各调用点各写一套。
 */
object MotionConcurrencyPolicy {

    /** 真正翻页 / 拖拽判定阈值：低于该值视为弹簧收尾亚像素段，不拒绝 open、不清场 */
    const val PAGE_SETTLE_EPSILON = 0.06f

    /** 首帧门控被取消时的「尚未起飞」进度阈值 */
    const val ABANDONED_PROGRESS_EPSILON = 0.001f

    /**
     * 真正切页判定：目标页与当前页不同，或残余偏移已达到肉眼可见阈值。
     * 低于 0.06f 的弹簧尾段视为「视觉已到位」，允许点击起飞。
     */
    fun shouldTreatPagerAsMoving(
        currentPage: Int,
        targetPage: Int,
        offsetFraction: Float,
    ): Boolean {
        if (!offsetFraction.isFinite()) return true
        return targetPage != currentPage || abs(offsetFraction) >= PAGE_SETTLE_EPSILON
    }

    /** 切 Tab：entry 归属 Tab 为 null（DeepLink）时不自动清场；尾段偏移不再误清场 */
    fun shouldDismissForTabChange(
        ownerTab: Int?,
        currentPage: Int,
        targetPage: Int,
        offsetFraction: Float,
    ): Boolean {
        if (ownerTab == null) return false
        if (!offsetFraction.isFinite()) return true
        return currentPage != ownerTab ||
            targetPage != ownerTab ||
            abs(offsetFraction) >= PAGE_SETTLE_EPSILON
    }

    /**
     * 开页请求拒绝条件：真正翻页/拖拽中，或当前 Tab 存在活跃滚动/内层翻页源。
     * 弹簧尾段（current == target 且 offset < 0.06f）放行，由调用方先把 Pager 对齐到 currentPage。
     */
    fun shouldRejectOpen(
        currentPage: Int,
        targetPage: Int,
        pageOffsetFraction: Float,
        tabContentActive: Boolean,
    ): Boolean {
        return shouldTreatPagerAsMoving(currentPage, targetPage, pageOffsetFraction) || tabContentActive
    }

    /**
     * 纵向滚动 / 内层翻页清场：只认真的运动状态（isScrollInProgress / pager moving），
     * 绝不用 scrollState.value 的布局微调变化误关已打开页面。
     * 幕后静默滚动属于程序化运动，必须豁免，绝不把正在全屏浏览的页面误关。
     */
    fun shouldDismissForContentMove(
        ownerTab: Int?,
        activeTab: Int,
        isMoving: Boolean,
        isProgrammaticScroll: Boolean = false,
    ): Boolean {
        if (isProgrammaticScroll) return false
        return isMoving && ownerTab != null && ownerTab == activeTab
    }

    /** 静默滚动目标值钳制：天然吸收 maxValue 触底 / 0 触顶，实际增量以 scrollState 实测差为准 */
    fun clampSilentScrollTarget(before: Int, deltaPx: Float, maxValue: Int): Int {
        if (deltaPx.isNaN() || deltaPx == 0f) return before
        val upper = maxValue.coerceAtLeast(0)
        if (!deltaPx.isFinite()) return if (deltaPx > 0f) upper else 0
        val target = before.toLong() + deltaPx.roundToInt().toLong()
        return target.coerceIn(0L, upper.toLong()).toInt()
    }


    /**
     * 首帧门控协程被取消后的僵死判定：
     * 仅当仍是同一个 entry、动画尚未起飞、未进入收起态且进度为零时才清场。
     */
    fun shouldClearAbandonedEntry(
        entryMatches: Boolean,
        animationStarted: Boolean,
        isClosing: Boolean,
        progress: Float,
    ): Boolean {
        return entryMatches &&
            !animationStarted &&
            !isClosing &&
            progress <= ABANDONED_PROGRESS_EPSILON
    }

    /** 锚点冻结：浮层存在、外 Pager 运动中、或当前 Tab 有活跃滚动/内层翻页源时，禁止写入坐标 */
    fun shouldFreezeAnchorUpdates(
        entryVisible: Boolean,
        pagerMoving: Boolean,
        tabContentActive: Boolean,
    ): Boolean {
        return entryVisible || pagerMoving || tabContentActive
    }
}

/**
 * 按 Tab 维护的活跃运动源集合（token 集合而非单一 Boolean）：
 * - 同一 Tab 可同时存在页内 ScrollState 与日/周内层 Pager 多个源，互不覆写；
 * - 每个 Helper 在 DisposableEffect.onDispose 注销自己的 token，离屏分页销毁不会残留 true 锁死 open()。
 */
@Stable
class MotionActiveSources(tabCount: Int = 3) {
    // SnapshotStateList 让 freeze provider / 解冻刷新 snapshotFlow 能观察到活跃源变化
    private val sources: List<SnapshotStateList<Any>> = List(tabCount) { mutableStateListOf() }

    fun register(tab: Int, token: Any) {
        if (tab in sources.indices && token !in sources[tab]) sources[tab].add(token)
    }

    fun unregister(tab: Int, token: Any) {
        if (tab in sources.indices) sources[tab].remove(token)
    }

    fun isActive(tab: Int): Boolean = tab in sources.indices && sources[tab].isNotEmpty()

    fun isAnyActive(): Boolean = sources.any { it.isNotEmpty() }
}

/**
 * 起飞同瞬间并发启动的可追踪「幕后静默滚动」通道：
 * - 每个滚动容器注册自己的 ScrollState + 活跃分页判定（日 / 周内层 Pager 只允许当前页响应），
 *   该 Tab 下活跃容器不唯一时直接放弃，绝不误滚离屏分页；
 * - [beginSession] 只负责解析目标与开启程序化守卫（按 Tab 深度计数，抢占/重开重叠时不会误清守卫），
 *   平滑动画由 Controller 在自己的 scope 中驱动，`dismiss()` 半途打断不取消；
 * - [SilentScrollSession.liveDelta] 直接读 `scrollState.value`（Snapshot 状态），
 *   供 Host 在绘制阶段实时数学平移，零重组、不调用 `boundsInRoot()`。
 */
@Stable
class MotionSilentScrollTargets(tabCount: Int = 3) {
    private class Target(val scrollState: ScrollState, val isActive: () -> Boolean)

    private val targets: List<LinkedHashMap<Any, Target>> = List(tabCount) { LinkedHashMap() }
    private val suppressionDepth = IntArray(tabCount)
    private val lastOffsets = FloatArray(tabCount)

    fun register(tab: Int, token: Any, scrollState: ScrollState, isActive: () -> Boolean) {
        if (tab !in targets.indices) return
        targets[tab][token] = Target(scrollState, isActive)
    }

    fun unregister(tab: Int, token: Any) {
        if (tab in targets.indices) targets[tab].remove(token)
    }

    fun isProgrammaticScroll(tab: Int): Boolean = tab in suppressionDepth.indices && suppressionDepth[tab] > 0

    /** 程序化滚动期间同步基准偏移：滚动收集侧据此保持基准一致，不会把位移当成用户滚动 */
    fun noteScrollOffset(tab: Int, offsetPx: Float) {
        if (tab in lastOffsets.indices) lastOffsets[tab] = offsetPx
    }

    fun lastKnownOffset(tab: Int): Float = if (tab in lastOffsets.indices) lastOffsets[tab] else 0f

    /**
     * 解析该 Tab 唯一活跃滚动容器并开启一个可追踪会话（同步、零挂起）。
     * 无活跃 / 多活跃 / 目标与当前一致时返回 `null`（不开启守卫）。
     */
    fun beginSession(tab: Int, anchorKey: String, deltaPx: Float): SilentScrollSession? {
        if (tab !in targets.indices || deltaPx.isNaN() || deltaPx == 0f) return null
        val active = targets[tab].values.filter { it.isActive() }
        if (active.size != 1) return null
        val state = active.first().scrollState
        val startValue = state.value
        val targetValue = MotionConcurrencyPolicy.clampSilentScrollTarget(
            before = startValue,
            deltaPx = deltaPx,
            maxValue = state.maxValue,
        )
        if (targetValue == startValue) return null
        suppressionDepth[tab]++
        lastOffsets[tab] = startValue.toFloat()
        return SilentScrollSession(
            tab = tab,
            anchorKey = anchorKey,
            scrollState = state,
            startValue = startValue,
            targetValue = targetValue,
            requestedDeltaPx = deltaPx,
        )
    }

    /** 守卫释放：深度计数，旧会话延迟释放不会误清抢占后新会话的守卫 */
    internal fun endSession(tab: Int) {
        if (tab in suppressionDepth.indices && suppressionDepth[tab] > 0) suppressionDepth[tab]--
    }
}

/**
 * 一次静默滚动会话：`startValue / targetValue` 在建立瞬间固定，
 * `liveDelta` 每帧直接读 `ScrollState.value`，供飞行容器绘制层实时数学平移。
 */
@Stable
class SilentScrollSession internal constructor(
    val tab: Int,
    val anchorKey: String,
    val scrollState: ScrollState,
    val startValue: Int,
    val targetValue: Int,
    val requestedDeltaPx: Float,
) {
    /** 守卫释放只允许调度一次：flush 与协程 finally 双路径都会请求释放 */
    internal var guardReleaseScheduled: Boolean = false

    val liveValue: Int get() = scrollState.value
    val liveDelta: Float get() = (scrollState.value - startValue).toFloat()
}

/**
 * 静默滚动增量记账：把「已写回注册表的增量」与「实时增量」解耦，
 * 只把差值 flush 给注册表，正常完成与半途抢占都不会重复平移。
 */
@Stable
class SilentScrollTracker {
    private var appliedDeltaPx = 0f

    val appliedDelta: Float get() = appliedDeltaPx

    fun takePendingDelta(liveDeltaPx: Float): Float {
        val pending = liveDeltaPx - appliedDeltaPx
        appliedDeltaPx = liveDeltaPx
        return pending
    }

    fun reset() {
        appliedDeltaPx = 0f
    }
}

/** 静默滚动一次性账本：同一 transitionId 绝不重复触发（编辑页往返 / 预测性返回取消回弹均不重复） */
@Stable
class SilentRevealLedger {
    private var claimedTransitionId: Long? = null

    fun tryClaim(transitionId: Long): Boolean {
        if (claimedTransitionId == transitionId) return false
        claimedTransitionId = transitionId
        return true
    }
}

/** 当前页面所属主 Tab（0=今日 / 1=课表 / 2=设置），由外层 Pager 页面提供 */
val LocalMotionTabIndex = staticCompositionLocalOf { 0 }

/** 顶层浮层（Z=2 优先，否则 Z=1）的归属 Tab；DeepLink 为 null */
val LocalMotionEntryOwner = staticCompositionLocalOf<() -> Int?> { { null } }

/** 按 Tab 立即清场：仅当顶层 entry 归属该 Tab 时生效 */
val LocalMotionDismissOwnedBy = staticCompositionLocalOf<(Int) -> Unit> { {} }

/**
 * 多 Session 并行容器变换的纯策略工具：
 * - 列表顺序即 Z-order（末尾最高）；仅允许末尾 1 个活跃展开/静止 Session，
 *   低 Z-order 允许旧 Session 继续播完收起尾段；
 * - 收起 Session 并发上限默认 3 个，超出时淘汰最旧的收起 Session，防止极端连点堆积离屏硬件层；
 * - 隐藏 Key 聚合 / 景深取最大值 / 触控拦截判断均收口为纯函数，便于 JVM 单测。
 */
object ContainerSessionPolicy {
    const val MAX_CLOSING_SESSIONS = 3

    /** 返回需要淘汰的最旧收起 Session 列表（按传入列表顺序从旧到新） */
    fun <T> closingSessionsToEvict(
        sessions: List<T>,
        isClosing: (T) -> Boolean,
        maxClosing: Int = MAX_CLOSING_SESSIONS,
    ): List<T> {
        if (maxClosing < 0) return sessions.filter(isClosing)
        val closing = sessions.filter(isClosing)
        val overflow = closing.size - maxClosing
        if (overflow <= 0) return emptyList()
        return closing.take(overflow)
    }

    /** 聚合所有在飞 Session 的隐藏源槽 Key */
    fun <T> hiddenAnchorKeys(
        sessions: Iterable<T>,
        hiddenKey: (T) -> String?,
    ): Set<String> {
        val result = LinkedHashSet<String>()
        for (session in sessions) {
            hiddenKey(session)?.let(result::add)
        }
        return result
    }

    /** 背景景深进度取全部活跃 Session（含收起尾段）最大值 */
    fun <T> maxDepthProgress(
        sessions: Iterable<T>,
        depthProgress: (T) -> Float,
    ): Float {
        var max = 0f
        for (session in sessions) {
            val depth = depthProgress(session)
            if (depth > max) max = depth
        }
        return max
    }

    /**
     * 底层触摸拦截：仅当最高 Z-order 的顶部 Session 存在且处于展开/静止（!isClosing）时拦截；
     * 旧 Session 一旦进入 isClosing 立即放行，让新条目零等待抢占起飞。
     */
    fun shouldBlockUnderlyingTouches(
        hasSession: Boolean,
        topSessionClosing: Boolean,
    ): Boolean = hasSession && !topSessionClosing
}

/** 全局活跃运动源注册表（按 Tab 分槽） */
val LocalMotionActiveSources = staticCompositionLocalOf { MotionActiveSources() }

/** 全局静默滚动目标注册表（按 Tab 分槽，幕后推入安全视口） */
val LocalMotionSilentScroll = staticCompositionLocalOf { MotionSilentScrollTargets() }

/**
 * 接入页面纵向滚动：真实 isScrollInProgress 时登记为活跃源；
 * 若顶层浮层归属本 Tab，立即 dismissImmediate，把显示权交还真实滚动的列表。
 * 程序化静默滚动（目标页遮蔽期幕后滚动）必须豁免：只同步基准偏移，不登记、不清场。
 */
@Composable
fun BindMotionScrollDismiss(scrollState: ScrollState) {
    val tab = LocalMotionTabIndex.current
    val entryOwner = LocalMotionEntryOwner.current
    val dismissOwnedBy = LocalMotionDismissOwnedBy.current
    val activeSources = LocalMotionActiveSources.current
    val silentTargets = LocalMotionSilentScroll.current
    val token = remember(scrollState, tab) { Any() }

    DisposableEffect(activeSources, tab, token) {
        onDispose { activeSources.unregister(tab, token) }
    }

    LaunchedEffect(scrollState, tab, silentTargets) {
        snapshotFlow { scrollState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { inProgress ->
                // 基准偏移同步：程序化滚动造成的 value 跳变不会在收集侧留下过期基准
                silentTargets.noteScrollOffset(tab, scrollState.value.toFloat())
                val programmatic = silentTargets.isProgrammaticScroll(tab)
                if (programmatic) return@collect
                if (inProgress) {
                    activeSources.register(tab, token)
                } else {
                    activeSources.unregister(tab, token)
                }
                if (MotionConcurrencyPolicy.shouldDismissForContentMove(
                        ownerTab = entryOwner(),
                        activeTab = tab,
                        isMoving = inProgress,
                        isProgrammaticScroll = programmatic,
                    )
                ) {
                    dismissOwnedBy(tab)
                }
            }
    }
}

/**
 * 接入日 / 周内层 Pager：翻日 / 翻周的真实运动同样登记为活跃源并清场本 Tab 浮层。
 */
@Composable
fun BindMotionPagerDismiss(pagerState: PagerState) {
    val tab = LocalMotionTabIndex.current
    val entryOwner = LocalMotionEntryOwner.current
    val dismissOwnedBy = LocalMotionDismissOwnedBy.current
    val activeSources = LocalMotionActiveSources.current
    val token = remember(pagerState, tab) { Any() }

    DisposableEffect(activeSources, tab, token) {
        onDispose { activeSources.unregister(tab, token) }
    }

    LaunchedEffect(pagerState, tab) {
        snapshotFlow {
            MotionConcurrencyPolicy.shouldTreatPagerAsMoving(
                currentPage = pagerState.currentPage,
                targetPage = pagerState.targetPage,
                offsetFraction = pagerState.currentPageOffsetFraction,
            )
        }
            .distinctUntilChanged()
            .collect { moving ->
                if (moving) {
                    activeSources.register(tab, token)
                } else {
                    activeSources.unregister(tab, token)
                }
                if (MotionConcurrencyPolicy.shouldDismissForContentMove(entryOwner(), tab, moving)) {
                    dismissOwnedBy(tab)
                }
            }
    }
}
