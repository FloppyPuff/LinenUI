package linen.ui.motion

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import linen.ui.theme.CONTINUOUS_CORNER_MIN_RADIUS_DP
import linen.ui.theme.LinenMotion
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.buildContinuousRoundedRectPath
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * 标识当前页面是否已托管在 [ContainerTransformHost] 中由根级 `PredictiveBackHandler` 接管常规返回；
 * 二级页在无内部子态（弹窗/内嵌子页）时据此不注册冗余 `BackHandler`，确保 `PredictiveBackHandler` 位于栈顶。
 */
val LocalContainerHandlesBack = staticCompositionLocalOf { false }

/**
 * 二级页统一返回键接管：仅在未被 [ContainerTransformHost] 托管时注册普通 `BackHandler`，
 * 避免遮蔽根级 `PredictiveBackHandler` 的预测性返回手势。
 */
@Composable
fun LinenSubScreenBackHandler(onBack: () -> Unit) {
    if (!LocalContainerHandlesBack.current) {
        BackHandler(onBack = onBack)
    }
}

/**
 * 详情页底部操作栏独立进退的绘制期进度读取器：
 * 全部为 lambda 读取（`graphicsLayer` 内消费），严禁每帧触发 Composable 重组。
 */
@Stable
class ContainerFlightProgress(
    val progress: () -> Float,
    val predictiveProgress: () -> Float,
    val isPredictiveCommitClosing: () -> Boolean,
    val isClosing: () -> Boolean,
)

val LocalContainerFlightProgress = staticCompositionLocalOf<ContainerFlightProgress?> { null }

/** 容器转场场景分类：A=今日横卡/设置通栏行（不缩放双内容 Crossfade）；B=课表窄竖格/顶部 +（底色融合 + 限制最小缩放） */
enum class ContainerTransformScene {
    AUTO,
    SCENE_A_WIDE,
    SCENE_B_COMPACT,
}

data class ContainerTransformEntry<T : Any>(
    val payload: T,
    val anchorKey: String?,
    val initialRect: Rect?,
    val sourceCornerDp: Float,
    val sourceSurfaceColor: Color,
    val sourceAccentColor: Color,
    val capturedLayer: GraphicsLayer?,
    val isDashedCard: Boolean = false,
    /** 每次 open 递增的唯一转场 id：仅用于 LaunchedEffect / 快照重置 / 协程身份校验，不参与语义判等 */
    val transitionId: Long = 0L,
    /** 归属主 Tab（0=今日 / 1=课表 / 2=设置），DeepLink 为 null */
    val ownerTab: Int? = null,
    /** 起飞前 1.0f 无缩放态采样的未裁切原始矩形：起飞 / 静默滚动实时追踪的数学基准（不可变） */
    val initialRawBounds: Rect? = null,
    /** 起飞前采样的垂直视觉防穿模掩膜边界（表头下沿 .. 悬浮底栏真实上沿，不扣 5dp） */
    val overlayMaskBounds: Rect? = null,
    /** 已解析的转场渲染场景（AUTO 在起飞时根据源宽度解析为 A 或 B） */
    val scene: ContainerTransformScene = ContainerTransformScene.SCENE_A_WIDE,
)

/**
 * 全程可打断容器变形物理状态机（单一数据源 + 三档速度联动版）：
 * - 单一连续进度 `flightProgress`（`0f` 源槽位 <-> `1f` 全屏）与 2D 预测性返回进度 `predictiveProgress` 统一驱动；
 * - 母页隐藏锚点严格且唯一地由 [hiddenAnchorKey] 从 [currentEntry] 实时派生，杜绝高频连点抢占时错误行变空白；
 * - 飞行容器实体底板在 `progress >= 0.06f` 期间严格保持 `alpha = 1f` 完全不透明，彻底隔绝底层母页穿透；
 * - 所有动画数值均在 `graphicsLayer` / `drawWithContent` 绘制阶段读取，120Hz 零重组。
 */
