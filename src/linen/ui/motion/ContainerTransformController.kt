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
    val breatherPx by rememberUpdatedState(
        with(density) { ContainerMotionTokens.SILENT_REVEAL_BREATHING_DP.dp.toPx() },
    )
    val controller = remember(scope, anchorRegistry, silentScrollTargets, graphicsContext) {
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

