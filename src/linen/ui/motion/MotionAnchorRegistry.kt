package linen.ui.motion

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * 未被祖先裁切的根坐标矩形（真实完整几何）：
 * `LayoutCoordinates.boundsInRoot()` 默认走 `localBoundingBoxOf(clipBounds = true)`，
 * 位于 `Modifier.verticalScroll` 内的卡片一旦越出可视区，拿到的就是被滚动视口截断的半截矩形。
 * 起飞矩形、静默滚动增量与归位平移必须使用完整几何，否则越界部分会丢失、滚动幅度严重偏小。
 */
internal fun LayoutCoordinates.unclippedBoundsInRoot(): Rect {
    if (!isAttached) return Rect.Zero
    return findRootCoordinates().localBoundingBoxOf(this, clipBounds = false)
}

/**
 * 源槽位锚点快照：包含静止槽位坐标、圆角、表面底衬色、所属滚动视口裁切框及硬件渲染层句柄（用于起飞防闪白交接）。
 */
data class MotionAnchorSnapshot(
    val key: String,
    val boundsInRoot: Rect,
    val cornerRadiusDp: Float,
    val surfaceColor: Color,
    val accentColor: Color,
    val graphicsLayer: GraphicsLayer?,
    val viewportClipRect: Rect? = null,
    val respectBottomOccludingBar: Boolean = false,
    val isDashedCard: Boolean = false,
    val bottomOccludingInsetPx: Float = 0f,
    /** 最新 LayoutCoordinates 引用：解冻 / 起飞时可实时补采，避免切页/滚动后滞留旧坐标 */
    val coordinates: LayoutCoordinates? = null,
    /** 滚动视口实时提供器：仅在无景深缩放态（起飞采样 / 解冻刷新）调用，飞行期严禁读缩放值 */
    val viewportProvider: (() -> Rect?)? = null,
    /** 四角独立圆角：分组首行/末行等非对称源形状的真实圆角 */
    val cornerRadii: CornerRadiiDp = CornerRadiiDp.all(cornerRadiusDp),
)

/**
 * 零重组锚点坐标注册表：
 * - 坐标存储于纯 `HashMap`（非 Snapshot State），列表滚动或网格重排更新坐标时绝不触发任何重组；
 * - 隐藏态彻底收敛为**单一数据源**（[hiddenKeyProvider]），严格由当前飞行容器内实际渲染的
 *   `activeTransition.anchorKey` 实时派生，杜绝高频连点抢占时独立 `hiddenKey` 失步导致错误行变空白；
 * - 过渡期（母页景深缩放 `1.0f -> 0.95f`）全面冻结锚点坐标、滚动视口裁切框与悬浮底栏上沿更新，杜绝视差漂移。
 */
@Stable
class MotionAnchorRegistry {
    private val anchors = HashMap<String, MotionAnchorSnapshot>()

    /** 底部悬浮 Tab 栏在静止态（progress == 0f）的顶部 Y 坐标（根窗口像素），用于防底栏穿模交集裁切 */
    private var bottomOccludingTopPx: Float? = null

    /** 单一隐藏态数据源提供器：保留向后兼容（单控制器旧路径） */
    internal var hiddenKeyProvider: () -> String? by mutableStateOf({ null })

    /** 多 Session 活跃隐藏 Key 集合提供器：任意在飞 Session 的源槽位均须严格隐藏占位 */
    internal var hiddenKeysProvider: () -> Set<String> by mutableStateOf({ emptySet() })

    /**
     * 源控件交叉淡变 alpha 提供器：
     * 未绑定时退化为旧版 0/1 隐藏语义；绑定后展开首段 / 收起末段可在绘制阶段平滑过渡。
     */
    internal var sourceAlphaProvider: ((String) -> Float)? = null

    /** 坐标冻结门控：母页处于景深缩放（`progress > 0f`）期间冻结边界更新，防止 0.95x 偏移坐标污染静止槽位 */
    internal var freezeUpdatesProvider: () -> Boolean by mutableStateOf({ false })

    /**
     * 多槽位按需单层快照抓拍队列：
     * 并发打开/抢占时不同锚点的抓拍请求互不覆盖；其余 99.9% 帧全屏零离屏 GraphicsLayer。
     */
    private val pendingCaptures = LinkedHashMap<String, GraphicsLayer>()
    internal var captureRequestKey: String? by mutableStateOf(null)
        private set
    internal var captureTargetLayer: GraphicsLayer? = null
        private set
    internal var captureCompleted: Boolean = false
        private set
    internal var captureVersion: Long by mutableLongStateOf(0L)
        private set