@Stable
internal class ContainerTransformSession<T : Any>(
    private val scope: CoroutineScope,
    private val anchorRegistry: MotionAnchorRegistry,
    private val silentScrollTargets: MotionSilentScrollTargets,
    private val motionSpeedProvider: () -> MotionSpeedPreset,
    private val silentRevealBreatherPx: () -> Float,
    private val graphicsContext: GraphicsContext? = null,
    private val reducedMotionProvider: () -> Boolean = { false },
    internal val sessionId: Long = 0L,
    private val onFinished: (ContainerTransformSession<T>) -> Unit = {},
) {
    private val activeProfile: MotionSpeedProfile
        get() = ContainerMotionTokens.profileFor(motionSpeedProvider(), reducedMotionProvider())

    private val isSimpleFadeMode: Boolean
        get() = !activeProfile.isContainerTransformEnabled
    var currentEntry: ContainerTransformEntry<T>? by mutableStateOf(null)
        private set

    internal val flightProgress = Animatable(0f)
    internal val predictiveProgress = Animatable(0f)
    internal var isClosing by mutableStateOf(false)
        private set

    internal var predictiveEdge by mutableIntStateOf(0)
    internal var predictiveTouchYDeltaPx by mutableFloatStateOf(0f)
    internal var commitStartRect by mutableStateOf<Rect?>(null)
    internal var commitStartCornerDp by mutableStateOf<Float?>(null)
    /** 预测性提交等待 flightProgress.snapTo(1f) 完成期间的锁定标志，防止 MutatorMutex 单帧挂起导致用旧进度算 axisT 跳变 */
    internal var isAwaitingCommitSnap by mutableStateOf(false)
        private set
    /** 预测性返回已触边激活标志：在 onPredictiveBackStart 同步置 true，防止首帧仍判定为全屏遮蔽造成背景闪清 */
    internal var isPredictiveBackActive by mutableStateOf(false)
        private set
    /** 显式失效标志（如源条目删除/迁移）：预测返回取消时必须保留，绝不飞回失效槽位 */
    private var anchorExplicitlyInvalidated = false
    /** 正在执行预测返回取消回弹时禁止立刻重录 targetSnapshotLayer */
    internal var isCancellingPredictiveBack by mutableStateOf(false)
        private set
    internal var fallbackFadeOut by mutableStateOf(false)
    internal var rootSize by mutableStateOf(Size.Zero)

    /**
     * 飞行容器首帧就绪门控：未就绪前底层源槽保持可见，且 [flightProgress] 冻结在 0f 原位重合，
     * 彻底杜绝「源槽已隐 + 浮层未画」的黑洞与「源槽未隐 + 浮层已起飞」的 1 帧双影。
     */
    internal var isOverlayReady by mutableStateOf(false)
        private set

    /** 预测性返回取消后自增，促使下次收起重新抓取最新滚动后的页面快照 */
    internal var captureResetSeq by mutableIntStateOf(0)
        private set

    /** 收起起点（打断衔接）：以当前实际绘制的外框进度为起点，避免映射进度瞬间跳回原始 p 造成闪缩 */
    private var closeStartRawProgress by mutableFloatStateOf(0f)
    private var closeStartMappedProgress by mutableFloatStateOf(0f)

    /** 同一条目反向重开起点：从当前绘制外框无缝回到全屏 */
    private var openStartRawProgress by mutableFloatStateOf(0f)
    private var openStartMappedProgress by mutableFloatStateOf(0f)

    private var activeAnimationJob: Job? = null

    /** 冷启动深链直达：新 entry 在 flightProgress 首帧快照前按 1f 全屏覆盖，绝不露出底层母页 */
    private var instantFullscreenEntryId: Long = -1L

    /** 深链直达收起前补采的源卡片快照层（entry 创建时无源层，在 dismiss 首帧按需录制） */
    private var lateSourceCapturedLayer: GraphicsLayer? = null

    /** 浮层打开期间系统/应用主题切换后重录的源快照层（替代旧主题抓拍，避免落位残影与撞色） */
    private var themeRefreshedSourceLayer: GraphicsLayer? = null
    private var themeRefreshedSurfaceColor: Color? = null
    private var themeRefreshedAccentColor: Color? = null

    /** 深链直达收起前补采的垂直防穿模掩膜边界（与常规锚点转场对齐） */
    private var lateOverlayMaskBounds: Rect? = null

    /** 每次 open 递增；仅用于 Host 的 LaunchedEffect key / 快照重置与协程身份校验，不参与语义判等 */
    private var transitionSeq: Long = 0L

    // ===== 起飞即并发的可追踪静默滚动会话（dismiss 不取消；抢占/立即关闭先 flush 再取消）=====
    private var silentSession: SilentScrollSession? = null
    private val silentTracker = SilentScrollTracker()
    private var silentJob: Job? = null
    private val silentRevealLedger = SilentRevealLedger()

    // ===== 双轴打断起点（绘制期写入的普通字段，零重组）=====
    private var lastDrawnRect: Rect? = null
    private var lastDrawnTransitionId: Long = 0L
    internal var interruptStartRect: Rect? = null

    // ===== 景深早糊/早清的方向反转锚点 =====
    private var depthAnchorProgress = 0f
    private var depthAnchorDepth = 0f

    // ===== 预测性手势速度采样（松手提交驱动收起弹簧）=====
    private val predictiveVelocityTracker = PredictiveBackVelocityTracker()

    /** 由 [ContainerTransformHost] 在飞行容器完成首帧布局后调用 */
    fun markOverlayReady() {
        val entry = currentEntry
        if (entry != null) {
            anchorRegistry.clearSourceCapture(entry.anchorKey)
            isOverlayReady = true
        }
    }

    /** 绘制 / 深度 / 预测返回统一读取的飞行进度：直达条目在首帧快照落定前按全屏 1f 处理 */
    internal fun displayFlightProgress(): Float {
        val entry = currentEntry ?: return flightProgress.value
        return if (instantFullscreenEntryId == entry.transitionId) 1f else flightProgress.value
    }

    /**
     * 视觉退场进度：返程将 [ContainerMotionTokens.SOURCE_CONVERGENCE_PROGRESS, 1f] 连续重映射到 [0f, 1f]，
     * 使底色插值、阴影/高光、内容淡变与景深/压暗在收敛交接点严格归零，消除 finishDismiss 末帧阶跃。
     */
    internal fun visualProgress(rawProgress: Float, closing: Boolean = isClosing): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        if (!closing || isSimpleFadeMode) return p
        return ContainerMotionTokens.computeClosingVisualProgress(p)
    }

    internal fun capturedLayerFor(entry: ContainerTransformEntry<T>): GraphicsLayer? =
        themeRefreshedSourceLayer ?: entry.capturedLayer ?: lateSourceCapturedLayer

    internal fun sourceSurfaceColorFor(entry: ContainerTransformEntry<T>): Color {
        val snap = entry.anchorKey?.let { anchorRegistry.snapshot(it) }
        return snap?.surfaceColor?.takeIf { it.alpha > 0.01f } ?: entry.sourceSurfaceColor
    }

    internal fun sourceAccentColorFor(entry: ContainerTransformEntry<T>): Color =
        entry.anchorKey?.let { anchorRegistry.snapshot(it)?.accentColor } ?: entry.sourceAccentColor

    internal fun sourceCornerDpFor(entry: ContainerTransformEntry<T>): Float =
        entry.anchorKey?.let { anchorRegistry.snapshot(it)?.cornerRadiusDp } ?: entry.sourceCornerDp

    internal fun sourceCornerRadiiFor(entry: ContainerTransformEntry<T>): CornerRadiiDp =
        entry.anchorKey?.let { anchorRegistry.snapshot(it)?.cornerRadii }
            ?: CornerRadiiDp.all(entry.sourceCornerDp)

    internal fun isDashedCardFor(entry: ContainerTransformEntry<T>): Boolean {
        if (entry.isDashedCard) return true
        if (entry.initialRect != null) return false
        return entry.anchorKey?.let { anchorRegistry.snapshot(it)?.isDashedCard } == true
    }

    internal fun overlayMaskBoundsFor(entry: ContainerTransformEntry<T>): Rect? =
        entry.overlayMaskBounds ?: lateOverlayMaskBounds

    private fun releaseEntryLayer(entry: ContainerTransformEntry<T>?) {
        val layer = entry?.capturedLayer
        if (layer != null && !layer.isReleased) {
            graphicsContext?.releaseGraphicsLayer(layer)
        }
        val refreshed = themeRefreshedSourceLayer
        if (refreshed != null && !refreshed.isReleased) {
            graphicsContext?.releaseGraphicsLayer(refreshed)
        }
        val late = lateSourceCapturedLayer
        if (late != null && !late.isReleased) {
            graphicsContext?.releaseGraphicsLayer(late)
        }
        themeRefreshedSourceLayer = null
        themeRefreshedSurfaceColor = null
        themeRefreshedAccentColor = null
        lateSourceCapturedLayer = null
        lateOverlayMaskBounds = null
    }

    /**
     * 主题/配色在浮层打开期间发生变化时，旧主题抓拍的源快照与旧底色不能直接用于收起落位：
     * 释放旧源快照并按当前锚点最新主题色重新抓拍一帧，保证收起末段源内容与新主题一致。
     */
    private fun refreshSourceCaptureIfThemeChanged(entry: ContainerTransformEntry<T>) {
        val key = entry.anchorKey ?: return
        val originalLayer = entry.capturedLayer ?: return
        val liveSurface = sourceSurfaceColorFor(entry)
        val liveAccent = sourceAccentColorFor(entry)
        val lastSurface = themeRefreshedSurfaceColor ?: entry.sourceSurfaceColor
        val lastAccent = themeRefreshedAccentColor ?: entry.sourceAccentColor
        val colorsChanged =
            (liveSurface.alpha > 0.01f && liveSurface != lastSurface) ||
                (liveAccent.alpha > 0.01f && liveAccent != lastAccent)
        if (!colorsChanged) return
        val existingRefreshed = themeRefreshedSourceLayer
        if (existingRefreshed != null && !existingRefreshed.isReleased) {
            graphicsContext?.releaseGraphicsLayer(existingRefreshed)
        }
        themeRefreshedSourceLayer = null
        if (!originalLayer.isReleased) {
            graphicsContext?.releaseGraphicsLayer(originalLayer)
        }
        graphicsContext?.createGraphicsLayer()?.also { layer ->
            themeRefreshedSourceLayer = layer
            themeRefreshedSurfaceColor = liveSurface
            themeRefreshedAccentColor = liveAccent
            anchorRegistry.requestSourceCapture(key, layer)
        }
    }

    internal fun releaseOwnedLayerOnDispose() {
        silentSession?.let { pending ->
            if (!pending.guardReleaseScheduled) {
                pending.guardReleaseScheduled = true
                silentScrollTargets.endSession(pending.tab)
            }
            silentSession = null
        }
        anchorRegistry.clearSourceCapture(currentEntry?.anchorKey)
        releaseEntryLayer(currentEntry)
    }

    /** 侧滑跟手是否正在进行：任何 >0.1% 的 predictiveProgress 都必须让底页保持可见/模糊。 */
    val isPredictiveBackInFlight: Boolean
        get() = predictiveProgress.value > 0.001f

    /** 当前浮层是否已静止铺满全屏且不透明（下层 Z=0/Z=1 可安全卸载全屏 BlurEffect 节省 Vulkan 显存） */
    val isRestingOpaqueFullscreen: Boolean
        get() = currentEntry != null &&
            !isClosing &&
            !isPredictiveBackActive &&
            !isPredictiveBackInFlight &&
            !fallbackFadeOut &&
            displayFlightProgress() >= 0.999f

    /**
     * 当前应绘制的外框进度：
     * - 展开方向使用提前贴边映射；
     * - 收起方向按收起瞬间的实际绘制进度线性缩放，半途打断绝不跳变；
     * - 同一条目反向重开时从当前绘制进度连续回到 1f。
     */
    internal fun currentBoundsProgress(rawProgress: Float): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        if (isClosing) {
            val startRaw = closeStartRawProgress
            if (startRaw > 0.001f) {
                return (closeStartMappedProgress * (p / startRaw).coerceIn(0f, 1f)).coerceIn(0f, 1f)
            }
            return p
        }
        val startRaw = openStartRawProgress
        if (startRaw > 0.001f && p >= startRaw) {
            val t = ((p - startRaw) / (1f - startRaw).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
            return (openStartMappedProgress + (1f - openStartMappedProgress) * t).coerceIn(0f, 1f)
        }
        return ContainerMotionTokens.computeContainerBoundsProgress(p)
    }

    private fun resetInterruptAnchors() {
        closeStartRawProgress = 0f
        closeStartMappedProgress = 0f
        openStartRawProgress = 0f
        openStartMappedProgress = 0f
    }

    /** 展开轴归一化进度（0=本次转场起点，1=全屏）；末段打断（1-start≈0）返回 1 防 NaN */
    internal fun openingAxisProgress(mappedProgress: Float): Float {
        val start = openStartMappedProgress
        if (1f - start <= 1e-4f) return 1f
        return ((mappedProgress - start) / (1f - start)).coerceIn(0f, 1f)
    }

    /** 收起轴归一化进度（0=收起起点，1=源槽位）；极早打断（start≈0）返回 1 防 NaN */
    internal fun closingAxisProgress(mappedProgress: Float): Float {
        val start = closeStartMappedProgress
        if (start <= 1e-4f) return 1f
        return (1f - mappedProgress / start).coerceIn(0f, 1f)
    }

    /**
     * 首帧门控协程在起飞前被取消时的原子清场：
     * 绝不允许残留 `currentEntry != null && flightProgress == 0f && isOverlayReady == false`
     * 的僵死 1:1 快照（会表现为无模糊真假双影）。
     */
    private fun clearAbandonedEntry() {
        flushSilentScroll()
        val old = currentEntry
        anchorRegistry.clearSourceCapture(old?.anchorKey)
        instantFullscreenEntryId = -1L
        currentEntry = null
        releaseEntryLayer(old)
        isOverlayReady = false
        isClosing = false
        fallbackFadeOut = false
        commitStartRect = null
        commitStartCornerDp = null
        isAwaitingCommitSnap = false
        isPredictiveBackActive = false
        interruptStartRect = null
        resetDepthAnchor()
        resetPredictiveVelocity()
        resetInterruptAnchors()
        onFinished(this)
    }

    val isVisible: Boolean
        get() = currentEntry != null

    val activePayload: T?
        get() = currentEntry?.payload

    /**
     * 单一数据源：当前母页中唯一隐藏的锚点 Key，严格由当前飞行容器内正在渲染的 [currentEntry] 实时派生。
     * 收起期间保持底槽隐藏直至容器完全贴合原位（默认 `progress <= 0.01f`）再瞬间交接，
     * 彻底消除最后 ~50ms 视差重影；源占位快照缺失时退回尾段 alpha 起点交接。
     */
    val hiddenAnchorKey: String?
        get() {
            if (isSimpleFadeMode) return null
            val entry = currentEntry ?: return null
            // 首帧门控：飞行容器尚未完成首帧布局前，绝不提前隐藏底层源槽
            if (!isOverlayReady) return null
            if (fallbackFadeOut) return null
            val key = entry.anchorKey ?: return null
            if (entry.initialRect == null && resolveLiveReturnRect(entry) == null) return null
            // 原子交接：包含弹簧长尾在内全程保持源槽隐藏，仅在 finishDismiss 同一帧恢复可见
            return key
        }

    /**
     * 底层真实源控件的交接 alpha（唯一数据源，原子交接）：
     * - 非本 entry 的锚点 / 无转场 / 简化淡出 / 锚点失效时恒为 1f；
     * - 有效锚点转场期间全程严格 0f（展开与收起含弹簧长尾都不得提前露出真实源卡片），
     *   直到 finishDismiss 卸载飞行容器的同一帧才瞬间恢复 1f，杜绝尾段双影叠加。
     * 仅由绘制阶段读取，不触发重组。
     */
    fun sourceAlphaForKey(key: String): Float {
        if (isSimpleFadeMode) return 1f
        val entry = currentEntry ?: return 1f
        if (entry.anchorKey != key) return 1f
        if (!isOverlayReady) return 1f
        if (fallbackFadeOut) return 1f
        if (entry.initialRect == null && resolveLiveReturnRect(entry) == null) return 1f
        return 0f
    }

    /** 供底层 `MainSpaceLayer` 同步景深退场使用（预测性返回拖动时实时回弹清晰；系统移除动画时归零零开销） */
    /**
     * 底层景深进度（与容器边界进度共用 flightProgress，但经过非线性感知曲线重映射）：
     * - 展开：0..0.08 启动死区保持 0，随后 `((p-0.08)/0.84)^1.45` 柔和爬升；
     * - 收起：`((p-0.10)/0.90)^1.50`，视觉进度 0.10 以下清零，与容器落位同步恢复清晰；
     * - 方向反转用锚点归一化保持连续；预测性侧滑时按 backFactor = 1 - pBack * 0.65 减轻景深。
     */
    internal fun displayCurveProgress(rawP: Float = displayFlightProgress().coerceIn(0f, 1f)): Float =
        if (isAwaitingCommitSnap) 1f else visualProgress(rawP, isClosing)

    val effectiveDepthProgress: Float
        get() {
            if (currentEntry == null || !activeProfile.isDepthBlurEnabled) return 0f
            val rawP = displayFlightProgress().coerceIn(0f, 1f)
            val p = displayCurveProgress(rawP)
            val anchorP = visualProgress(depthAnchorProgress, isClosing)
            val back = predictiveProgress.value.coerceIn(0f, 1f)
            val depth = ContainerMotionTokens.computeUnifiedDepthProgress(
                progress = p,
                isClosing = isClosing,
                anchorProgress = anchorP,
                anchorDepth = depthAnchorDepth,
            )
            val backFactor = if (isClosing) 1f else (1f - back * 0.65f)
            return (depth * backFactor).coerceIn(0f, 1f)
        }

    /** 方向翻转瞬间记录锚点：翻转到收起时记录乘过 pBack 系数的真实有效深度，防止松手瞬间反跳 */
    private fun captureDepthAnchorForFlip(flipToClosing: Boolean) {
        val rawP = displayFlightProgress().coerceIn(0f, 1f)
        val back = predictiveProgress.value.coerceIn(0f, 1f)
        val oldClosing = !flipToClosing
        val previousDepth = ContainerMotionTokens.computeUnifiedDepthProgress(
            progress = visualProgress(rawP, oldClosing),
            isClosing = oldClosing,
            anchorProgress = visualProgress(depthAnchorProgress, oldClosing),
            anchorDepth = depthAnchorDepth,
        )
        // 锚点始终保存原始 flightProgress，读取时按当前方向转换为视觉进度，保证翻转连续
        depthAnchorProgress = rawP
        depthAnchorDepth = if (flipToClosing) {
            (previousDepth * (1f - back * 0.65f)).coerceIn(0f, 1f)
        } else {
            previousDepth.coerceIn(0f, 1f)
        }
    }

    private fun resetDepthAnchor() {
        depthAnchorProgress = 0f
        depthAnchorDepth = 0f
    }

    /**
     * 关闭起点景深锚定：
     * - 静止全屏且未拖拽：强制 1f，避免普通返回 / 快速侧滑在首帧读到被重置的 0f；
     * - 已拖拽减轻模糊的预测性提交：继承当前真实 effectiveDepth（已乘 backFactor）。
     */
    private fun anchorDepthForClose() {
        val p = displayFlightProgress().coerceIn(0f, 1f)
        val currentDepth = effectiveDepthProgress
        depthAnchorProgress = p
        depthAnchorDepth = ContainerMotionTokens.computeCloseDepthAnchor(
            progress = p,
            predictiveProgress = predictiveProgress.value,
            currentEffectiveDepth = currentDepth,
            blurEnabled = activeProfile.isDepthBlurEnabled,
        )
    }

    private fun resetPredictiveVelocity() {
        predictiveVelocityTracker.reset()
    }

    /** 松手提交速度：flightProgress 从 1f -> 0f，directionSign = -1f 返回 [-2.2f, 0f] */
    private fun resolvePredictiveReleaseVelocity(): Float =
        predictiveVelocityTracker.computeReleaseVelocity(directionSign = -1f)

    /** 绘制期记录当前外框，供方向反转 / 侧滑提交时作为无跳变插值起点 */
    internal fun recordDrawnRect(transitionId: Long, rect: Rect) {
        lastDrawnTransitionId = transitionId
        lastDrawnRect = rect
    }

    /**
     * 展开与静止展示态拦截底层触摸；
     * 一旦进入收起态（`isClosing == true`），立即放行底层触摸（ColorOS / iOS 风格零延迟抢占），
     * 允许用户在返回飞行途中的任意时刻瞬间点开下一个选项或重开当前项。
     */
    val shouldBlockUnderlyingTouches: Boolean
        get() = currentEntry != null && !isClosing

    /** 预测性返回启用条件：只要存在正在展示或展开中的容器即可拦截（支持半途打断折返） */
    val canHandlePredictiveBack: Boolean
        get() = currentEntry != null && !isClosing

    /** 收起途中同一 payload + anchorKey 被重新点击：继承当前位置与当前速度无缝折返展开 */
    internal fun reopenFromClosing(): Boolean {
        val existing = currentEntry ?: return false
        if (!isClosing || fallbackFadeOut) return false
        val inheritedVelocity = flightProgress.velocity
        activeAnimationJob?.cancel()
        // 以当前实际绘制的外框进度为反向起点，避免从收起缩放进度瞬间跳回映射进度
        val raw = displayFlightProgress().coerceIn(0f, 1f)
        openStartRawProgress = raw
        openStartMappedProgress = currentBoundsProgress(raw)
        // 深度锚点承接当前收起期深度；轴插值起点承接当前真实外框，方向反转零跳变
        captureDepthAnchorForFlip(flipToClosing = false)
        interruptStartRect = lastDrawnRect?.takeIf { lastDrawnTransitionId == existing.transitionId }
        isClosing = false
        commitStartRect = null
        commitStartCornerDp = null
        isAwaitingCommitSnap = false
        isPredictiveBackActive = false
        closeStartRawProgress = 0f
        closeStartMappedProgress = 0f
        resetPredictiveVelocity()
        activeAnimationJob = scope.launch {
            val profile = activeProfile
            predictiveProgress.snapTo(0f)
            if (!isOverlayReady) {
                snapshotFlow { isOverlayReady }.first { it }
            }
            if (!profile.isContainerTransformEnabled) {
                flightProgress.animateTo(1f, tween(profile.fadeDurationMs))
            } else {
                // 反向重开：完整继承收起瞬间 currentVelocity，不重置位置或速度
                flightProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = profile.boundsSpring,
                    initialVelocity = inheritedVelocity,
                )
            }
            if (displayFlightProgress() > 0.98f) {
                flightProgress.snapTo(1f)
                depthAnchorProgress = 1f
                depthAnchorDepth = 1f
            }
        }
        return true
    }

    fun open(
        payload: T,
        anchorKey: String?,
        fallbackCornerDp: Float = 16f,
        fallbackSurfaceColor: Color = Color.Transparent,
        fallbackAccentColor: Color = Color.Transparent,
        ownerTab: Int? = null,
        scene: ContainerTransformScene = ContainerTransformScene.AUTO,
        allowLiveAnchorRefresh: Boolean = true,
    ) {
        instantFullscreenEntryId = -1L

        // 抢占 / 上一会话仍在跑：先把已生效增量纯数学写回注册表（同列表兄弟锚点同步）并取消旧平滑滚动，
        // 之后才采样新锚点——确保拿到的是无景深缩放污染、且已同步平移的精准坐标。
        flushSilentScroll()
        // 抢占开新卡：深度从旧转场的当前有效值续接，避免背景模糊瞬间归零
        val inheritedDepth = if (currentEntry != null) effectiveDepthProgress else 0f
        resetPredictiveVelocity()
        // 原子抢占切换：在替换 currentEntry 前采样新锚点，随后一步原子更新 currentEntry（单一数据源自动切换隐藏行）
        activeAnimationJob?.cancel()
        // 仅在该控制器无任何在飞 Session（母页处于 1.0f 无缩放态）时才实时补采锚点；
        // 旧 Session 在低 Z-order 收尾时母页仍处于 0.945f 景深缩放，必须读取冻结静止坐标防止污染。
        val sampleLive = allowLiveAnchorRefresh && currentEntry == null && displayFlightProgress() <= 0.001f
        // 起飞几何一律使用未裁切原始矩形：完整卡片越过正在退场模糊的表头 / 悬浮底栏自然膨胀；
        // 被顶栏或底栏遮挡的卡片不再从「半截槽位」起飞。
        val validRect = anchorKey?.let {
            if (sampleLive) {
                anchorRegistry.prepareAnchorForOpen(it, rootSize)
            } else {
                anchorRegistry.resolveOpenBounds(it, rootSize)
            }
        }
        val snap = anchorKey?.let { anchorRegistry.snapshot(it) }
        // 禁用实时读数只在无缩放态成立；预抢占（另一 entry 收起中）直接取冻结前的静止缓存
        val rawBounds = if (sampleLive) {
            anchorKey?.let { anchorRegistry.liveBounds(it) } ?: snap?.boundsInRoot
        } else {
            snap?.boundsInRoot
        }
        // 起飞即并发：只依赖起飞前 1.0f 无缩放态采样的 raw + safeViewport 纯数值，不等待 resting；
        // 容器展开与底层列表平滑滚入并行发生，半途打断也不取消滚动。
        val silentScrollDelta = if (
            anchorKey != null && validRect != null && ownerTab != null &&
            activeProfile.isContainerTransformEnabled
        ) {
            val safeViewport = anchorRegistry.deriveRevealSafeViewport(anchorKey)
            if (safeViewport != null && rawBounds != null) {
                ContainerMotionTokens.computeSilentRevealScrollDeltaPx(
                    rawBounds = rawBounds,
                    safeViewport = safeViewport,
                    breathingMarginPx = silentRevealBreatherPx(),
                )
            } else {
                0f
            }
        } else {
            0f
        }
        val overlayMaskBounds = if (anchorKey != null && validRect != null) {
            anchorRegistry.deriveOverlayMaskBounds(anchorKey)
        } else {
            null
        }

        val previousEntry = currentEntry
        val sourceLayer = if (
            anchorKey != null && validRect != null && activeProfile.isContainerTransformEnabled
        ) {
            graphicsContext?.createGraphicsLayer()?.also { layer ->
                anchorRegistry.requestSourceCapture(anchorKey, layer)
            }
        } else {
            null
        }

        val resolvedScene = when (scene) {
            ContainerTransformScene.AUTO -> {
                if (validRect != null && rootSize.width > 0f &&
                    validRect.width < rootSize.width * 0.45f
                ) {
                    ContainerTransformScene.SCENE_B_COMPACT
                } else {
                    ContainerTransformScene.SCENE_A_WIDE
                }
            }
            else -> scene
        }
        val entry = ContainerTransformEntry(
            payload = payload,
            anchorKey = anchorKey,
            initialRect = validRect,
            sourceCornerDp = snap?.cornerRadiusDp ?: fallbackCornerDp,
            sourceSurfaceColor = snap?.surfaceColor ?: fallbackSurfaceColor,
            sourceAccentColor = snap?.accentColor ?: fallbackAccentColor,
            capturedLayer = sourceLayer ?: snap?.graphicsLayer,
            isDashedCard = snap?.isDashedCard ?: false,
            transitionId = ++transitionSeq,
            ownerTab = ownerTab,
            initialRawBounds = rawBounds,
            overlayMaskBounds = overlayMaskBounds,
            scene = resolvedScene,
        )

        isClosing = false
        fallbackFadeOut = false
        commitStartRect = null
        commitStartCornerDp = null
        isAwaitingCommitSnap = false
        isPredictiveBackActive = false
        predictiveTouchYDeltaPx = 0f
        resetInterruptAnchors()
        isOverlayReady = false
        // 新转场轴起点归零；深度锚点从抢占前的有效值续接（冷启动为 0）
        interruptStartRect = null
        depthAnchorProgress = 0f
        depthAnchorDepth = inheritedDepth.coerceIn(0f, 1f)
        currentEntry = entry
        if (previousEntry !== entry) {
            releaseEntryLayer(previousEntry)
        }

        if (abs(silentScrollDelta) >= 0.5f) {
            startSilentScroll(entry, silentScrollDelta)
        }

        activeAnimationJob = scope.launch {
            var animationStarted = false
            try {
                val profile = activeProfile
                predictiveProgress.snapTo(0f)
                flightProgress.snapTo(0f)
                // 首帧门控：等待飞行容器完成首帧布局后再开始位移；期间源槽可见且容器停在 0f 原位重合
                snapshotFlow { isOverlayReady }.first { it }
                animationStarted = true
                if (!profile.isContainerTransformEnabled) {
                    flightProgress.animateTo(1f, tween(profile.fadeDurationMs))
                } else {
                    // 展开正向爆发初速（v0² < stiffness，严格零过冲）
                    flightProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = profile.boundsSpring,
                        initialVelocity = profile.openInitialVelocity,
                    )
                }
                if (displayFlightProgress() > 0.98f) {
                    flightProgress.snapTo(1f)
                    // 静止全屏态把景深锚点固定在 1f，普通返回首帧不会读到旧的 0f
                    depthAnchorProgress = 1f
                    depthAnchorDepth = 1f
                }
            } finally {
                // 等待首帧期间被取消（Tab 切换 / 滚动 / 抢占 / 预测返回）时原子清场，
                // 绝不残留 p=0 + isOverlayReady=false 的僵死 1:1 快照
                if (MotionConcurrencyPolicy.shouldClearAbandonedEntry(
                        entryMatches = currentEntry === entry,
                        animationStarted = animationStarted,
                        isClosing = isClosing,
                        progress = displayFlightProgress(),
                    )
                ) {
                    clearAbandonedEntry()
                }
            }
        }
    }

    /**
     * 深链直达立即展开：无起飞动画，首帧即全屏不透明覆盖底层页面（冷启动也不露出后面的今日/课表）；
     * 返回时仍复用标准 [dismiss] 容器收起动画回到目标 Tab。
     */
    fun openImmediate(
        payload: T,
        anchorKey: String? = null,
        ownerTab: Int? = null,
    ) {
        flushSilentScroll()
        activeAnimationJob?.cancel()
        val previousEntry = currentEntry
        anchorRegistry.clearSourceCapture(previousEntry?.anchorKey)
        releaseEntryLayer(previousEntry)
        val entry = ContainerTransformEntry(
            payload = payload,
            anchorKey = anchorKey,
            initialRect = null,
            sourceCornerDp = 20f,
            sourceSurfaceColor = Color.Transparent,
            sourceAccentColor = Color.Transparent,
            capturedLayer = null,
            isDashedCard = false,
            transitionId = ++transitionSeq,
            ownerTab = ownerTab,
            initialRawBounds = null,
            overlayMaskBounds = null,
        )
        isClosing = false
        fallbackFadeOut = false
        commitStartRect = null
        commitStartCornerDp = null
        isAwaitingCommitSnap = false
        isPredictiveBackActive = false
        predictiveTouchYDeltaPx = 0f
        resetInterruptAnchors()
        instantFullscreenEntryId = entry.transitionId
        currentEntry = entry
        isOverlayReady = true
        depthAnchorProgress = 1f
        depthAnchorDepth = 1f
        resetPredictiveVelocity()
        activeAnimationJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            predictiveProgress.snapTo(0f)
            flightProgress.snapTo(1f)
            if (currentEntry === entry) {
                instantFullscreenEntryId = -1L
            }
        }
    }

    /**
     * 显式将当前条目的源锚点标记为失效（例如在课程详情页删除了课程，或经编辑修改了星期/节次导致原槽位迁移）：
     * 关闭详情页时安全降级为原位微缩淡出，严禁飞向空槽或 `(0, 0)`。
     */
    fun invalidateAnchor() {
        if (currentEntry != null) {
            anchorExplicitlyInvalidated = true
            fallbackFadeOut = true
        }
    }

    /** 常规返回（点击顶栏返回键或业务完成关闭）：平滑吸回实时源槽位，锚点失效则安全微缩淡出 */
    fun dismiss() {
        val entry = currentEntry ?: return
        if (isClosing) return
        val inheritedVelocity = flightProgress.velocity
        activeAnimationJob?.cancel()
        // 以当前实际绘制的外框进度为收起起点；展开半途打断时从映射后进度线性收回，绝不闪缩
        val raw = displayFlightProgress().coerceIn(0f, 1f)
        closeStartRawProgress = raw
        closeStartMappedProgress = currentBoundsProgress(raw)
        openStartRawProgress = 0f
        openStartMappedProgress = 0f
        // 深度锚点承接展开期当前值；轴插值起点承接当前真实外框（无绘制记录时回退起飞槽位）
        anchorDepthForClose()
        // 静止全屏态直接以 root fullRect 起步，绝不使用展开半程遗留的 lastDrawnRect
        interruptStartRect = if (raw >= 0.999f && rootSize.width > 1f && rootSize.height > 1f) {
            Rect(0f, 0f, rootSize.width, rootSize.height)
        } else {
            lastDrawnRect?.takeIf { lastDrawnTransitionId == entry.transitionId }
                ?: entry.initialRect
        }
        // 收起前实时刷新目标锚点：仅在静止全屏遮蔽态（母页无景深缩放）时补采，
        // 半途打断的展开/侧滑绝不读取被景深缩放污染的 live bounds，沿用冻结的原始布局坐标。
        val anchorKeyForClose = entry.anchorKey
        if (!fallbackFadeOut && anchorKeyForClose != null && isRestingOpaqueFullscreen) {
            anchorRegistry.prepareAnchorForOpen(anchorKeyForClose, rootSize)
        }
        refreshSourceCaptureIfThemeChanged(entry)
        val liveRect = if (fallbackFadeOut) null else resolveLiveReturnRect(entry)
        fallbackFadeOut = (liveRect == null)
        // 深链直达 entry 无创建期源层：收起首帧按需录制今日课程卡快照，
        // 使容器中段/末段的源内容交接与常规卡片转场完全一致，避免白板/白条闪帧。
        val lateKey = entry.anchorKey
        if (entry.capturedLayer == null && liveRect != null && lateKey != null) {
            if (lateOverlayMaskBounds == null) {
                lateOverlayMaskBounds = anchorRegistry.deriveOverlayMaskBounds(lateKey)
            }
            if (lateSourceCapturedLayer == null) {
                graphicsContext?.createGraphicsLayer()?.also { layer ->
                    lateSourceCapturedLayer = layer
                    anchorRegistry.requestSourceCapture(lateKey, layer)
                }
            }
        }
        isClosing = true
        isAwaitingCommitSnap = false
        isPredictiveBackActive = false

        activeAnimationJob = scope.launch {
            try {
                val profile = activeProfile
                if (instantFullscreenEntryId == entry.transitionId) {
                    flightProgress.snapTo(1f)
                    instantFullscreenEntryId = -1L
                }
                if (!profile.isContainerTransformEnabled) {
                    flightProgress.animateTo(0f, tween(profile.fadeDurationMs))
                } else {
                    // 收起：完整继承打断瞬间的 currentVelocity，临界阻尼自然刹停折返
                    flightProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = profile.closeSpring,
                        initialVelocity = inheritedVelocity,
                    )
                }
                // 收尾对齐到绝对原位，确保源槽显形与容器清场同一帧完成，底板不再多停留数帧
                if (displayFlightProgress() > 0f) flightProgress.snapTo(0f)
            } finally {
                // 正常结束或被并发打断都必须按 entry 身份原子清场，绝不留孤立 currentEntry
                if (currentEntry === entry && isClosing) {
                    finishDismiss(entry)
                }
            }
        }
    }

    /** 立即关闭（例如极端切换场景）：先 flush 已生效滚动增量，再取消平滑滚动 */
    fun dismissImmediate() {
        flushSilentScroll()
        activeAnimationJob?.cancel()
        instantFullscreenEntryId = -1L
        val old = currentEntry
        anchorRegistry.clearSourceCapture(old?.anchorKey)
        currentEntry = null
        releaseEntryLayer(old)
        isClosing = false
        fallbackFadeOut = false
        commitStartRect = null
        commitStartCornerDp = null
        isAwaitingCommitSnap = false
        isPredictiveBackActive = false
        interruptStartRect = null
        isOverlayReady = false
        resetDepthAnchor()
        resetPredictiveVelocity()
        resetInterruptAnchors()
        activeAnimationJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            flightProgress.snapTo(0f)
            predictiveProgress.snapTo(0f)
        }
    }

    /** 多 Session 淘汰 / 立即清场：彻底取消动画与静默滚动并释放源快照层，不触发反向重开 */
    internal fun evictImmediate() {
        flushSilentScroll()
        activeAnimationJob?.cancel()
        silentJob?.cancel()
        silentJob = null
        instantFullscreenEntryId = -1L
        val old = currentEntry
        anchorRegistry.clearSourceCapture(old?.anchorKey)
        currentEntry = null
        releaseEntryLayer(old)
        isClosing = false
        fallbackFadeOut = false
        commitStartRect = null
        commitStartCornerDp = null
        isAwaitingCommitSnap = false
        isPredictiveBackActive = false
        isOverlayReady = false
        interruptStartRect = null
        resetDepthAnchor()
        resetPredictiveVelocity()
        resetInterruptAnchors()
    }

    internal suspend fun onPredictiveBackStart(expectedEntry: ContainerTransformEntry<T>, swipeEdge: Int) {
        if (currentEntry !== expectedEntry) return
        activeAnimationJob?.cancel()
        if (instantFullscreenEntryId == expectedEntry.transitionId) {
            flightProgress.snapTo(1f)
            instantFullscreenEntryId = -1L
        }
        // 首帧状态必须原子落定：清掉上一次取消/提交残留的 pBack 与旧 dragStartRect，
        // 否则首个 progress 事件会把「静止全屏」与旧的半程窗口混合，出现 1 帧瞬移。
        predictiveProgress.snapTo(0f)
        predictiveEdge = swipeEdge
        predictiveTouchYDeltaPx = 0f
        resetPredictiveVelocity()
        val anchorKeyForBack = expectedEntry.anchorKey
        if (anchorKeyForBack != null && !fallbackFadeOut) {
            if (isRestingOpaqueFullscreen) {
                anchorRegistry.prepareAnchorForOpen(anchorKeyForBack, rootSize)
            }
            if (resolveLiveReturnRect(expectedEntry) != null) {
                refreshSourceCaptureIfThemeChanged(expectedEntry)
                if (expectedEntry.overlayMaskBounds == null && lateOverlayMaskBounds == null) {
                    lateOverlayMaskBounds = anchorRegistry.deriveOverlayMaskBounds(anchorKeyForBack)
                }
                if (expectedEntry.capturedLayer == null && lateSourceCapturedLayer == null) {
                    graphicsContext?.createGraphicsLayer()?.also { layer ->
                        lateSourceCapturedLayer = layer
                        anchorRegistry.requestSourceCapture(anchorKeyForBack, layer)
                    }
                }
            }
        }
        val fullRect = Rect(0f, 0f, rootSize.width, rootSize.height)
        interruptStartRect = if (displayFlightProgress() >= 0.999f && rootSize.width > 1f) {
            fullRect
        } else {
            lastDrawnRect?.takeIf {
                lastDrawnTransitionId == expectedEntry.transitionId &&
                    it.width > 1f && it.height > 1f
            } ?: expectedEntry.initialRect
        }
        // 首帧就把 commit 起点对齐到当前真实全屏/打断窗口，避免静止态 lastDrawnRect 仍是展开半程旧值
        interruptStartRect?.let {
            lastDrawnRect = it
            lastDrawnTransitionId = expectedEntry.transitionId
        }
        // 同步关闭全屏遮蔽判定，确保侧滑第 0 帧背景模糊与全屏压暗即已就绪，杜绝首帧闪清
        isPredictiveBackActive = true
        if (displayFlightProgress() < 0.96f) {
            val liveRect = resolveLiveReturnRect(expectedEntry)
            fallbackFadeOut = (liveRect == null)
        }
    }

    internal suspend fun onPredictiveBackProgress(
        expectedEntry: ContainerTransformEntry<T>,
        progress: Float,
        swipeEdge: Int,
        touchYDeltaPx: Float,
    ) {
        if (currentEntry !== expectedEntry) return
        predictiveEdge = swipeEdge
        predictiveTouchYDeltaPx = touchYDeltaPx
        val clamped = progress.coerceIn(0f, 1f)
        // 手势进度速度采样：忽略 <4ms 噪声；提交时若已停稳 >80ms 则归零
        predictiveVelocityTracker.record(clamped)
        predictiveProgress.snapTo(clamped)
    }

    internal fun onPredictiveBackCancel(expectedEntry: ContainerTransformEntry<T>) {
        // 严格比对引用：防止高频连点抢占新页面后，旧 PredictiveBackHandler 的 CancellationException 反向污染新页面状态
        if (currentEntry !== expectedEntry || isClosing) return
        activeAnimationJob?.cancel()
        isClosing = false
        commitStartRect = null
        commitStartCornerDp = null
        isAwaitingCommitSnap = false
        isPredictiveBackActive = false
        isCancellingPredictiveBack = true
        predictiveEdge = 0
        predictiveTouchYDeltaPx = 0f
        lateSourceCapturedLayer?.let { layer ->
            if (!layer.isReleased) graphicsContext?.releaseGraphicsLayer(layer)
        }
        lateSourceCapturedLayer = null
        captureResetSeq++
        // 取消返回后按实时锚点与显式失效标记重新裁决降级状态，绝不覆盖显式 invalidateAnchor()
        fallbackFadeOut = anchorExplicitlyInvalidated || resolveLiveReturnRect(expectedEntry) == null
        // 注意：不清空 openStart 打断锚点，确保反向重开途中触发预测返回取消时外框仍然连续
        activeAnimationJob = scope.launch {
            try {
                val profile = activeProfile
                launch {
                    if (!profile.isContainerTransformEnabled) {
                        predictiveProgress.snapTo(0f)
                    } else {
                        predictiveProgress.animateTo(0f, profile.predictiveCancelSpring)
                    }
                    predictiveTouchYDeltaPx = 0f
                }
                if (displayFlightProgress() < 0.999f) {
                    if (!profile.isContainerTransformEnabled) {
                        flightProgress.animateTo(1f, tween(profile.fadeDurationMs))
                    } else {
                        flightProgress.animateTo(1f, profile.boundsSpring)
                    }
                }
                // 收尾对齐到绝对满屏，杜绝弹簧阈值提前停在中缩窗状态
                if (displayFlightProgress() > 0.98f) {
                    flightProgress.snapTo(1f)
                    depthAnchorProgress = 1f
                    depthAnchorDepth = 1f
                }
            } finally {
                if (currentEntry === expectedEntry) {
                    isCancellingPredictiveBack = false
                }
            }
        }
    }

    internal fun onPredictiveBackCommit(expectedEntry: ContainerTransformEntry<T>, screenCornerDp: Float) {
        if (currentEntry !== expectedEntry || isClosing) return
        activeAnimationJob?.cancel()
        // 先按当前实际绘制进度采样（含提前贴边映射/双轴进度与速度），再进入收起态；
        // 深度锚点必须记下乘过 pBack 系数的真实有效深度，防止松手瞬间背景模糊反跳变糊
        val rawFlight = displayFlightProgress().coerceIn(0f, 1f)
        val visualFlight = currentBoundsProgress(rawFlight)
        val openAxisT = openingAxisProgress(visualFlight)
        val pBack = predictiveProgress.value.coerceIn(0f, 1f)
        val releaseVelocity = resolvePredictiveReleaseVelocity()
        val prevInterruptRect = interruptStartRect
        // 顺序约束：必须趁 predictiveProgress 仍在生效（backFactor = 1 - pBack * 0.65 已计入
        // effectiveDepthProgress）先锁定当前真实景深，再重置 predictiveProgress / 起算收起弹簧。
        anchorDepthForClose()
        // 提交后收起弹簧从 flightProgress = 1f 起算，锚点进度必须同步对齐到 1f，
        // 否则半途侧滑提交瞬间会按旧 anchorProgress 重算景深导致背景模糊反向增重。
        depthAnchorProgress = 1f

        val liveRect = if (fallbackFadeOut) null else resolveLiveReturnRect(expectedEntry)
        val effectiveFallback = (liveRect == null)
        val fullRect = Rect(0f, 0f, rootSize.width, rootSize.height)

        // 优先直接继承拖拽末帧真实绘制在屏幕上的悬窗四边坐标（误差 0px）；
        // 仅当无绘制记录时，回退与场景 1 完全同源的纯数学公式，绝不允许松手瞬间向全屏弹大。
        val drawnRect = lastDrawnRect?.takeIf {
            lastDrawnTransitionId == expectedEntry.transitionId && it.width > 1f && it.height > 1f
        }
        val startRect: Rect = when {
            drawnRect != null -> drawnRect
            pBack > 0.001f -> ContainerMotionTokens.computePredictiveDragRect(
                predictiveProgress = pBack,
                swipeEdge = predictiveEdge,
                touchYDeltaPx = predictiveTouchYDeltaPx,
                rootWidthPx = rootSize.width,
                rootHeightPx = rootSize.height,
                flightBoundsProgress = visualFlight,
                openingAxisProgress = openAxisT,
                dragStartRect = prevInterruptRect ?: liveRect ?: expectedEntry.initialRect,
            )
            liveRect != null -> ContainerMotionTokens.lerpRect(liveRect, fullRect, visualFlight)
            else -> fullRect
        }
        val startCorner = ContainerMotionTokens.computeFlightCornerRadiusDp(
            progress = visualFlight,
            sourceCornerDp = sourceCornerDpFor(expectedEntry),
            screenCornerDp = screenCornerDp,
            predictiveProgress = pBack,
        )

        resetInterruptAnchors()
        fallbackFadeOut = effectiveFallback
        commitStartRect = startRect
        commitStartCornerDp = startCorner
        // 双轴收起从松手瞬间的真实悬窗几何起算，零跳变
        interruptStartRect = startRect
        // 在 flightProgress.snapTo(1f) 真正完成前锁定绘制输出 commitStartRect，
        // 彻底防护展开半途侧滑提交时旧动画 MutatorMutex 单帧挂起导致的轴进度跳变
        isAwaitingCommitSnap = true
        isPredictiveBackActive = false

        activeAnimationJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val profile = activeProfile
                // 提交顺序：先清掉预测拖拽进度并将飞行进度对齐到 1f，再进入收起态驱动收回弹簧
                predictiveProgress.snapTo(0f)
                predictiveTouchYDeltaPx = 0f
                flightProgress.snapTo(1f)
                isClosing = true
                isAwaitingCommitSnap = false
                if (!profile.isContainerTransformEnabled) {
                    flightProgress.animateTo(0f, tween(profile.fadeDurationMs))
                } else {
                    // 保留收敛后的手势实际划动速度驱动收起弹簧（停稳 >80ms 已归零）；
                    // 与 PredictiveBackVelocityTracker.MAX_RELEASE_VELOCITY 单源对齐
                    flightProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = profile.predictiveCommitSpring,
                        initialVelocity = releaseVelocity.coerceIn(-PredictiveBackVelocityTracker.MAX_RELEASE_VELOCITY, 0f),
                    )
                }
            } finally {
                isAwaitingCommitSnap = false
                if (currentEntry === expectedEntry && isClosing) {
                    finishDismiss(expectedEntry)
                }
            }
        }
        // 若 snapTo 因 MutatorMutex 短暂挂起，仍同步进入收起态以锁住 commitStartRect 绘制并阻断二次手势
        isClosing = true
    }

    internal fun resolveLiveReturnRect(entry: ContainerTransformEntry<T>): Rect? {
        val key = entry.anchorKey ?: return null
        // 展开 / 收起 / 预测性拖拽 / 空中接住重开统一实时追随静默滚动增量（纯数值读取，零缩放污染）：
        // 保持目标矩形全程连续，半途打断绝不会出现「冻结起点 -> 实时槽位」的瞬间跳变。
        val session = silentSession
        val raw = entry.initialRawBounds
        if (session != null && raw != null && session.anchorKey == key) {
            return raw.translate(0f, -session.liveDelta)
        }
        val resolved = anchorRegistry.resolveOpenBounds(key, rootSize)
        if (resolved != null) return resolved
        // 收起阶段必须严格依赖注册表裁决（null 走原位微缩淡出兜底），绝不飞向失效旧槽
        return if (isClosing) null else entry.initialRect
    }

    /**
     * 起飞同瞬间并发启动底层平滑滚动（同一 transitionId 只启动一次）：
     * 协程归属 Controller scope，`dismiss()` / 预测性返回不取消；
     * 抢占 / 立即关闭统一先 [flushSilentScroll] 再取消，保证注册表与兄弟锚点不脱节。
     */
    private fun startSilentScroll(entry: ContainerTransformEntry<T>, deltaPx: Float) {
        val tab = entry.ownerTab ?: return
        val key = entry.anchorKey ?: return
        if (!silentRevealLedger.tryClaim(entry.transitionId)) return
        val session = silentScrollTargets.beginSession(tab, key, deltaPx) ?: return
        silentSession = session
        silentTracker.reset()
        val profile = activeProfile
        silentJob = scope.launch {
            try {
                if (profile.isContainerTransformEnabled && profile.silentScrollMs > 0) {
                    session.scrollState.animateScrollTo(
                        value = session.targetValue,
                        animationSpec = tween(
                            durationMillis = profile.silentScrollMs,
                            easing = LinenMotion.EffectsEnterEasing,
                        ),
                    )
                } else {
                    session.scrollState.scrollTo(session.targetValue)
                }
            } finally {
                if (silentSession === session) {
                    syncSilentScroll(session, session.liveDelta)
                    silentSession = null
                    silentTracker.reset()
                }
                releaseSilentGuardDeferred(session)
            }
        }
    }

    /** 把「实时增量 - 已写回注册表的增量」精确平移（同列表兄弟锚点同步），不触碰 entry 的起飞基准 */
    private fun syncSilentScroll(session: SilentScrollSession, liveDeltaPx: Float) {
        val pending = silentTracker.takePendingDelta(liveDeltaPx)
        if (pending == 0f) return
        anchorRegistry.applySilentRevealShift(session.anchorKey, pending)
    }

    /**
     * 抢占另一张卡 / 立即关闭：先 flush 已生效部分增量，再取消平滑滚动。
     * 顺序不可交换——新锚点必须在注册表完成平移之后才采样。
     */
    private fun flushSilentScroll() {
        val session = silentSession ?: return
        syncSilentScroll(session, session.liveDelta)
        silentSession = null
        silentTracker.reset()
        silentJob?.cancel()
        silentJob = null
        releaseSilentGuardDeferred(session)
    }

    /** 守卫按深度计数延迟一帧释放：flush 与协程 finally 双路径只调度一次，避免提前清掉新会话守卫 */
    private fun releaseSilentGuardDeferred(session: SilentScrollSession) {
        if (session.guardReleaseScheduled) return
        session.guardReleaseScheduled = true
        scope.launch {
            withFrameNanos { }
            silentScrollTargets.endSession(session.tab)
        }
    }

    private fun finishDismiss(entry: ContainerTransformEntry<T>) {
        // 仅当仍是同一个 entry 时才清理，避免误清高频连点抢占后的新 entry
        if (currentEntry === entry) {
            anchorRegistry.clearSourceCapture(entry.anchorKey)
            instantFullscreenEntryId = -1L
            anchorExplicitlyInvalidated = false
            isCancellingPredictiveBack = false
            currentEntry = null
            releaseEntryLayer(entry)
            isClosing = false
            fallbackFadeOut = false
            commitStartRect = null
            commitStartCornerDp = null
            isAwaitingCommitSnap = false
            isPredictiveBackActive = false
            interruptStartRect = null
            isOverlayReady = false
            resetDepthAnchor()
            resetPredictiveVelocity()
            resetInterruptAnchors()
            onFinished(this)
        }
    }
}

