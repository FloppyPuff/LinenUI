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


/**
 * 旗舰级容器变形承载浮层（120Hz 零重组 + FillWidth 等宽微缩裁切 + 2D 预测性返回 + 三档速度联动）：
 * - 目标页始终按全屏宽度只布局一次，每帧位移/等比缩放/圆角裁切/叠化全部在绘制阶段完成；
 * - 飞行容器实体底板在 `progress >= 0.06f` 期间严格保持 `alpha = 1f` 不透明，彻底隔绝底层母页穿透；
 * - 源快照严格等比且最大缩放 `<= 1.0f`，绝不对紧凑窄卡片放大拉伸产生巨型字体；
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
            if (!started) {
                handledSession.dismiss()
            } else {
                handledSession.onPredictiveBackCommit(handledEntry, screenCornerDp)
            }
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