    /** 抓拍帧强制源卡片按压/高亮等绘制期缩放归 1f，防止快照带按压缩小位移污染 */
    internal var isCapturingSource: Boolean by mutableStateOf(false)
        private set

    /** 仅在该源卡片同步录制离屏快照期间为真：供卡片跳过底板/描边自绘，避免容器内外重复叠色或嵌套边框 */
    internal var isRecordingSourceContent: Boolean = false

    private fun syncPendingCaptureHead() {
        val first = pendingCaptures.entries.firstOrNull()
        captureRequestKey = first?.key
        captureTargetLayer = first?.value
        captureCompleted = false
        isCapturingSource = first != null
        captureVersion += 1L
    }

    fun requestSourceCapture(key: String, layer: GraphicsLayer) {
        pendingCaptures[key] = layer
        syncPendingCaptureHead()
    }

    internal fun pendingCaptureLayerFor(key: String): GraphicsLayer? = pendingCaptures[key]

    internal fun markSourceCaptureCompleted(key: String? = captureRequestKey) {
        if (key != null) {
            pendingCaptures.remove(key)
        } else {
            pendingCaptures.clear()
        }
        syncPendingCaptureHead()
    }

    fun clearSourceCapture(key: String? = null) {
        if (key == null) {
            pendingCaptures.clear()
        } else {
            pendingCaptures.remove(key)
        }
        syncPendingCaptureHead()
    }

    fun bindHiddenKeyProvider(provider: () -> String?) {
        hiddenKeyProvider = provider
    }

    private var hiddenKeysOwner: Any? = null
    private var sourceAlphaOwner: Any? = null
    private var freezeUpdatesOwner: Any? = null

    fun bindHiddenKeysProvider(provider: () -> Set<String>) {
        bindHiddenKeysProvider(provider = provider, owner = null)
    }

    fun bindHiddenKeysProvider(provider: () -> Set<String>, owner: Any?) {
        hiddenKeysOwner = owner
        hiddenKeysProvider = provider
    }

    fun unbindHiddenKeysProvider(owner: Any) {
        if (hiddenKeysOwner === owner) {
            hiddenKeysOwner = null
            hiddenKeysProvider = { emptySet() }
        }
    }

    fun bindSourceAlphaProvider(provider: ((String) -> Float)?) {
        bindSourceAlphaProvider(provider = provider, owner = null)
    }

    fun bindSourceAlphaProvider(provider: ((String) -> Float)?, owner: Any?) {
        sourceAlphaOwner = owner
        sourceAlphaProvider = provider
    }

    fun unbindSourceAlphaProvider(owner: Any) {
        if (sourceAlphaOwner === owner) {
            sourceAlphaOwner = null
            sourceAlphaProvider = null
        }
    }

    fun bindFreezeUpdatesProvider(provider: () -> Boolean) {
        bindFreezeUpdatesProvider(provider = provider, owner = null)
    }

    fun bindFreezeUpdatesProvider(provider: () -> Boolean, owner: Any?) {
        freezeUpdatesOwner = owner
        freezeUpdatesProvider = provider
    }

    fun unbindFreezeUpdatesProvider(owner: Any) {
        if (freezeUpdatesOwner === owner) {
            freezeUpdatesOwner = null
            freezeUpdatesProvider = { false }
        }
    }

    fun isHidden(key: String): Boolean =
        key in hiddenKeysProvider() || hiddenKeyProvider() == key

    fun sourceAlpha(key: String): Float {
        sourceAlphaProvider?.let { return it(key).coerceIn(0f, 1f) }
        return if (isHidden(key)) 0f else 1f
    }

    val isUpdatesFrozen: Boolean
        get() = freezeUpdatesProvider()

    /**
     * 更新底部悬浮底栏上沿安全 Y 坐标：严格仅在静止态（`!isUpdatesFrozen`）写入，
     * 防止底层画布景深缩放 `0.95f` 期间把缩偏后的底栏位置写入注册表。
     */
    fun updateBottomOccludingTopPx(topPx: Float?) {
        if (isUpdatesFrozen) return
        if (topPx == null || topPx > 1f) {
            bottomOccludingTopPx = topPx
        }
    }