/**
 * 多 Session 并行容器变换控制器（有序 `sessions` 列表，末尾为最高 Z-order）：
 * - 最多 1 个活跃展开/静止 Session 位于顶部；旧 Session 一旦有新条目起飞立即进入 `isClosing`
 *   留在低 Z-order 继续播完收起尾段，互不阻塞；
 * - 同一 payload + anchorKey 处于收尾时复用原 Session 空中接住反向重开；
 * - 收起 Session 并发上限 3 个，超出淘汰最旧收起 Session 防止极端连点堆积离屏 GPU 图层；
 * - 隐藏 Key 集合、触控拦截判断与背景景深最大值均在控制器层聚合（纯策略委托 [ContainerSessionPolicy]）。
 */
@Stable
class ContainerTransformController<T : Any>(
    private val scope: CoroutineScope,
    private val anchorRegistry: MotionAnchorRegistry,
    private val silentScrollTargets: MotionSilentScrollTargets,
    private val motionSpeedProvider: () -> MotionSpeedPreset,
    private val silentRevealBreatherPx: () -> Float,
    private val graphicsContext: GraphicsContext? = null,
    private val reducedMotionProvider: () -> Boolean = { false },
) {
    internal val sessions = mutableStateListOf<ContainerTransformSession<T>>()
    private var nextSessionId = 0L
    private var hostRootSize: Size = Size.Zero

    var rootSize: Size
        get() = hostRootSize
        set(value) {
            if (hostRootSize != value) {
                hostRootSize = value
                for (i in sessions.indices) {
                    sessions[i].rootSize = value
                }
            }
        }

    internal val activeSession: ContainerTransformSession<T>?
        get() = sessions.lastOrNull()?.takeIf { it.currentEntry != null && !it.isClosing }

    val currentEntry: ContainerTransformEntry<T>?
        get() = sessions.lastOrNull()?.currentEntry

    val activePayload: T?
        get() = currentEntry?.payload

    val isVisible: Boolean
        get() = sessions.isNotEmpty()

    /** 所有在飞 Session 的隐藏源槽 Key 集合（多控制器在根级聚合） */
    val hiddenAnchorKeys: Set<String>
        get() = ContainerSessionPolicy.hiddenAnchorKeys(sessions) { it.hiddenAnchorKey }

    /** 兼容单 Key 读取 */
    val hiddenAnchorKey: String?
        get() = hiddenAnchorKeys.firstOrNull()

    fun sourceAlphaForKey(key: String): Float {
        var alpha = 1f
        for (i in sessions.indices) {
            val candidate = sessions[i].sourceAlphaForKey(key)
            if (candidate < alpha) alpha = candidate
            if (alpha <= 0f) return 0f
        }
        return alpha
    }

    val effectiveDepthProgress: Float
        get() = ContainerSessionPolicy.maxDepthProgress(sessions) { it.effectiveDepthProgress }

    val isPredictiveBackInFlight: Boolean
        get() = sessions.any { it.isPredictiveBackInFlight }

    val isRestingOpaqueFullscreen: Boolean
        get() = sessions.lastOrNull()?.isRestingOpaqueFullscreen == true

    val shouldBlockUnderlyingTouches: Boolean
        get() {
            val top = sessions.lastOrNull()
            return ContainerSessionPolicy.shouldBlockUnderlyingTouches(
                hasSession = top?.currentEntry != null,
                topSessionClosing = top?.isClosing ?: true,
            )
        }

    val canHandlePredictiveBack: Boolean
        get() = activeSession?.canHandlePredictiveBack == true

    private fun createSession(): ContainerTransformSession<T> {
        val session = ContainerTransformSession<T>(
            scope = scope,
            anchorRegistry = anchorRegistry,
            silentScrollTargets = silentScrollTargets,
            motionSpeedProvider = motionSpeedProvider,
            silentRevealBreatherPx = silentRevealBreatherPx,
            graphicsContext = graphicsContext,
            reducedMotionProvider = reducedMotionProvider,
            sessionId = ++nextSessionId,
            onFinished = ::onSessionFinished,
        )
        session.rootSize = hostRootSize
        return session
    }

    private fun onSessionFinished(session: ContainerTransformSession<T>) {
        sessions.remove(session)
    }

    private fun evictSession(session: ContainerTransformSession<T>) {
        sessions.remove(session)
        session.evictImmediate()
    }

    private fun trimClosingSessions() {
        val evictable = ContainerSessionPolicy.closingSessionsToEvict(
            sessions = sessions,
            isClosing = { it.isClosing || it.currentEntry == null },
        )
        evictable.forEach(::evictSession)
    }

    private fun dismissActiveSessions(except: ContainerTransformSession<T>? = null) {
        val snapshot = sessions.toList()
        for (session in snapshot) {
            if (session !== except && session.currentEntry != null && !session.isClosing) {
                session.dismiss()
            }
        }
    }

    fun open(
        payload: T,
        anchorKey: String?,
        fallbackCornerDp: Float = 16f,
        fallbackSurfaceColor: Color = Color.Transparent,
        fallbackAccentColor: Color = Color.Transparent,
        ownerTab: Int? = null,
        scene: ContainerTransformScene = ContainerTransformScene.AUTO,
    ) {
        // 1. 收尾中的同条目：复用原 Session 空中接住反向重开
        val reusable = sessions.lastOrNull { session ->
            val e = session.currentEntry
            e != null && e.payload == payload && e.anchorKey == anchorKey &&
                session.isClosing && !session.fallbackFadeOut
        }
        if (reusable != null) {
            dismissActiveSessions(except = reusable)
            sessions.remove(reusable)
            sessions.add(reusable)
            reusable.reopenFromClosing()
            trimClosingSessions()
            return
        }
        // 2. 同一条目已处于活跃态时不重复堆叠
        val activeSame = sessions.lastOrNull { session ->
            val e = session.currentEntry
            e != null && e.payload == payload && e.anchorKey == anchorKey && !session.isClosing
        }
        if (activeSame != null) return
        // 3. 旧活跃 Session 立即进入收起尾段；新 Session 占最高 Z-order 并行起飞
        val hadOtherSessions = sessions.isNotEmpty()
        dismissActiveSessions()
        val session = createSession()
        sessions.add(session)
        session.open(
            payload = payload,
            anchorKey = anchorKey,
            fallbackCornerDp = fallbackCornerDp,
            fallbackSurfaceColor = fallbackSurfaceColor,
            fallbackAccentColor = fallbackAccentColor,
            ownerTab = ownerTab,
            scene = scene,
            allowLiveAnchorRefresh = !hadOtherSessions,
        )
        trimClosingSessions()
    }

    fun openImmediate(
        payload: T,
        anchorKey: String? = null,
        ownerTab: Int? = null,
    ) {
        sessions.toList().forEach(::evictSession)
        val session = createSession()
        sessions.add(session)
        session.openImmediate(
            payload = payload,
            anchorKey = anchorKey,
            ownerTab = ownerTab,
        )
    }

    fun invalidateAnchor() {
        val target = sessions.lastOrNull { it.currentEntry != null && !it.isClosing }
            ?: sessions.lastOrNull()
        target?.invalidateAnchor()
    }

    fun dismiss() {
        val target = sessions.lastOrNull { it.currentEntry != null && !it.isClosing }
        target?.dismiss()
        trimClosingSessions()
    }

    fun dismissImmediate() {
        val snapshot = sessions.toList()
        sessions.clear()
        snapshot.forEach { it.evictImmediate() }
    }

    internal fun releaseOwnedLayerOnDispose() {
        sessions.toList().forEach { it.releaseOwnedLayerOnDispose() }
    }
}

@Composable
fun <T : Any> rememberContainerTransformController(
    anchorRegistry: MotionAnchorRegistry,
    silentScrollTargets: MotionSilentScrollTargets,
    bindToRegistry: Boolean = true,
): ContainerTransformController<T> {
    val scope = rememberCoroutineScope()
    val effectiveSpeed by rememberUpdatedState(rememberEffectiveMotionSpeed())
    val reducedMotion by rememberUpdatedState(rememberReducedMotion())
    val density = LocalDensity.current
    val graphicsContext = LocalGraphicsContext.current
    val breatherPx = remember(density) {
        with(density) { ContainerMotionTokens.SILENT_REVEAL_BREATHING_DP.dp.toPx() }
    }
    val controller = remember(scope, anchorRegistry, silentScrollTargets, breatherPx, graphicsContext) {
        ContainerTransformController<T>(
            scope = scope,
            anchorRegistry = anchorRegistry,
            silentScrollTargets = silentScrollTargets,
            motionSpeedProvider = { effectiveSpeed },
            silentRevealBreatherPx = { breatherPx },
            graphicsContext = graphicsContext,
            reducedMotionProvider = { reducedMotion },
        )
    }
    DisposableEffect(controller) {
        onDispose {
            controller.releaseOwnedLayerOnDispose()
        }
    }
    if (bindToRegistry) {
        DisposableEffect(anchorRegistry, controller) {
            anchorRegistry.bindHiddenKeysProvider(provider = { controller.hiddenAnchorKeys }, owner = controller)
            anchorRegistry.bindSourceAlphaProvider(provider = { key -> controller.sourceAlphaForKey(key) }, owner = controller)
            anchorRegistry.bindFreezeUpdatesProvider(provider = { controller.isVisible }, owner = controller)
            onDispose {
                anchorRegistry.unbindHiddenKeysProvider(owner = controller)
                anchorRegistry.unbindSourceAlphaProvider(owner = controller)
                anchorRegistry.unbindFreezeUpdatesProvider(owner = controller)
            }
        }
    }
    return controller
}