    fun getBottomOccludingTopPx(): Float? = bottomOccludingTopPx

    fun registerOrUpdate(
        key: String,
        boundsInRoot: Rect,
        cornerRadiusDp: Float,
        surfaceColor: Color,
        accentColor: Color,
        graphicsLayer: GraphicsLayer?,
        viewportClipRect: Rect? = null,
        respectBottomOccludingBar: Boolean = false,
        isDashedCard: Boolean = false,
        bottomOccludingInsetPx: Float = 0f,
        coordinates: LayoutCoordinates? = null,
        viewportProvider: (() -> Rect?)? = null,
        cornerRadii: CornerRadiiDp = CornerRadiiDp.all(cornerRadiusDp),
    ) {
        val existing = anchors[key]
        // 过渡期（母页处于景深缩放）仅保留静止期已采集的精准 boundsInRoot 与 viewportClipRect，绝不写入缩偏坐标
        val effectiveBounds = if (isUpdatesFrozen && existing != null && existing.boundsInRoot.width > 1f) {
            existing.boundsInRoot
        } else {
            boundsInRoot
        }
        val effectiveViewportClip = if (isUpdatesFrozen && existing != null) {
            existing.viewportClipRect
        } else {
            viewportClipRect
        }
        anchors[key] = MotionAnchorSnapshot(
            key = key,
            boundsInRoot = effectiveBounds,
            cornerRadiusDp = cornerRadiusDp,
            surfaceColor = surfaceColor,
            accentColor = accentColor,
            graphicsLayer = graphicsLayer,
            viewportClipRect = effectiveViewportClip,
            respectBottomOccludingBar = respectBottomOccludingBar,
            isDashedCard = isDashedCard,
            bottomOccludingInsetPx = bottomOccludingInsetPx,
            coordinates = coordinates ?: existing?.coordinates,
            viewportProvider = viewportProvider ?: existing?.viewportProvider,
            cornerRadii = cornerRadii,
        )
    }

    fun unregister(key: String) {
        anchors.remove(key)
        clearSourceCapture(key)
    }

    /**
     * 仅刷新锚点的表面/强调色元数据（不触碰冻结期几何、视口或底栏坐标）：
     * 供明暗/配色切换时飞行容器底板与源快照即时跟随新主题，避免落位阶段残留旧主题色块。
     */
    fun updateVisualColors(
        key: String,
        surfaceColor: Color,
        accentColor: Color,
    ) {
        val existing = anchors[key] ?: return
        if (existing.surfaceColor == surfaceColor && existing.accentColor == accentColor) return
        anchors[key] = existing.copy(
            surfaceColor = surfaceColor,
            accentColor = accentColor,
        )
    }

    fun snapshot(key: String): MotionAnchorSnapshot? = anchors[key]

    /**
     * 校验目标锚点当前是否仍在视口内且尺寸有效，并返回与所属滚动视口 / 悬浮底栏安全区求交后的可见矩形：
     * - 若课程被删除、修改节次/周次、滚出屏幕或完全被悬浮底栏遮挡，返回 `null` 触发安全原位微缩淡出兜底，
     *   彻底杜绝飞向空槽、`(0, 0)` 或收起末帧戳穿盖住底部 Tab 栏。
     */
    fun resolveValidBounds(key: String, rootSize: Size): Rect? {
        val snap = anchors[key] ?: return null
        val rect = snap.boundsInRoot
        if (rect.width <= 1f || rect.height <= 1f) return null
        if (rootSize.width > 0f && rootSize.height > 0f) {
            val intersectsViewport =
                rect.right > 0f &&
                    rect.left < rootSize.width &&
                    rect.bottom > 0f &&
                    rect.top < rootSize.height
            if (!intersectsViewport) return null
        }
        val occludingTop = if (snap.respectBottomOccludingBar) bottomOccludingTopPx else null
        val bottomInset = if (snap.respectBottomOccludingBar) snap.bottomOccludingInsetPx else 0f
        return if (snap.viewportClipRect != null || occludingTop != null) {
            ContainerMotionTokens.clipAnchorToVisibleBounds(
                rawBounds = rect,
                viewportClipRect = snap.viewportClipRect,
                bottomOccludingTopPx = occludingTop,
                bottomInsetPx = bottomInset,
            )
        } else {
            rect
        }
    }

    /**
     * 起飞前实时补采（仅在无景深缩放态调用：currentEntry == null && flightProgress <= 0.001f）：
     * - 读取最新 LayoutCoordinates 与实时 viewport，写回静止缓存后再返回**未裁切**起飞矩形；
     * - 即使 Pager 尾段 freeze 仍为 true，此刻母页处于 1.0f 原始比例，写入安全；
     * - 杜绝切页/滚动后 onGloballyPositioned 不再回调导致的屏幕外旧坐标。
     */
    fun prepareAnchorForOpen(key: String, rootSize: Size): Rect? {
        val snap = anchors[key] ?: return null
        val coords = snap.coordinates?.takeIf { it.isAttached }
        val liveBounds = coords?.unclippedBoundsInRoot()?.takeIf { it.width > 1f && it.height > 1f }
        val liveViewport = snap.viewportProvider?.invoke()
        if (liveBounds == null && liveViewport == null) {
            return resolveOpenBounds(key, rootSize)
        }
        anchors[key] = snap.copy(
            boundsInRoot = liveBounds ?: snap.boundsInRoot,
            viewportClipRect = liveViewport ?: snap.viewportClipRect,
        )
        return resolveOpenBounds(key, rootSize)
    }

    /**
     * 起飞与归位统一使用的未裁切几何：只要锚点仍有有效可见交集（未删除、未完全离屏、未被底栏完全遮挡），
     * 就返回完整原始矩形——起飞不压扁、半途打断不硬切、收起落位不错位。
     * 裁切只作为「目标仍越出安全视口」时的绘制期兜底，由 Host 在收起阶段平滑施加。
     */
    fun resolveOpenBounds(key: String, rootSize: Size): Rect? {
        val snap = anchors[key] ?: return null
        // 复用裁剪校验做失效判定（删除 / 完全离屏 / 完全被底栏遮挡），但返回未裁切原始矩形
        if (resolveValidBounds(key, rootSize) == null) return null
        return snap.boundsInRoot
    }

    /**
     * 静默滚动安全视口（严格在起飞前 1.0f 无缩放态采样）：
     * 滚动视口与悬浮底栏安全上沿求交，作为幕后滚动与收起期平滑裁切的目标安全区。
     * 注意：滚动容器自身的底边位于悬浮底栏**后方**，绝不能直接拿来当安全底边；
     * 需要避让底栏的锚点若尚未上报 bar top，宁可放弃本次静默滚动，也不做幅度不足的误导性滚动。
     */
    fun deriveRevealSafeViewport(key: String): Rect? {
        val snap = anchors[key] ?: return null
        val viewport = snap.viewportClipRect ?: return null
        val barTop = bottomOccludingTopPx
        if (snap.respectBottomOccludingBar && (barTop == null || barTop <= 1f)) return null
        val bottom = if (snap.respectBottomOccludingBar && barTop != null) {
            minOf(viewport.bottom, barTop - snap.bottomOccludingInsetPx)
        } else {
            viewport.bottom
        }
        if (viewport.right - viewport.left <= 1f || bottom - viewport.top <= 1f) return null
        return Rect(left = viewport.left, top = viewport.top, right = viewport.right, bottom = bottom)
    }

    /**
     * 飞行容器垂直视觉防穿模掩膜边界（与滚动安全区解耦）：
     * - 上沿取滚动视口真实顶边（表头下沿），下沿取悬浮底栏真实上沿 `bottomOccludingTopPx`（**不再扣 5dp**），
     *   水平保持全宽，专供低进度阶段的平滑裁切，杜绝卡片压在清晰的 Tab 栏上；
     * - 需要避让底栏但 bar top 尚未上报时返回 `null`（不裁切），避免误用位于底栏后方的滚动容器底边。
     */
    fun deriveOverlayMaskBounds(key: String): Rect? {
        val snap = anchors[key] ?: return null
        val viewport = snap.viewportClipRect ?: return null
        val barTop = bottomOccludingTopPx
        if (snap.respectBottomOccludingBar && (barTop == null || barTop <= 1f)) return null
        val bottom = if (snap.respectBottomOccludingBar && barTop != null) {
            minOf(viewport.bottom, barTop)
        } else {
            viewport.bottom
        }
        if (viewport.right - viewport.left <= 1f || bottom - viewport.top <= 1f) return null
        return Rect(left = viewport.left, top = viewport.top, right = viewport.right, bottom = bottom)
    }