/**
 * 旗舰级容器变形承载浮层（120Hz 零重组 + FillWidth 等宽微缩裁切 + 2D 预测性返回 + 三档速度联动）：
 * - 目标页始终按全屏宽度只布局一次，每帧位移/等比缩放/圆角裁切/叠化全部在绘制阶段完成；
 * - 飞行容器实体底板在 `progress >= 0.06f` 期间严格保持 `alpha = 1f` 不透明，彻底隔绝底层母页穿透；
 * - 源快照严格等比且最大缩放 `<= 1.0f`，绝不对 7 列窄课表卡片放大拉伸产生巨型字体；
 * - 静止满屏态（`flightProgress >= 0.999f && predictiveProgress <= 0.001f`）完全释放裁切层，零常驻性能损耗。
 */
@Composable
fun <T : Any> ContainerTransformHost(
    controller: ContainerTransformController<T>,
    modifier: Modifier = Modifier,
    predictiveBackEnabled: Boolean = true,
    blockTouches: Boolean = false,
    content: @Composable (payload: T, dismiss: () -> Unit) -> Unit,
) {
    val screenCornerDp = rememberScreenCornerRadiusDp()
    val activeSession = controller.activeSession

    // 实时捕获系统预测性返回手势（只作用于最高 Z-order 的活跃展开/静止 Session）
    PredictiveBackHandler(enabled = predictiveBackEnabled && activeSession?.canHandlePredictiveBack == true) { backEvents ->
        val handledSession = activeSession ?: return@PredictiveBackHandler
        val handledEntry = handledSession.currentEntry ?: return@PredictiveBackHandler
        var startTouchY: Float? = null
        var started = false
        try {
            backEvents.collect { event ->
                val isFirstEvent = !started
                if (isFirstEvent) {
                    started = true
                    startTouchY = event.touchY
                    handledSession.onPredictiveBackStart(handledEntry, event.swipeEdge)
                }
                // 首帧强制 delta=0，绝不让系统绝对 touchY 被当成纵向位移
                val deltaY = if (isFirstEvent) {
                    0f
                } else {
                    event.touchY - (startTouchY ?: event.touchY)
                }
                handledSession.onPredictiveBackProgress(
                    expectedEntry = handledEntry,
                    progress = event.progress,
                    swipeEdge = event.swipeEdge,
                    touchYDeltaPx = deltaY,
                )
            }
            handledSession.onPredictiveBackCommit(handledEntry, screenCornerDp)
        } catch (_: CancellationException) {
            handledSession.onPredictiveBackCancel(handledEntry)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                controller.rootSize = Size(size.width.toFloat(), size.height.toFloat())
            },
    ) {
        val sessions = controller.sessions
        for (i in sessions.indices) {
            val session = sessions[i]
            key(session.sessionId) {
                ContainerTransformSessionLayer(
                    session = session,
                    screenCornerDp = screenCornerDp,
                    blockTouches = blockTouches,
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun <T : Any> ContainerTransformSessionLayer(
    session: ContainerTransformSession<T>,
    screenCornerDp: Float,
    blockTouches: Boolean,
    content: @Composable (payload: T, dismiss: () -> Unit) -> Unit,
) {
    val entry = session.currentEntry ?: return
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val simpleFadeMode = reducedMotion
    val roundRectClipPath = remember { Path() }
    val intersectedClipPath = remember { Path() }
    val clipWindowPath = remember { Path() }
    val flightShadowPath = remember { Path() }
    val rimStrokePath = remember { Path() }
    val stableDismiss = remember(session) { { session.dismiss() } }
    val hostScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val statusBarHeightPx = WindowInsets.statusBars.getTop(density).toFloat()
    val rimStroke = remember(density) { Stroke(width = with(density) { 0.75.dp.toPx() }) }
    val continuousMinRadiusPx = remember(density) {
        with(density) { CONTINUOUS_CORNER_MIN_RADIUS_DP.dp.toPx() }
    }
    val flightProgressInfo = remember(session) {
        ContainerFlightProgress(
            progress = { session.displayFlightProgress() },
            predictiveProgress = { session.predictiveProgress.value },
            isPredictiveCommitClosing = { session.isClosing && session.commitStartRect != null },
            isClosing = { session.isClosing },
        )
    }

            // 仅在浮层挂载期间持有全屏硬件快照层，关闭离开组合树瞬间自动释放 Vulkan/HWUI 显存
            val targetSnapshotLayer = rememberGraphicsLayer()
            var hasTargetSnapshot by remember(entry.transitionId, session.captureResetSeq) {
                mutableStateOf(false)
            }
            val captureScheduled = remember(entry.transitionId, session.captureResetSeq) {
                booleanArrayOf(false)
            }
            // 首帧门控：等飞行容器完成一次布局后再允许隐藏源槽并开始位移
            LaunchedEffect(entry.transitionId) {
                withFrameNanos { }
                session.markOverlayReady()
            }
            val pagePaperColor = colors.paper.copy(alpha = 1f)
            // 源底色在绘制期实时读取：浮层打开期间切换主题/配色后，收起底板立即跟随新主题，
            // 不再沿用打开瞬间的旧主题 surfaceColor 造成落位暗色块残影
            fun resolveStartSurfaceColor(): Color {
                val liveSurface = session.sourceSurfaceColorFor(entry)
                return if (liveSurface.alpha > 0.01f) {
                    liveSurface.copy(alpha = 1f)
                } else {
                    pagePaperColor
                }
            }
            fun resolveIsHighContrastSource(): Boolean {
                val startSurface = resolveStartSurfaceColor()
                return abs(startSurface.luminance() - pagePaperColor.luminance()) >= 0.35f
            }
            val isSceneB = entry.scene == ContainerTransformScene.SCENE_B_COMPACT

            fun resolveTargetContentAlpha(curveP: Float, rawP: Float, hasAnchor: Boolean): Float = when {
                simpleFadeMode -> rawP
                !hasAnchor -> ContainerMotionTokens.computeTargetContentAlpha(
                    rawP,
                    isClosing = session.isClosing,
                    isHighContrast = resolveIsHighContrastSource(),
                )
                isSceneB -> ContainerMotionTokens.computeSceneBTargetAlpha(curveP)
                else -> ContainerMotionTokens.computeFadeThroughTargetAlpha(curveP, session.isClosing)
            }

            fun resolveSourceContentAlpha(curveP: Float, rawP: Float, hasAnchor: Boolean): Float = when {
                simpleFadeMode -> rawP
                !hasAnchor -> ContainerMotionTokens.computeSourceContentAlpha(
                    rawP,
                    isClosing = session.isClosing,
                    isHighContrast = resolveIsHighContrastSource(),
                )
                isSceneB -> ContainerMotionTokens.computeSceneBSourceAlpha(curveP)
                else -> ContainerMotionTokens.computeFadeThroughSourceAlpha(curveP, session.isClosing)
            }
            // 一旦进入收起态且目标页硬件快照已完成至少 1 帧有效提交，切换为外层 0×0 clip 零命中保活 + 快照绘制：
            // 1. 外层 0×0 + clip=true 使 NodeCoordinator.hitTest 瞬间短路，Z=0 母页保持 0ms 高频连点抢占；
            // 2. 内层 content 始终保留全屏 w×h 挂载不被卸载，所有子 RenderNode 100% 存活，杜绝 HWUI 回放变纯白/纯黑空板。
            val useSnapshotLayer = session.isClosing &&
                hasTargetSnapshot &&
                !targetSnapshotLayer.isReleased &&
                targetSnapshotLayer.size.width > 0 &&
                targetSnapshotLayer.size.height > 0
            // 收起首帧即让出底层触摸：即使目标页快照尚未就绪，也先把内容子树布局为 0×0 零命中，
            // 但暂不裁切，继续实时绘制飞行动画直到快照接管。否则收起最初几帧仍由 Z=1 内容吃掉手势，
            // 用户点击返回后立刻滑动会「不跟手」，必须等动画播完才能滚动。
            val zeroHitContent = session.isClosing

            // 绘制辅助函数：在绘制阶段零分配计算当前飞行矩形、圆角与几何进度
            fun computeCurrentRectAndCorner(rootW: Float, rootH: Float): Pair<Rect, CornerRadiiDp> {
                val fullRect = Rect(0f, 0f, rootW, rootH)
                val p = session.displayFlightProgress().coerceIn(0f, 1f)
                val pBack = session.predictiveProgress.value.coerceIn(0f, 1f)

                if (simpleFadeMode) {
                    return fullRect to CornerRadiiDp.all(0f)
                }

                // 预测性提交等待 flightProgress.snapTo(1f) 释放 MutatorMutex 的极短瞬间：
                // 严格锁定返回松手前一帧真实悬窗坐标，误差 0px，绝不因旧 flightProgress 跳变
                val lockedCommitRect = session.commitStartRect
                if (session.isClosing && session.isAwaitingCommitSnap && lockedCommitRect != null) {
                    return lockedCommitRect to CornerRadiiDp.all(
                        session.commitStartCornerDp ?: screenCornerDp,
                    )
                }

                // 场景 1：正在进行 2D 预测性返回拖拽（与提交回退共用同一纯函数，交界帧严格零跳变）
                if (pBack > 0.001f && !session.isClosing) {
                    val flightP = session.currentBoundsProgress(p)
                    val blendT = session.openingAxisProgress(flightP)
                    val dragStart = session.interruptStartRect
                        ?: session.resolveLiveReturnRect(entry)
                        ?: entry.initialRect
                    val rect = ContainerMotionTokens.computePredictiveDragRect(
                        predictiveProgress = pBack,
                        swipeEdge = session.predictiveEdge,
                        touchYDeltaPx = session.predictiveTouchYDeltaPx,
                        rootWidthPx = rootW,
                        rootHeightPx = rootH,
                        flightBoundsProgress = flightP,
                        openingAxisProgress = blendT,
                        dragStartRect = dragStart,
                    )
                    val corner = ContainerMotionTokens.computeFlightCornerRadiusDp(
                        progress = flightP,
                        sourceCornerDp = session.sourceCornerDpFor(entry),
                        screenCornerDp = screenCornerDp,
                        predictiveProgress = pBack,
                        containerHeightPx = rect.height,
                        density = density.density,
                    )
                    return rect to CornerRadiiDp.all(corner)
                }

                // 场景 2：锚点失效或无锚点（如 DeepLink / 课程已删除或改时段）-> 安全微缩淡出
                val targetAnchorRect = if (session.isClosing) {
                    if (session.fallbackFadeOut) null else session.resolveLiveReturnRect(entry)
                } else {
                    session.resolveLiveReturnRect(entry) ?: entry.initialRect
                }

                if (targetAnchorRect == null) {
                    val baseRect = if (session.isClosing && lockedCommitRect != null) lockedCommitRect else fullRect
                    val scale = 0.90f + 0.10f * p
                    val w = baseRect.width * scale
                    val h = baseRect.height * scale
                    val l = baseRect.center.x - w / 2f
                    val t = baseRect.center.y - h / 2f
                    val corner = if (session.isClosing && session.commitStartCornerDp != null) {
                        session.commitStartCornerDp!!
                    } else if (p >= 0.999f) {
                        screenCornerDp
                    } else {
                        ContainerMotionTokens.computeFlightCornerRadiusDp(
                            progress = p,
                            sourceCornerDp = 16f,
                            screenCornerDp = screenCornerDp,
                            containerHeightPx = h,
                            density = density.density,
                        )
                    }
                    return Rect(l, t, l + w, t + h) to CornerRadiiDp.all(corner)
                }

                // 收敛阈值内直接把外框与四角锁定为源卡片静态几何，随后与源卡片同一帧原子交接
                if (session.isClosing && !session.fallbackFadeOut && p <= ContainerMotionTokens.SOURCE_CONVERGENCE_PROGRESS) {
                    return targetAnchorRect to session.sourceCornerRadiiFor(entry)
                }

                // 场景 3：正常容器变形（宽高双轴非对称 + 方向反转/侧滑提交起点零跳变接管）
                val rectProgress = if (lockedCommitRect != null) {
                    p
                } else {
                    session.currentBoundsProgress(p)
                }
                val axisT = when {
                    !session.isClosing -> session.openingAxisProgress(rectProgress)
                    lockedCommitRect != null -> (1f - p).coerceIn(0f, 1f)
                    else -> session.closingAxisProgress(rectProgress)
                }
                val startRect: Rect
                val endRect: Rect
                if (session.isClosing) {
                    startRect = lockedCommitRect ?: session.interruptStartRect ?: fullRect
                    endRect = targetAnchorRect
                } else {
                    startRect = session.interruptStartRect ?: targetAnchorRect
                    endRect = fullRect
                }
                // 独立四边插值：宽度与高度同一进度收放，避免高度滞后形成「等比迷你全屏竖框」；
                // 统一语义 progress=0 贴合源 Rect、progress=1 铺满全屏。
                val rect = if (session.isClosing) {
                    ContainerMotionTokens.computeContainerRect(
                        sourceRect = endRect,
                        fullScreenRect = startRect,
                        progress = 1f - axisT,
                    )
                } else {
                    ContainerMotionTokens.computeContainerRect(
                        sourceRect = startRect,
                        fullScreenRect = endRect,
                        progress = axisT,
                    )
                }
                val cornerTargetRect = if (session.isClosing && lockedCommitRect != null) {
                    lockedCommitRect
                } else {
                    fullRect
                }
                val cornerEndDp = if (session.isClosing && lockedCommitRect != null) {
                    session.commitStartCornerDp ?: screenCornerDp
                } else {
                    screenCornerDp
                }
                val cornerRadii = ContainerMotionTokens.computeContainerCornerRadiiDp(
                    sourceRadii = session.sourceCornerRadiiFor(entry),
                    screenCornerDp = cornerEndDp,
                    progress = session.visualProgress(p, session.isClosing),
                    sourceRect = targetAnchorRect,
                    targetRect = cornerTargetRect,
                    currentRect = rect,
                    density = density.density,
                )
                return rect to cornerRadii
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (blockTouches && !session.isClosing && !useSnapshotLayer) {
                            Modifier.blockUnderlyingTouches { true }
                        } else {
                            Modifier
                        },
                    )
                    .graphicsLayer {
                        // 原子交接：锚点转场期间底板全程 100% 不透明，绝不靠尾段整体 alpha 淡出把空洞漏给母页；
                        // 仅简化淡出（系统移除动画）保留全屏淡入淡出。
                        val p = session.displayFlightProgress().coerceIn(0f, 1f)
                        alpha = if (simpleFadeMode) p else 1f
                    }
                    .drawWithContent {
                        // 首帧门控：容器完成首帧布局前绝不绘制壳体，避免底层真实按钮与尚未就位的
                        // 目标页壳体同帧叠出「白胶囊在上、灰方块在下」；下一帧源槽隐藏与壳体出现严格同帧。
                        if (!session.isOverlayReady) return@drawWithContent
                        val p = session.displayFlightProgress().coerceIn(0f, 1f)
                        val pBack = session.predictiveProgress.value.coerceIn(0f, 1f)
                        val isRestingFullScreen = p >= 0.999f && pBack <= 0.001f && !session.isClosing

                        if (isRestingFullScreen) {
                            // 静止满屏态也记录真实外框，避免普通 dismiss 首帧拿到展开半程旧 Rect
                            session.recordDrawnRect(
                                transitionId = entry.transitionId,
                                rect = Rect(0f, 0f, size.width, size.height),
                            )
                            drawContent()
                            return@drawWithContent
                        }

                        val (curRect, cornerRadiiDp) = computeCurrentRectAndCorner(size.width, size.height)
                        if (curRect.width <= 0.5f || curRect.height <= 0.5f) return@drawWithContent
                        // 记录本帧真实外框：方向反转 / 侧滑提交时作为零跳变插值起点
                        session.recordDrawnRect(entry.transitionId, curRect)

                        val halfMinorPx = minOf(curRect.width, curRect.height) / 2f
                        val topStartPx = cornerRadiiDp.topStartDp.dp.toPx().coerceIn(0f, halfMinorPx)
                        val topEndPx = cornerRadiiDp.topEndDp.dp.toPx().coerceIn(0f, halfMinorPx)
                        val bottomEndPx = cornerRadiiDp.bottomEndDp.dp.toPx().coerceIn(0f, halfMinorPx)
                        val bottomStartPx = cornerRadiiDp.bottomStartDp.dp.toPx().coerceIn(0f, halfMinorPx)
                        val hasAnchor = !session.fallbackFadeOut &&
                            (entry.initialRect != null || session.resolveLiveReturnRect(entry) != null)

                        // 视觉进度统一重映射：返程 [收敛阈值, 1] → [0, 1]，并在等待 snapTo(1f) 帧锁定 1f 消除闪烁
                        val curveP = if (simpleFadeMode) p else session.displayCurveProgress(p)
                        // 分场景双内容 Crossfade：场景 A 不缩放；场景 B 限制最小缩放 + 底色融合
                        val targetContentAlpha = resolveTargetContentAlpha(curveP, p, hasAnchor)
                        val sourceContentAlpha = resolveSourceContentAlpha(curveP, p, hasAnchor)
                        val contentVisible = targetContentAlpha > 0.02f || sourceContentAlpha > 0.02f
                        val isDashedCard = session.isDashedCardFor(entry)
                        val containerSurfaceAlpha = if (simpleFadeMode) {
                            p
                        } else {
                            ContainerMotionTokens.computeContainerSurfaceAlpha(
                                progress = curveP,
                                hasValidAnchor = hasAnchor,
                                contentVisible = contentVisible,
                                isDashedCard = isDashedCard,
                            )
                        }
                        // 原子交接：有效锚点转场（含虚线卡）底板全程 100% 不透明直到同一帧卸载；
                        // 锚点失效兜底仍随 progress 淡出。
                        val surfaceFillAlpha = if (simpleFadeMode) p else if (hasAnchor) 1f else containerSurfaceAlpha

                        // 原地复用同一个 Path：内部 reset 后写入连续圆角，零 Path/数组/对象分配
                        buildContinuousRoundedRectPath(
                            outPath = roundRectClipPath,
                            width = curRect.width,
                            height = curRect.height,
                            topLeftRadius = topStartPx,
                            topRightRadius = topEndPx,
                            bottomRightRadius = bottomEndPx,
                            bottomLeftRadius = bottomStartPx,
                            left = curRect.left,
                            top = curRect.top,
                            minSmoothRadiusPx = continuousMinRadiusPx,
                        )
                        // 低进度垂直视觉防穿模掩膜（与滚动安全区解耦）：
                        // 仅在真正越界时才切换至 intersectedClipPath，95% 帧保持纯圆角 Path 命中硬件 RRect 快路径
                        var activeClipPath = roundRectClipPath
                        var hasVerticalMask = false
                        val clipProgress = if (simpleFadeMode) {
                            1f
                        } else {
                            ContainerMotionTokens.computeOverlayVerticalClipProgress(curveP, session.isClosing)
                        }
                        val overlayMask = session.overlayMaskBoundsFor(entry)
                        if (clipProgress < 0.999f && overlayMask != null && !session.fallbackFadeOut) {
                            val reveal = 1f - clipProgress
                            val clipTop = overlayMask.top * reveal
                            val clipBottom = size.height + (overlayMask.bottom - size.height) * reveal
                            // 容器完全落在视觉安全区内时零裁切开销（绝大多数已落位卡片走此分支）
                            if (curRect.top < clipTop - 0.5f || curRect.bottom > clipBottom + 0.5f) {
                                clipWindowPath.rewind()
                                clipWindowPath.addRect(Rect(0f, clipTop, size.width, clipBottom))
                                intersectedClipPath.rewind()
                                intersectedClipPath.op(roundRectClipPath, clipWindowPath, PathOperation.Intersect)
                                activeClipPath = intersectedClipPath
                                hasVerticalMask = true
                            }
                        }

                        // 浅色模式极轻单层环境影（峰值 0.025f）；预测性返回悬窗期关闭投影，
                        // 由背景景深微缩 + 模糊承担层级分离，避免窗口边缘出现多层投影重影
                        val lightRimFactor = if (!colors.isDark && !simpleFadeMode && pBack <= 0.001f) {
                            ContainerMotionTokens.computeFlightRimStrength(curveP, 0f) * surfaceFillAlpha
                        } else {
                            0f
                        }
                        val lightShadowFactor = lightRimFactor *
                            ContainerMotionTokens.computeLandingShadowFade(curveP)
                        if (lightShadowFactor > 0.002f) {
                            if (hasVerticalMask) {
                                clipPath(clipWindowPath) {
                                    drawFlightShadows(
                                        path = flightShadowPath,
                                        left = curRect.left,
                                        top = curRect.top,
                                        right = curRect.right,
                                        bottom = curRect.bottom,
                                        topLeftPx = topStartPx,
                                        topRightPx = topEndPx,
                                        bottomRightPx = bottomEndPx,
                                        bottomLeftPx = bottomStartPx,
                                        lightShadowFactor = lightShadowFactor,
                                        minSmoothRadiusPx = continuousMinRadiusPx,
                                    )
                                }
                            } else {
                                drawFlightShadows(
                                    path = flightShadowPath,
                                    left = curRect.left,
                                    top = curRect.top,
                                    right = curRect.right,
                                    bottom = curRect.bottom,
                                    topLeftPx = topStartPx,
                                    topRightPx = topEndPx,
                                    bottomRightPx = bottomEndPx,
                                    bottomLeftPx = bottomStartPx,
                                    lightShadowFactor = lightShadowFactor,
                                    minSmoothRadiusPx = continuousMinRadiusPx,
                                )
                            }
                        }

                        clipPath(activeClipPath) {
                            // 1. 实体不透明容器底板：源卡片真实底色 -> 目标页纸色（颜色自带 alpha 一律剥除）
                            val startSurface = resolveStartSurfaceColor()
                            val isHighContrastSource =
                                abs(startSurface.luminance() - pagePaperColor.luminance()) >= 0.35f
                            val surfaceBlend = when {
                                !hasAnchor || simpleFadeMode -> 1f
                                isSceneB -> ContainerMotionTokens.computeSceneBBackgroundBlend(curveP)
                                else -> ContainerMotionTokens.computeSurfaceColorBlendProgress(
                                    progress = curveP,
                                    isClosing = session.isClosing,
                                    isHighContrast = isHighContrastSource,
                                )
                            }
                            val blendedBg = lerp(startSurface, pagePaperColor, surfaceBlend)
                            drawRect(
                                color = blendedBg.copy(alpha = surfaceFillAlpha),
                                topLeft = curRect.topLeft,
                                size = curRect.size,
                            )

                            // 2. 目标页面内容：快照未就绪或非收起态绘制实时子树；收起态绘制有效硬件快照（内层子树保活不销毁）
                            if (!useSnapshotLayer) {
                                this@drawWithContent.drawContent()
                            } else {
                                val tgtAlpha = if (simpleFadeMode || !hasAnchor) {
                                    p
                                } else {
                                    targetContentAlpha * containerSurfaceAlpha
                                }
                                if (tgtAlpha > 0.004f) {
                                    val contentScale = if (hasAnchor && isSceneB) {
                                        ContainerMotionTokens.computeSceneBTargetScale(curveP)
                                    } else {
                                        1f
                                    }
                                    val topInsetCompPx = if (!simpleFadeMode && hasAnchor) {
                                        ContainerMotionTokens.computeTargetTopInsetCompensationPx(
                                            containerTopPx = curRect.top,
                                            statusBarHeightPx = statusBarHeightPx * contentScale,
                                            progress = curveP,
                                        )
                                    } else {
                                        0f
                                    }
                                    targetSnapshotLayer.alpha = tgtAlpha
                                    withTransform({
                                        translate(curRect.left, curRect.top + topInsetCompPx)
                                        scale(contentScale, contentScale, pivot = Offset.Zero)
                                    }) {
                                        drawLayer(targetSnapshotLayer)
                                    }
                                }
                            }

                            // 2.5 全宽卡片去程底边羽化：容器高度不足目标高度 88% 时在底边叠加纸色竖向渐变，
                            // 让被圆角底边裁到的详情文字柔和溶解；窄周课表卡（等比缩小）不启用。
                            if (!simpleFadeMode && hasAnchor && !session.isClosing && targetContentAlpha > 0.004f) {
                                val anchorRect = entry.initialRect ?: session.resolveLiveReturnRect(entry)
                                val isWideSource = anchorRect != null && anchorRect.width > size.width * 0.45f
                                if (isWideSource) {
                                    val featherAlpha = ContainerMotionTokens.computeBottomEdgeFeatherAlpha(
                                        containerHeightPx = curRect.height,
                                        targetHeightPx = size.height,
                                    )
                                    if (featherAlpha > 0.004f) {
                                        val maskHeight = minOf(
                                            32.dp.toPx(),
                                            (curRect.height * 0.45f).coerceAtLeast(0f),
                                        )
                                        if (maskHeight > 0.5f) {
                                            val maskTop = curRect.bottom - maskHeight
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(
                                                        pagePaperColor.copy(alpha = 0f),
                                                        pagePaperColor,
                                                    ),
                                                    startY = maskTop,
                                                    endY = curRect.bottom,
                                                ),
                                                topLeft = Offset(curRect.left, maskTop),
                                                size = Size(curRect.width, maskHeight),
                                                alpha = featherAlpha,
                                            )
                                        }
                                    }
                                }
                            }

                            // 3. 源卡片硬件快照交接层：
                            //    - 统一由外层容器负责底板插值与圆角裁切，内部源卡片不再叠第二层圆角边框/屏幕外留白；
                            //    - 源内容仅在几何尺寸接近源卡（最后 35% 且长宽余量 <= 2%~18% 门控）时淡入；
                            //    - 常规卡片统一左上锚定，杜绝短周课表卡因垂直居中在尾段「低几 dp」跳变；
                            //    - 窄卡源快照缩放上限严格 <= 1.0f，避免放大成巨型字体或色条拉伸。
                            if (!simpleFadeMode && hasAnchor && pBack <= 0.001f) {
                                val layer = session.capturedLayerFor(entry)
                                if (layer != null && !layer.isReleased) {
                                    val srcW = layer.size.width.toFloat()
                                    val srcH = layer.size.height.toFloat()
                                    if (srcW > 1f && srcH > 1f) {
                                        // 源内容严格按空间进度 p 纯函数淡出/重现（场景 A/B 均不做几何门控与整体缩放）
                                        val srcAlpha = sourceContentAlpha * containerSurfaceAlpha
                                        if (srcAlpha > 0.004f) {
                                            val sourceRadii = session.sourceCornerRadiiFor(entry)
                                            val minSourceCornerDp = minOf(
                                                sourceRadii.topStartDp,
                                                sourceRadii.topEndDp,
                                                sourceRadii.bottomEndDp,
                                                sourceRadii.bottomStartDp,
                                            )
                                            val isPillOrCircle = ContainerMotionTokens.isPillOrCircleSource(
                                                sourceCornerDp = minSourceCornerDp,
                                                sourceWidthPx = srcW,
                                                sourceHeightPx = srcH,
                                                density = density.density,
                                            )
                                            val centerSnapshot = isSceneB && isPillOrCircle
                                            val drawOffsetX = if (centerSnapshot) {
                                                (curRect.width - srcW) / 2f
                                            } else {
                                                0f
                                            }
                                            val drawOffsetY = if (centerSnapshot) {
                                                (curRect.height - srcH) / 2f
                                            } else {
                                                0f
                                            }
                                            layer.alpha = srcAlpha
                                            withTransform({
                                                translate(
                                                    curRect.left + drawOffsetX,
                                                    curRect.top + drawOffsetY,
                                                )
                                            }) {
                                                drawLayer(layer)
                                            }
                                        }
                                    }
                                }

                                // 4. 不再叠加整卡主题色 wash：
                                // computeSourceAccentAlpha 在落位 p→0 时为 1，会把彩色周课表卡整体压深约 16%，
                                // 直至 finishDismiss 才突然恢复原色；底板与快照已由容器统一着色，无需二次叠色。
                            }

                            // 5. 深色模式单条冰白内高光；浅色模式完全去描边，仅保留弥散环境阴影
                            if (colors.isDark && !simpleFadeMode) {
                                val darkRimBump = sin(curveP * PI.toFloat())
                                    .coerceAtLeast(0f)
                                    .let { it * it } * 0.11f
                                val rimAlpha = maxOf(
                                    ContainerMotionTokens.computeFlightRimAlpha(curveP, pBack) * surfaceFillAlpha,
                                    darkRimBump,
                                )
                                if (rimAlpha > 0.002f) {
                                    val strokePx = rimStroke.width
                                    val inset = strokePx / 2f
                                    val insetRect = Rect(
                                        curRect.left + inset,
                                        curRect.top + inset,
                                        (curRect.right - inset).coerceAtLeast(curRect.left + inset),
                                        (curRect.bottom - inset).coerceAtLeast(curRect.top + inset),
                                    )
                                    buildContinuousRoundedRectPath(
                                        outPath = rimStrokePath,
                                        width = insetRect.width,
                                        height = insetRect.height,
                                        topLeftRadius = (topStartPx - inset).coerceAtLeast(0f),
                                        topRightRadius = (topEndPx - inset).coerceAtLeast(0f),
                                        bottomRightRadius = (bottomEndPx - inset).coerceAtLeast(0f),
                                        bottomLeftRadius = (bottomStartPx - inset).coerceAtLeast(0f),
                                        left = insetRect.left,
                                        top = insetRect.top,
                                        minSmoothRadiusPx = continuousMinRadiusPx,
                                    )
                                    drawPath(
                                        path = rimStrokePath,
                                        color = Color.White.copy(alpha = rimAlpha),
                                        style = rimStroke,
                                    )
                                }
                            }
                        }
                    },
            ) {
                // 外层零命中保活包装：一旦进入收起即切为 layout(0, 0) 屏蔽触摸命中；快照就绪前不裁切，
                // 继续实时绘制飞行动画，避免首帧空白。内层始终保持全屏 w×h 挂载，保证 RenderNode 存活不丢像素。
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            // 显式赋值，关闭被打断切回非快照态时不会残留 clip
                            clip = useSnapshotLayer
                        }
                        .layout { measurable, constraints ->
                            // 不预先 fillMaxSize：让外层收到 loose 约束，layout(0,0) 不会再被 coerce 回 W×H，
                            // 从根源消除 apparentToRealOffset = (+W/2, +H/2) 的首帧瞬移。
                            val fullConstraints =
                                if (constraints.hasBoundedWidth && constraints.hasBoundedHeight) {
                                    Constraints.fixed(constraints.maxWidth, constraints.maxHeight)
                                } else {
                                    constraints
                                }
                            val placeable = measurable.measure(fullConstraints)
                            if (zeroHitContent) {
                                layout(0, 0) { placeable.place(0, 0) }
                            } else {
                                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                            }
                        },
                ) {
                    // 内层全屏内容容器：targetSnapshotLayer.record 严格挂在此层（外层 0×0 裁切内部），
                    // 确保录制与回放始终拥有完整全屏坐标系与存活的子 RenderNode。
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                // 恒定 top-start 原点与 ModulateAlpha：静止/飞行/快照切换绝不改变图层结构，
                                // 否则退出 resting 首帧会因 Center -> TopStart 或 Auto <-> ModulateAlpha 产生半屏偏移。
                                transformOrigin = TransformOrigin(0f, 0f)
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                val p = session.displayFlightProgress().coerceIn(0f, 1f)
                                val pBack = session.predictiveProgress.value.coerceIn(0f, 1f)
                                val isResting = p >= 0.999f && pBack <= 0.001f && !session.isClosing

                                if (isResting || useSnapshotLayer) {
                                    translationX = 0f
                                    translationY = 0f
                                    scaleX = 1f
                                    scaleY = 1f
                                    alpha = 1f
                                    return@graphicsLayer
                                }

                                if (simpleFadeMode) {
                                    translationX = 0f
                                    translationY = 0f
                                    scaleX = 1f
                                    scaleY = 1f
                                    alpha = p
                                    return@graphicsLayer
                                }

                                val (curRect, _) = computeCurrentRectAndCorner(size.width, size.height)
                                val hasAnchor = !session.fallbackFadeOut &&
                                    (entry.initialRect != null || session.resolveLiveReturnRect(entry) != null)
                                val curveP = if (simpleFadeMode) p else session.displayCurveProgress(p)
                                val contentScale = if (hasAnchor && isSceneB) {
                                    ContainerMotionTokens.computeSceneBTargetScale(curveP)
                                } else {
                                    1f
                                }
                                val topInsetCompPx = if (hasAnchor) {
                                    ContainerMotionTokens.computeTargetTopInsetCompensationPx(
                                        containerTopPx = curRect.top,
                                        statusBarHeightPx = statusBarHeightPx * contentScale,
                                        progress = curveP,
                                    )
                                } else {
                                    0f
                                }

                                // 场景 A 保持 1:1 顶部左上锚定仅裁切；场景 B 限制最小缩放 lerp(0.84,1,p)
                                translationX = curRect.left
                                translationY = curRect.top + topInsetCompPx
                                scaleX = contentScale
                                scaleY = contentScale
                                alpha = if (hasAnchor) {
                                    if (pBack > 0.001f && !session.isClosing) {
                                        val baseAlpha = resolveTargetContentAlpha(curveP, p, hasAnchor = true)
                                        // Smoothly lift content alpha during mid-open predictive back drag so no blank window appears.
                                        maxOf(baseAlpha, (pBack * 6f).coerceIn(0f, 1f))
                                    } else {
                                        resolveTargetContentAlpha(curveP, p, hasAnchor = true)
                                    }
                                } else {
                                    p
                                }
                            }
                            .drawWithContent {
                                // 展开与静止全屏滚动期间零离屏重录，仅在进入收起或预测性返回首帧按需抓取 1 次硬件快照；
                                // 录制后等待至少 1 帧提交再开启 useSnapshotLayer，严禁出现任何 1 帧纯色空板。
                                val shouldCapture = (session.isClosing || session.isPredictiveBackActive) &&
                                    !session.isCancellingPredictiveBack &&
                                    !captureScheduled[0]
                                if (shouldCapture && !targetSnapshotLayer.isReleased) {
                                    targetSnapshotLayer.alpha = 1f
                                    targetSnapshotLayer.record {
                                        this@drawWithContent.drawContent()
                                    }
                                    drawLayer(targetSnapshotLayer)
                                    captureScheduled[0] = true
                                    hostScope.launch {
                                        withFrameNanos { }
                                        if (!targetSnapshotLayer.isReleased &&
                                            targetSnapshotLayer.size.width > 0 &&
                                            targetSnapshotLayer.size.height > 0
                                        ) {
                                            hasTargetSnapshot = true
                                        }
                                    }
                                } else {
                                    drawContent()
                                }
                            },
                    ) {
                        // 按 transitionId 重建内容子树：高频抢占切换不同条目时若复用同一内容组合槽，
                        // 详情页的垂直滚动层 / 底部操作栏等子 GraphicsLayer 可能残留上次收起态的零命中渲染状态，
                        // 导致完全落位后仅顶栏可见、正文与操作区空白；同条目反向接住 transitionId 不变，状态保持连续。
                        key(entry.transitionId) {
                            CompositionLocalProvider(
                                LocalContainerHandlesBack provides true,
                                LocalContainerFlightProgress provides if (simpleFadeMode) null else flightProgressInfo,
                            ) {
                                content(entry.payload, stableDismiss)
                            }
                        }
                    }
                }
            }
}

/**
 * 浅色飞行容器单层极轻环境影：一次连续圆角路径填充，彻底消除多层同心投影在窗口边缘产生的重影。
 * 峰值透明度不超过 0.025f，层级主要由背景景深微缩与模糊承担。
 */
private fun DrawScope.drawFlightShadows(
    path: Path,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    topLeftPx: Float,
    topRightPx: Float,
    bottomRightPx: Float,
    bottomLeftPx: Float,
    lightShadowFactor: Float,
    minSmoothRadiusPx: Float,
) {
    val spread = 10.dp.toPx()
    val yOffset = 4.dp.toPx()
    drawPerCornerContinuousPath(
        path = path,
        left = left - spread,
        top = top - spread * 0.35f + yOffset,
        right = right + spread,
        bottom = bottom + spread * 0.75f + yOffset,
        topLeftPx = topLeftPx + spread,
        topRightPx = topRightPx + spread,
        bottomRightPx = bottomRightPx + spread,
        bottomLeftPx = bottomLeftPx + spread,
        color = Color.Black.copy(alpha = 0.025f * lightShadowFactor),
        minSmoothRadiusPx = minSmoothRadiusPx,
    )
}

/**
 * 绘制分角连续圆角矩形路径（阴影层复用同一 Path，内部 reset 后原地写入，逐帧零 Path/Rect 分配）。
 * 各角半径按当前短边一半安全钳制，防止膨胀阴影圆角超过半边长产生退化几何。
 */
private fun DrawScope.drawPerCornerContinuousPath(
    path: Path,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    topLeftPx: Float,
    topRightPx: Float,
    bottomRightPx: Float,
    bottomLeftPx: Float,
    color: Color,
    minSmoothRadiusPx: Float,
) {
    val width = right - left
    val height = bottom - top
    if (width <= 0f || height <= 0f) return
    buildContinuousRoundedRectPath(
        outPath = path,
        width = width,
        height = height,
        topLeftRadius = topLeftPx,
        topRightRadius = topRightPx,
        bottomRightRadius = bottomRightPx,
        bottomLeftRadius = bottomLeftPx,
        left = left,
        top = top,
        minSmoothRadiusPx = minSmoothRadiusPx,
    )
    drawPath(path = path, color = color)
}