    /**
     * 静默滚动完成后按实际生效增量精确平移锚点（返回路径的唯一几何来源）：
     * - 绕过冻结校验直接写入（母页仍处于 0.95f 景深缩放，实时坐标不可用，只能做数学平移）；
     * - 同一滚动容器（`viewportProvider` 引用相同）的所有锚点一并平移，
     *   确保收起末段 0.35f 提前释放触摸后的高频连点仍从滚动后的新槽位起飞。
     */
    fun applySilentRevealShift(key: String, actualDeltaPx: Float) {
        if (actualDeltaPx == 0f) return
        val source = anchors[key] ?: return
        val provider = source.viewportProvider
        val snapshotEntries = anchors.entries.toList()
        for ((anchorKey, snap) in snapshotEntries) {
            val sameScrollContainer = if (provider != null && snap.viewportProvider != null) {
                snap.viewportProvider === provider
            } else {
                anchorKey == key
            }
            if (!sameScrollContainer) continue
            anchors[anchorKey] = snap.copy(
                boundsInRoot = snap.boundsInRoot.translate(0f, -actualDeltaPx),
            )
        }
    }

    /** 最新实时 bounds（未 clip、未被滚动视口截断），供起飞时计算 initialRawTopOffsetPx */
    fun liveBounds(key: String): Rect? {
        val snap = anchors[key] ?: return null
        return snap.coordinates?.takeIf { it.isAttached }?.unclippedBoundsInRoot()
    }

    /**
     * 解冻瞬间主动刷新所有已挂载锚点：切页/纵向滚动停稳后不依赖 onGloballyPositioned 再次回调，
     * 直接从最新 LayoutCoordinates / viewportProvider 补采无缩放坐标。
     * 严格只在 `!isUpdatesFrozen` 时执行，绝不写入 0.95f 景深缩放坐标。
     */
    fun refreshAllFromCoordinates() {
        if (isUpdatesFrozen) return
        val entries = anchors.entries.toList()
        for ((key, snap) in entries) {
            val coords = snap.coordinates?.takeIf { it.isAttached } ?: continue
            val liveBounds = coords.unclippedBoundsInRoot().takeIf { it.width > 1f && it.height > 1f }
            val liveViewport = snap.viewportProvider?.invoke()
            anchors[key] = snap.copy(
                boundsInRoot = liveBounds ?: snap.boundsInRoot,
                viewportClipRect = liveViewport ?: snap.viewportClipRect,
            )
        }
    }
}

val LocalMotionAnchorRegistry = staticCompositionLocalOf<MotionAnchorRegistry?> { null }

/**
 * 锚点采集与起飞防闪白修饰符（零 `composed {}` 子组合 + 常态零离屏 `GraphicsLayer`）：
 * - **层级约束**：必须挂在未受 `jellyTouch` / 按压缩放影响的基准槽位外层，确保采集到静止真实边界；
 * - **按需单层抓拍**：常态与滚动期直接 `drawContent()`，零硬件离屏层分配与零重录；仅在被点击触发转场的 1 帧门控期内，
 *   由该唯一目标槽位录制到单次 `GraphicsLayer`，起飞即隐身交接，收起结束即刻释放显存；
 * - **零绘制期坐标写回**：所有边界更新统一走 `onGloballyPositioned` + `refreshAllFromCoordinates` + `prepareAnchorForOpen`。
 */
fun Modifier.motionAnchor(
    key: String,
    cornerRadiusDp: Float = 16f,
    surfaceColor: Color = Color.Transparent,
    accentColor: Color = Color.Transparent,
    captureSnapshot: Boolean = true,
    viewportClipProvider: (() -> Rect?)? = null,
    respectBottomOccludingBar: Boolean = false,
    isDashedCard: Boolean = false,
    bottomOccludingInsetDp: Float = ContainerMotionTokens.BOTTOM_BAR_SHADOW_SAFETY_DP,
    cornerRadii: CornerRadiiDp = CornerRadiiDp.all(cornerRadiusDp),
): Modifier = this then MotionAnchorElement(
    key = key,
    cornerRadiusDp = cornerRadiusDp,
    surfaceColor = surfaceColor,
    accentColor = accentColor,
    captureSnapshot = captureSnapshot,
    viewportClipProvider = viewportClipProvider,
    respectBottomOccludingBar = respectBottomOccludingBar,
    isDashedCard = isDashedCard,
    bottomOccludingInsetDp = bottomOccludingInsetDp,
    cornerRadii = cornerRadii,
)

private data class MotionAnchorElement(
    val key: String,
    val cornerRadiusDp: Float,
    val surfaceColor: Color,
    val accentColor: Color,
    val captureSnapshot: Boolean,
    val viewportClipProvider: (() -> Rect?)?,
    val respectBottomOccludingBar: Boolean,
    val isDashedCard: Boolean,
    val bottomOccludingInsetDp: Float,
    val cornerRadii: CornerRadiiDp,
) : ModifierNodeElement<MotionAnchorNode>() {
    override fun create(): MotionAnchorNode = MotionAnchorNode(
        key = key,
        cornerRadiusDp = cornerRadiusDp,
        surfaceColor = surfaceColor,
        accentColor = accentColor,
        captureSnapshot = captureSnapshot,
        viewportClipProvider = viewportClipProvider,
        respectBottomOccludingBar = respectBottomOccludingBar,
        isDashedCard = isDashedCard,
        bottomOccludingInsetDp = bottomOccludingInsetDp,
        cornerRadii = cornerRadii,
    )

    override fun update(node: MotionAnchorNode) {
        node.updateParams(
            key = key,
            cornerRadiusDp = cornerRadiusDp,
            surfaceColor = surfaceColor,
            accentColor = accentColor,
            captureSnapshot = captureSnapshot,
            viewportClipProvider = viewportClipProvider,
            respectBottomOccludingBar = respectBottomOccludingBar,
            isDashedCard = isDashedCard,
            bottomOccludingInsetDp = bottomOccludingInsetDp,
            cornerRadii = cornerRadii,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "motionAnchor"
        properties["key"] = key
    }
}

private class MotionAnchorNode(
    var key: String,
    var cornerRadiusDp: Float,
    var surfaceColor: Color,
    var accentColor: Color,
    var captureSnapshot: Boolean,
    var viewportClipProvider: (() -> Rect?)?,
    var respectBottomOccludingBar: Boolean,
    var isDashedCard: Boolean,
    var bottomOccludingInsetDp: Float,
    var cornerRadii: CornerRadiiDp,
) : Modifier.Node(),
    GlobalPositionAwareModifierNode,
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {

    private var lastCoordinates: LayoutCoordinates? = null
    private var registeredKey: String? = null
    private var registeredRegistry: MotionAnchorRegistry? = null
    private val sourcePaint = Paint()

    fun updateParams(
        key: String,
        cornerRadiusDp: Float,
        surfaceColor: Color,
        accentColor: Color,
        captureSnapshot: Boolean,
        viewportClipProvider: (() -> Rect?)?,
        respectBottomOccludingBar: Boolean,
        isDashedCard: Boolean,
        bottomOccludingInsetDp: Float,
        cornerRadii: CornerRadiiDp,
    ) {
        val oldKey = this.key
        val metadataChanged = oldKey != key ||
            this.cornerRadiusDp != cornerRadiusDp ||
            this.cornerRadii != cornerRadii ||
            this.surfaceColor != surfaceColor ||
            this.accentColor != accentColor ||
            this.isDashedCard != isDashedCard ||
            this.respectBottomOccludingBar != respectBottomOccludingBar ||
            this.bottomOccludingInsetDp != bottomOccludingInsetDp ||
            this.viewportClipProvider !== viewportClipProvider

        this.key = key
        this.cornerRadiusDp = cornerRadiusDp
        this.cornerRadii = cornerRadii
        this.surfaceColor = surfaceColor
        this.accentColor = accentColor
        this.captureSnapshot = captureSnapshot
        this.viewportClipProvider = viewportClipProvider
        this.respectBottomOccludingBar = respectBottomOccludingBar
        this.isDashedCard = isDashedCard
        this.bottomOccludingInsetDp = bottomOccludingInsetDp

        if (oldKey != key && registeredKey == oldKey) {
            registeredRegistry?.unregister(oldKey)
            registeredKey = null
        }

        if (metadataChanged && isAttached) {
            val coords = lastCoordinates?.takeIf { it.isAttached } ?: return
            val registry = registeredRegistry
            if (registeredKey == key && registry != null && registry.isUpdatesFrozen) {
                // 冻结期仅允许主题色元数据刷新，几何与视口严格保持冻结快照
                registry.updateVisualColors(key, surfaceColor, accentColor)
            } else {
                registerWithCoordinates(coords)
            }
        }
    }

    private fun registerWithCoordinates(coords: LayoutCoordinates) {
        val registry = currentValueOf(LocalMotionAnchorRegistry) ?: return
        val alreadyRegistered = registeredKey == key &&
            registeredRegistry === registry &&
            registry.snapshot(key) != null
        // 冻结期只冻结「已注册锚点」的坐标刷新；首次挂载（如切日后的新卡片 / 空态按钮）必须入表，
        // 否则解冻时 refreshAllFromCoordinates 根本发现不了它，点击只能退化为普通淡入淡出。
        if (registry.isUpdatesFrozen && alreadyRegistered) return
        if (registeredKey != null && (registeredKey != key || registeredRegistry !== registry)) {
            registeredRegistry?.unregister(registeredKey!!)
        }
        registeredKey = key
        registeredRegistry = registry

        val bounds = coords.unclippedBoundsInRoot()
        if (bounds.width <= 1f || bounds.height <= 1f) return
        val density = currentValueOf(LocalDensity)
        val bottomInsetPx = with(density) { bottomOccludingInsetDp.dp.toPx() }
        registry.registerOrUpdate(
            key = key,
            boundsInRoot = bounds,
            cornerRadiusDp = cornerRadiusDp,
            surfaceColor = surfaceColor,
            accentColor = accentColor,
            graphicsLayer = null,
            viewportClipRect = viewportClipProvider?.invoke(),
            respectBottomOccludingBar = respectBottomOccludingBar,
            isDashedCard = isDashedCard,
            bottomOccludingInsetPx = bottomInsetPx,
            coordinates = coords,
            viewportProvider = viewportClipProvider,
            cornerRadii = cornerRadii,
        )
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        lastCoordinates = coordinates
        registerWithCoordinates(coordinates)
    }

    override fun ContentDrawScope.draw() {
        val registry = currentValueOf(LocalMotionAnchorRegistry)
        if (registry == null) {
            drawContent()
            return
        }
        // 固定先订阅 sourceAlpha 与 captureVersion，避免抓拍分支提前 return 丢 Snapshot 订阅或侧滑补采不触发重绘
        val sourceAlpha = registry.sourceAlpha(key)
        registry.captureVersion
        // 抓拍优先于 sourceAlpha 裁剪：深链直达后卡片锚点可能处于源槽隐藏状态，
        // 收起前仍需录制其完整内容作为来源快照，但录制完仍严格按 sourceAlpha 决定是否上屏，杜绝隐藏源卡 1 帧闪现。
        val pendingLayer = if (captureSnapshot) registry.pendingCaptureLayerFor(key) else null
        if (pendingLayer != null) {
            val layer = pendingLayer
            if (!layer.isReleased) {
                layer.alpha = 1f
                registry.isRecordingSourceContent = true
                try {
                    layer.record {
                        this@draw.drawContent()
                    }
                } finally {
                    registry.isRecordingSourceContent = false
                }
                registry.markSourceCaptureCompleted(key)
                if (sourceAlpha <= 0.001f) return
                if (sourceAlpha < 0.999f) {
                    layer.alpha = sourceAlpha
                    drawLayer(layer)
                    layer.alpha = 1f
                } else {
                    drawLayer(layer)
                }
                return
            }
        }
        if (sourceAlpha <= 0.001f) return
        if (sourceAlpha < 0.999f) {
            sourcePaint.alpha = sourceAlpha
            drawContext.canvas.saveLayer(
                Rect(0f, 0f, size.width, size.height),
                sourcePaint,
            )
            drawContent()
            drawContext.canvas.restore()
            return
        }
        drawContent()
    }

    override fun onDetach() {
        registeredKey?.let { oldKey ->
            registeredRegistry?.unregister(oldKey)
        }
        registeredKey = null
        registeredRegistry = null
        lastCoordinates = null
    }
}
