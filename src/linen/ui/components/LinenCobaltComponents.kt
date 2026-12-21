package linen.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import linen.ui.motion.LocalMotionAnchorRegistry
import linen.ui.motion.rememberEffectiveMotionSpeed
import kotlinx.coroutines.Job
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.MotionSpeedPreset
import linen.ui.theme.LinenMotion
import linen.ui.theme.ContinuousRoundedCornerShape
import linen.ui.theme.DisplayFontFamily
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltSpacing
import linen.ui.theme.LinenCobaltStroke
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import linen.ui.components.LinenLineIcons

private val COLLAPSED_BAR_HEIGHT = 44.dp
private val TOP_BAR_BACKDROP_HEIGHT = 48.dp
private val HEADER_COLLAPSE_DISTANCE = 44.dp
// 停在顶栏折叠距离的这两个比例之间时，滚动结束后自动吸附到 0 或折叠位
private const val HEADER_SNAP_LOWER_FRACTION = 0.05f
private const val HEADER_SNAP_UPPER_FRACTION = 0.95f
// 触底判定范围：滚动位置进入「最大值 - 该距离」即视为到达底部
private val BOTTOM_ARRIVAL_ZONE = 8.dp

/**
 * 页面被滚动（拖拽或惯性）撞到顶部/底部的那一刻各给一次轻触感。
 *
 * 两端共用同一个嵌套滚动连接，避免出现「只有到顶有反馈」这类半截实现。
 * 只认「滚动消费把位置带进边界范围」的那一帧，所以以下情况保持静默：
 * - 页面起始就在顶部/底部、手指继续下拉/上推；
 * - 内容高度变化（折叠展开行、切换 2×1 ↔ 2×2）把位置夹到边界 —— 不经过滚动消费，不会有回调；
 * - 内容不足一屏（maxValue = 0）—— 没有可滚动的边界可言。
 *
 * 顶部范围取吸附下界，与 [LinenCollapsingTopBar] 的回弹衔接：停在范围之上的由吸附动画
 * 落回顶部时给触感，两段之间不留空档。
 *
 * 必须写在 verticalScroll 之前，作为滚动容器的嵌套滚动父节点才能收到回调。
 */
@Composable
fun Modifier.linenEdgeArrivalHaptics(scrollState: ScrollState): Modifier {
    val haptics = LocalLinenHaptics.current
    val density = LocalDensity.current
    val topZonePx = with(density) {
        (HEADER_COLLAPSE_DISTANCE * HEADER_SNAP_LOWER_FRACTION).toPx()
    }
    val bottomZonePx = with(density) { BOTTOM_ARRIVAL_ZONE.toPx() }

    val connection = remember(scrollState, haptics, topZonePx, bottomZonePx) {
        object : NestedScrollConnection {
            // 本轮嵌套滚动开始前的位置，用来判断这一帧是否恰好跨进边界
            private var valueBeforeScroll = 0

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                valueBeforeScroll = scrollState.value
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val current = scrollState.value

                // 到顶：向下数值方向跨过顶部范围（手指下滑）
                if (valueBeforeScroll >= topZonePx && current < topZonePx) {
                    haptics.tick()
                    return Offset.Zero
                }

                // 到底：滚动位置向上跨过「最大值 - 触底范围」。
                // 要求 maxValue 明显大于两端判定范围，避免极短内容里底部条件长期成立而误触
                val maxValue = scrollState.maxValue
                val bottomZoneStart = maxValue - bottomZonePx
                if (maxValue > 2 * bottomZonePx && bottomZoneStart > topZonePx &&
                    valueBeforeScroll < bottomZoneStart && current >= bottomZoneStart
                ) {
                    haptics.tick()
                }
                return Offset.Zero
            }
        }
    }
    return this.nestedScroll(connection)
}

@Composable
fun LinenCollapsingTopBar(
    title: String,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    suppressTitle: Boolean = false,
    actions: (@Composable RowScope.() -> Unit)? = null,
    onBoundsChanged: ((Rect) -> Unit)? = null,
    onCoordinatesChanged: ((LayoutCoordinates) -> Unit)? = null,
) {
    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val reducedMotion = rememberReducedMotion()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = reducedMotion
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val currentOnBoundsChanged by rememberUpdatedState(onBoundsChanged)
    val currentOnCoordinatesChanged by rememberUpdatedState(onCoordinatesChanged)
    val titleToastAlphaState = animateFloatAsState(
        targetValue = if (suppressTitle) 0f else 1f,
        animationSpec = if (reducedMotion) {
            snap()
        } else if (suppressTitle) {
            LinenMotion.Effects.exitSpec(
                preset = effectiveSpeed,
                spatial = LinenMotion.Spatial.Compact,
                ratio = 0.36f,
            )
        } else {
            LinenMotion.Effects.enterSpec(
                preset = effectiveSpeed,
                spatial = LinenMotion.Spatial.Compact,
                ratio = 0.42f,
                delayMillis = 55,
            )
        },
        label = "topBarTitleToastAlpha",
    )
    val titleToastScaleState = animateFloatAsState(
        targetValue = if (suppressTitle && !motionOff) 0.96f else 1f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            LinenMotion.spatialSpec(LinenMotion.Spatial.Compact, effectiveSpeed)
        },
        label = "topBarTitleToastScale",
    )
    val titleToastOffsetPxState = animateFloatAsState(
        targetValue = if (suppressTitle && !motionOff) with(density) { (-4).dp.toPx() } else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            LinenMotion.pixelSpec(LinenMotion.Spatial.Compact, effectiveSpeed)
        },
        label = "topBarTitleToastOffsetY",
    )
    val topBarSurfaceColor = colors.paper
    val collapsePx = with(density) { HEADER_COLLAPSE_DISTANCE.toPx() }
    val expandedTopPx = with(density) { 16.dp.toPx() }
    val collapsedTopPx = with(density) { 10.dp.toPx() }
    val subtitleExpandedTopPx = with(density) { 54.dp.toPx() }
    val subtitleFadeLiftPx = with(density) { 16.dp.toPx() }
    val featherTailDp = 24.dp

    LaunchedEffect(scrollState, collapsePx, motionOff, effectiveSpeed, haptics) {
        snapshotFlow { scrollState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { inProgress ->
                if (!inProgress && !motionOff && scrollState.maxValue >= collapsePx) {
                    val fraction = scrollState.value / collapsePx
                    if (fraction in HEADER_SNAP_LOWER_FRACTION..HEADER_SNAP_UPPER_FRACTION) {
                        val target = if (fraction >= 0.5f) collapsePx.roundToInt() else 0
                        try {
                            scrollState.animateScrollTo(
                                value = target,
                                animationSpec = LinenMotion.spatialSpec(
                                    token = LinenMotion.Spatial.Compact,
                                    preset = effectiveSpeed,
                                ),
                            )
                        } catch (e: CancellationException) {
                            // 用户触摸打断吸附时，mutate 以 CancellationException 子类结束
                            // （本版本的 MutationInterruptedException 是 internal，不能直接引用）。
                            // ensureActive 区分两种情况：真实协程取消 → 重新抛出让 LaunchedEffect
                            // 正常终止；仅被打断 → 吞掉并继续监听，下一次手势仍可吸附。
                            currentCoroutineContext().ensureActive()
                            return@collect
                        }
                        // 回弹落回顶部才算「滑到顶」；吸到折叠位不给触感
                        if (target == 0) {
                            haptics.tick()
                        }
                    }
                }
            }
    }

    val compactReached by remember(scrollState, collapsePx) {
        derivedStateOf { scrollState.value >= collapsePx }
    }
    val reducedCompactAlphaState = animateFloatAsState(
        targetValue = if (compactReached) 1f else 0f,
        animationSpec = tween(durationMillis = LinenMotion.REDUCED_MOTION_FADE_MS),
        label = "reducedHeaderAlpha",
    )
    val showBackdrop by remember(scrollState, collapsePx, reducedMotion) {
        derivedStateOf {
            if (reducedMotion) {
                compactReached || reducedCompactAlphaState.value > 0.01f
            } else {
                scrollState.value > collapsePx * 0.14f
            }
        }
    }
    val canTapToTop by remember(scrollState, collapsePx, reducedMotion) {
        derivedStateOf {
            if (reducedMotion) {
                scrollState.value >= collapsePx
            } else {
                scrollState.value >= collapsePx * 0.45f
            }
        }
    }
    val onBarClick: () -> Unit = remember(haptics, scope, motionOff, effectiveSpeed, scrollState) {
        {
            haptics.tick()
            scope.launch {
                if (motionOff) {
                    scrollState.scrollTo(0)
                } else {
                    scrollState.animateScrollTo(
                        value = 0,
                        animationSpec = LinenMotion.spatialSpec(
                            token = LinenMotion.Spatial.Surface,
                            preset = effectiveSpeed,
                        ),
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                // 只读上报坐标引用与 bounds；是否写入视口由调用方按静止态冻结门控决定
                if (coords.isAttached) {
                    currentOnCoordinatesChanged?.invoke(coords)
                    currentOnBoundsChanged?.invoke(coords.boundsInRoot())
                }
            },
    ) {
        if (showBackdrop) {
            val glassBackdrop = LocalGlassBackdrop.current
            val backdropAlphaProvider = {
                if (reducedMotion) {
                    reducedCompactAlphaState.value
                } else {
                    val p = (scrollState.value / collapsePx).coerceIn(0f, 1f)
                    ((p - 0.08f) / 0.92f).coerceIn(0f, 1f)
                }
            }
            // ColorOS 16 同款无边界渐进式模糊顶栏：含状态栏无缝延展并向下自然羽化 24dp，彻底移除底部硬线，羽化尾段不拦截触摸
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .linenProgressiveGlassEdge(
                        edge = ProgressiveGlassEdge.TOP,
                        backdrop = glassBackdrop,
                        tintColor = topBarSurfaceColor,
                        activeAlphaProvider = backdropAlphaProvider,
                    )
                    .statusBarsPadding()
                    .height(TOP_BAR_BACKDROP_HEIGHT + featherTailDp),
            )
            if (canTapToTop) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(TOP_BAR_BACKDROP_HEIGHT)
                        .semantics { contentDescription = "回到顶部" }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onBarClick,
                        ),
                )
            }
        }

        val expandedContentMinHeight = if (subtitle != null) 78.dp else 60.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .defaultMinSize(minHeight = expandedContentMinHeight),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = LinenCobaltSpacing.margin),
            ) {
                if (reducedMotion) {
                    if (!compactReached) {
                        Column(
                            modifier = Modifier.graphicsLayer {
                                translationY = expandedTopPx - scrollState.value.toFloat()
                                alpha = titleToastAlphaState.value
                            },
                        ) {
                            Text(
                                text = title,
                                color = colors.ink,
                                style = LinenCobaltTypography.largeTitle,
                                maxLines = 1,
                            )
                            if (subtitle != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = subtitle,
                                    color = colors.secondary,
                                    style = LinenCobaltTypography.rowSub,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (showBackdrop) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(COLLAPSED_BAR_HEIGHT)
                                .graphicsLayer {
                                    alpha = reducedCompactAlphaState.value * titleToastAlphaState.value
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = title,
                                color = colors.ink,
                                style = LinenCobaltTypography.largeTitle.copy(
                                    fontSize = 20.sp,
                                    lineHeight = 24.sp,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    Text(
                        text = title,
                        color = colors.ink,
                        style = LinenCobaltTypography.largeTitle,
                        maxLines = 1,
                        modifier = Modifier
                            .semantics { heading() }
                            .graphicsLayer {
                            val p = (scrollState.value / collapsePx).coerceIn(0f, 1f)
                            val titleScale = lerp(1f, 20f / 29f, p)
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = titleScale * titleToastScaleState.value
                            scaleY = titleScale * titleToastScaleState.value
                            translationY = lerp(expandedTopPx, collapsedTopPx, p) + titleToastOffsetPxState.value
                            alpha = titleToastAlphaState.value
                        },
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            color = colors.secondary,
                            style = LinenCobaltTypography.rowSub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer {
                                val p = (scrollState.value / collapsePx).coerceIn(0f, 1f)
                                val subAlpha = (1f - p / 0.42f).coerceIn(0f, 1f)
                                translationY = subtitleExpandedTopPx - p * subtitleFadeLiftPx
                                alpha = subAlpha * titleToastAlphaState.value
                            },
                        )
                    }
                }
                if (actions != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .height(COLLAPSED_BAR_HEIGHT),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }
            }
        }
    }
}

/**
 * 统一二级页吸顶顶栏滚动分割线判断：滚动超过 [thresholdDp]（默认 6dp）时返回 true。
 * 内部通过 `derivedStateOf` 收口，避免滚动逐像素触发重组。
 */
@Composable
fun rememberShowTopDivider(
    scrollState: ScrollState,
    thresholdDp: Dp = 6.dp,
): Boolean {
    val thresholdPx = with(LocalDensity.current) { thresholdDp.toPx() }
    val show by remember(scrollState, thresholdPx) {
        derivedStateOf { scrollState.value > thresholdPx }
    }
    return show
}

/**
 * 统一二级页顶栏：返回/自定义导航图标 + 标题/副标题 + 右侧操作区；
 * - 背景采用 ColorOS 16 同款无边界渐进式模糊（向下溢出 22dp 羽化尾段，零横线、零布局高度偏移）；
 * - 内部返回按钮与右侧圆钮直接继承兄弟模糊源 [LocalGlassBackdrop]，自动呈现悬浮液态玻璃圆钮质感。
 */
@Composable
fun LinenSecondaryTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showDivider: Boolean = false,
    drawBackground: Boolean = true,
    backdrop: LinenGlassBackdropState? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val resolvedBackdrop = backdrop ?: LocalGlassBackdrop.current
    val density = LocalDensity.current
    val featherTailPx = with(density) { 22.dp.roundToPx() }
    val backdropAlpha by animateFloatAsState(
        targetValue = if (showDivider) 1f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else if (showDivider) {
            tween(durationMillis = 160)
        } else {
            tween(durationMillis = 110)
        },
        label = "secondaryTopBarProgressiveBackdrop",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(4f),
    ) {
        if (drawBackground) {
            // 背景层向下自然延伸 22dp 羽化尾段，同时对外保持与主体 Row 完全一致的布局高度，不推挤下方内容
            Spacer(
                modifier = Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val baseH = constraints.maxHeight.coerceAtLeast(0)
                        val extendedH = (baseH + featherTailPx).coerceAtLeast(0)
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = extendedH, maxHeight = extendedH),
                        )
                        layout(placeable.width, baseH) {
                            placeable.place(0, 0)
                        }
                    }
                    .linenProgressiveGlassEdge(
                        edge = ProgressiveGlassEdge.TOP,
                        backdrop = resolvedBackdrop,
                        tintColor = colors.paper,
                        activeAlphaProvider = { backdropAlpha },
                    ),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = LinenCobaltSpacing.margin, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 保留兄弟模糊源透传给返回按钮与右侧操作圆钮，内容滚过按钮背后时呈现通透悬浮玻璃质感
            CompositionLocalProvider(LocalGlassBackdrop provides resolvedBackdrop) {
                if (navigationIcon != null) {
                    navigationIcon()
                } else {
                    LinenBackButton(onClick = onBack)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = colors.ink,
                        style = LinenCobaltTypography.sectionHead,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            color = colors.secondary,
                            style = LinenCobaltTypography.rowSub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (actions != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }
            }
        }
    }
}

/**
 * 统一二级页液态毛玻璃容器（P2）：
 * - 底层 [content] 作为硬件模糊采样源，接收实时测量的 [topBarHeight] / [bottomBarHeight] 安全留白；
 * - [topBar] 与可选 [bottomBar] 作为严格兄弟层置顶 / 置底，并自动注入 `LocalGlassBackdrop`；
 * - 可选 [overlays]（页内底部抽屉 / 模态对话框）与页面内容同源兄弟解耦，自动享受全屏实时背景模糊。
 */
@Composable
fun LinenGlassScaffold(
    topBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    contentContainerModifier: Modifier = Modifier,
    scrollInvalidationProvider: () -> Int = { 0 },
    bottomBar: (@Composable () -> Unit)? = null,
    overlays: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.(topBarHeight: Dp, bottomBarHeight: Dp) -> Unit,
) {
    val colors = LocalLinenColors.current
    val density = LocalDensity.current
    val statusTopPx = WindowInsets.statusBars.getTop(density)
    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    val initialTopPx = remember(density, statusTopPx) {
        statusTopPx + with(density) { 64.dp.roundToPx() }
    }
    val initialBottomPx = remember(density, navBottomPx, bottomBar != null) {
        if (bottomBar != null) navBottomPx + with(density) { 78.dp.roundToPx() } else 0
    }
    var topBarHeightPx by remember { mutableIntStateOf(initialTopPx) }
    var bottomBarHeightPx by remember { mutableIntStateOf(initialBottomPx) }
    val topBarHeightDp = with(density) { topBarHeightPx.toDp() }
    val bottomBarHeightDp = with(density) { bottomBarHeightPx.toDp() }
    val backdrop = rememberLinenGlassBackdropState()
    SideEffect {
        backdrop.invalidationProvider = scrollInvalidationProvider
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(contentContainerModifier),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .linenGlassSource(backdrop),
            ) {
                CompositionLocalProvider(LocalGlassBackdrop provides null) {
                    content(topBarHeightDp, bottomBarHeightDp)
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .zIndex(4f)
                    .onSizeChanged { topBarHeightPx = it.height },
            ) {
                CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                    topBar()
                }
            }

            if (bottomBar != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .zIndex(4f)
                        .onSizeChanged { bottomBarHeightPx = it.height },
                ) {
                    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                        bottomBar()
                    }
                }
            }
        }

        if (overlays != null) {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                overlays()
            }
        }
    }
}

@Composable
fun LinenRuledSectionHead(
    title: String,
    modifier: Modifier = Modifier,
    leadingBadge: (@Composable () -> Unit)? = null,
    countText: String? = null,
    urgentPill: Boolean = false,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LocalLinenColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = colors.tertiary,
                style = LinenCobaltTypography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp),
            )
            if (leadingBadge != null) {
                Spacer(Modifier.width(8.dp))
                leadingBadge()
            }
            Spacer(Modifier.weight(1f))
            if (countText != null) {
                LinenPill(
                    text = countText,
                    tone = if (urgentPill) LinenPillTone.COBALT else LinenPillTone.NEUTRAL,
                )
            }
            if (trailingContent != null) {
                if (countText != null) {
                    Spacer(Modifier.width(8.dp))
                }
                trailingContent()
            }
        }
        Spacer(Modifier.height(LinenCobaltSpacing.headToCard))
    }
}

@Composable
fun LinenFormCaption(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    Text(
        text = text,
        color = colors.tertiary,
        style = LinenCobaltTypography.caption,
        modifier = modifier.padding(start = 2.dp, bottom = 8.dp),
    )
}

@Composable
fun LinenGroupedCard(
    modifier: Modifier = Modifier,
    clipContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .linenBentoCardSurface(
                shape = LinenCobaltRadius.CardShape,
                elevation = 14.dp,
                clipContent = clipContent,
            ),
    ) {
        CompositionLocalProvider(LocalOnCardSurface provides true) {
            content()
        }
    }
}

/**
 * 触感按压缩放：读取仅发生在 graphicsLayer 绘制阶段，零重组零重排。
 * 减弱动态效果时保持 1f 不缩放。
 */
@Composable
fun Modifier.linenPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.985f,
    enabled: Boolean = true,
    suppressPressed: Boolean = false,
    externalPressed: Boolean = false,
): Modifier {
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val reducedMotion = rememberReducedMotion()
    if (!enabled || reducedMotion) return this
    val registry = linen.ui.motion.LocalMotionAnchorRegistry.current
    val pressDownSpring = remember(effectiveSpeed) {
        LinenMotion.interactivePressDown(effectiveSpeed)
    }
    val releaseSpring = remember(effectiveSpeed) {
        LinenMotion.interactiveRelease(effectiveSpeed)
    }
    val reboundSpring = remember(effectiveSpeed) {
        LinenMotion.menuAnchorRebound(effectiveSpeed)
    }
    val isPressed by interactionSource.collectIsPressedAsState()
    val visuallyPressed = (isPressed || externalPressed) && !suppressPressed
    val scaleState = animateFloatAsState(
        targetValue = if (visuallyPressed) pressedScale else 1f,
        animationSpec = when {
            visuallyPressed -> pressDownSpring
            suppressPressed -> reboundSpring
            else -> releaseSpring
        },
        label = "linenPressScale",
    )
    return this.graphicsLayer {
        // 抓拍源快照当帧禁用按压缩放，防止把按压缩小的内容录入离屏层
        val s = if (registry?.isCapturingSource == true) 1f else scaleState.value
        scaleX = s
        scaleY = s
    }
}

private val PressHighlightShape = ContinuousRoundedCornerShape(18.dp)
private val PressHighlightInsetHorizontal = 6.dp
private val PressHighlightInsetVertical = 2.dp

private class PressHighlightOutlineCache {
    private var cachedShape: Shape? = null
    private var cachedSize: Size = Size.Zero
    private var cachedLayoutDirection: LayoutDirection = LayoutDirection.Ltr
    private var cachedDensity: Float = 0f
    private var cachedOutline: Outline? = null

    fun resolve(
        shape: Shape,
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val existing = cachedOutline
        if (
            existing != null &&
            cachedShape == shape &&
            cachedSize == size &&
            cachedLayoutDirection == layoutDirection &&
            cachedDensity == density.density
        ) {
            return existing
        }
        val created = shape.createOutline(size, layoutDirection, density)
        cachedShape = shape
        cachedSize = size
        cachedLayoutDirection = layoutDirection
        cachedDensity = density.density
        cachedOutline = created
        return created
    }
}

private fun DrawScope.drawInsetPressHighlight(
    color: Color,
    alpha: Float,
    cache: PressHighlightOutlineCache,
) {
    if (alpha <= 0.001f) return
    val insetH = PressHighlightInsetHorizontal.toPx()
    val insetV = PressHighlightInsetVertical.toPx()
    val width = size.width - insetH * 2f
    val height = size.height - insetV * 2f
    if (width <= 0.5f || height <= 0.5f) return
    val outline = cache.resolve(
        shape = PressHighlightShape,
        size = Size(width, height),
        layoutDirection = layoutDirection,
        density = Density(density, fontScale),
    )
    withTransform({ translate(insetH, insetV) }) {
        drawOutline(outline = outline, color = color.copy(alpha = alpha))
    }
}

/**
 * 轻量按压反馈：在 drawBehind 绘制内缩 6dp/2dp 的 18dp 连续圆角同心高亮。
 */
@Composable
fun Modifier.linenPressHighlight(
    interactionSource: InteractionSource,
    color: Color = LocalLinenColors.current.bgPressed,
    maxAlpha: Float = 0.85f,
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val registry = LocalMotionAnchorRegistry.current
    val outlineCache = remember { PressHighlightOutlineCache() }
    val alphaState = animateFloatAsState(
        targetValue = if (isPressed) maxAlpha else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 50 else 140),
        label = "linenPressHighlight",
    )
    return this.drawBehind {
        // 抓拍源快照及转场期间绝不把按压灰层绘入记录层/可见尾帧
        if (registry?.isCapturingSource == true || registry?.isRecordingSourceContent == true) {
            return@drawBehind
        }
        drawInsetPressHighlight(
            color = color,
            alpha = alphaState.value,
            cache = outlineCache,
        )
    }
}

enum class LinenPillTone {
    NEUTRAL,
    COBALT,
    SUCCESS,
    DANGER,
}

@Composable
fun LinenPill(
    text: String,
    modifier: Modifier = Modifier,
    tone: LinenPillTone = LinenPillTone.NEUTRAL,
    containerColor: Color? = null,
    borderColor: Color? = null,
    contentColor: Color? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val (toneBg, toneBorder, toneFg) = when (tone) {
        LinenPillTone.DANGER -> Triple(colors.dangerSoft, colors.dangerBorder, colors.danger)
        LinenPillTone.SUCCESS -> Triple(colors.successSoft, colors.successBorder, colors.success)
        LinenPillTone.COBALT -> Triple(colors.cobaltSoft, colors.cobaltRest, colors.cobalt)
        LinenPillTone.NEUTRAL -> Triple(
            colors.well,
            Color.Transparent,
            colors.secondary,
        )
    }
    // 允许调用方按「所在表面」而非 App 全局明暗主题覆盖配色（如桌面壁纸预览上的切换钮）
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = reducedMotion
    val pillColorSpec = if (reducedMotion) {
        snap<Color>()
    } else {
        LinenMotion.Effects.colorSpec(
            preset = effectiveSpeed,
            spatial = LinenMotion.Spatial.Micro,
            ratio = 0.45f,
        )
    }
    val targetBg = containerColor ?: toneBg
    val targetBorder = borderColor ?: toneBorder
    val targetFg = contentColor ?: toneFg
    val bgState = animateColorAsState(
        targetValue = targetBg,
        animationSpec = pillColorSpec,
        label = "linenPillBg",
    )
    val borderState = animateColorAsState(
        targetValue = targetBorder,
        animationSpec = pillColorSpec,
        label = "linenPillBorder",
    )
    val fg by animateColorAsState(
        targetValue = targetFg,
        animationSpec = pillColorSpec,
        label = "linenPillFg",
    )

    if (onClick != null) {
        JellyInteractive(
            spec = JellyTouchSpec.CardAction,
            shape = CircleShape,
            luminousOverlayColor = Color.Transparent,
            luminousRimColor = Color.Transparent,
            onClick = onClick,
            modifier = modifier,
            surfaceModifier = Modifier
                .clip(CircleShape)
                .drawBehind { drawRect(bgState.value) }
                .border(LinenCobaltStroke.hairline, borderState.value, CircleShape),
            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
            hapticOnPress = false,
            hapticOnClick = false,
        ) {
            LinenPillAnimatedText(
                text = text,
                color = fg,
                motionOff = motionOff,
                effectiveSpeed = effectiveSpeed,
            )
        }
    } else {
        Box(
            modifier = modifier
                .clip(LinenCobaltRadius.BadgeShape)
                .drawBehind { drawRect(bgState.value) }
                .border(LinenCobaltStroke.hairline, borderState.value, LinenCobaltRadius.BadgeShape)
                .padding(horizontal = 9.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            LinenPillAnimatedText(
                text = text,
                color = fg,
                motionOff = motionOff,
                effectiveSpeed = effectiveSpeed,
            )
        }
    }
}

@Composable
private fun LinenPillAnimatedText(
    text: String,
    color: Color,
    motionOff: Boolean,
    effectiveSpeed: MotionSpeedPreset,
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            if (motionOff) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                val slideSpec = LinenMotion.spatialSpecIntOffset(
                    LinenMotion.Spatial.Micro,
                    effectiveSpeed,
                )
                (fadeIn(
                    LinenMotion.Effects.enterSpec(
                        preset = effectiveSpeed,
                        spatial = LinenMotion.Spatial.Micro,
                        ratio = 0.45f,
                    ),
                ) + slideInVertically(slideSpec) { it / 3 }) togetherWith
                    (fadeOut(
                        LinenMotion.Effects.exitSpec(
                            preset = effectiveSpeed,
                            spatial = LinenMotion.Spatial.Micro,
                            ratio = 0.36f,
                        ),
                    ) + slideOutVertically(slideSpec) { -it / 3 })
            }
        },
        label = "linenPillText",
    ) { value ->
        Text(
            text = value,
            color = color,
            style = LinenCobaltTypography.countPill.copy(fontSize = 11.5.sp),
            maxLines = 1,
        )
    }
}

enum class LinenStatusBadgeTone {
    /** 当前/激活身份：无框、单钴蓝圆点 + 钴蓝文字 */
    ACTIVE,
    /** 真正的成功完成态：无边框柔绿软底胶囊，仅保留柔底 + 绿色文字 */
    SUCCESS,
    /** 中性计数/待处理：无框纯次级文字 */
    NEUTRAL,
}

@Composable
fun LinenStatusBadge(
    text: String,
    tone: LinenStatusBadgeTone = LinenStatusBadgeTone.NEUTRAL,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = reducedMotion
    val badgeColorSpec = if (reducedMotion) {
        snap<Color>()
    } else {
        LinenMotion.Effects.colorSpec(
            preset = effectiveSpeed,
            spatial = LinenMotion.Spatial.Micro,
            ratio = 0.45f,
        )
    }
    val targetBg = when (tone) {
        LinenStatusBadgeTone.ACTIVE, LinenStatusBadgeTone.NEUTRAL -> Color.Transparent
        LinenStatusBadgeTone.SUCCESS -> colors.successSoft
    }
    val targetFg = when (tone) {
        LinenStatusBadgeTone.ACTIVE -> colors.cardActionAccentFg
        LinenStatusBadgeTone.SUCCESS -> colors.success
        LinenStatusBadgeTone.NEUTRAL -> colors.secondary
    }
    val bgState = animateColorAsState(
        targetValue = targetBg,
        animationSpec = badgeColorSpec,
        label = "statusBadgeBg",
    )
    val fg by animateColorAsState(
        targetValue = targetFg,
        animationSpec = badgeColorSpec,
        label = "statusBadgeFg",
    )

    Row(
        modifier = modifier
            .clip(LinenCobaltRadius.BadgeShape)
            .drawBehind {
                val bg = bgState.value
                if (bg.alpha > 0.001f) {
                    drawRect(bg)
                }
            }
            .then(
                if (tone == LinenStatusBadgeTone.SUCCESS) {
                    Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                } else {
                    Modifier.padding(vertical = 2.dp)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tone == LinenStatusBadgeTone.ACTIVE) {
            Box(
                modifier = Modifier
                    .size(4.5.dp)
                    .background(fg, CircleShape),
            )
            Spacer(Modifier.width(5.dp))
        }
        AnimatedContent(
            targetState = text,
            transitionSpec = {
                if (motionOff) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(
                        LinenMotion.Effects.enterSpec(
                            preset = effectiveSpeed,
                            spatial = LinenMotion.Spatial.Micro,
                            ratio = 0.45f,
                        ),
                    ) togetherWith fadeOut(
                        LinenMotion.Effects.exitSpec(
                            preset = effectiveSpeed,
                            spatial = LinenMotion.Spatial.Micro,
                            ratio = 0.35f,
                        ),
                    )
                }
            },
            label = "statusBadgeText",
        ) { labelText ->
            Text(
                text = labelText,
                color = fg,
                style = LinenCobaltTypography.countPill.copy(
                    fontFamily = DisplayFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = if (tone == LinenStatusBadgeTone.ACTIVE) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Medium
                    },
                ),
                maxLines = 1,
            )
        }
    }
}

/**
 * 列表行极浅克制按压高亮 Indication：
 * - 替代偏暗的默认 Material Ripple 灰块，浅色采用 `Black 4%`、深色采用 `White 6%`；
 * - 严格遵循外层卡片圆角裁切，且在松手触发页面展开瞬间立即归零释放，杜绝落位时残留灰色矩形。
 */
private data class LinenRowPressIndication(
    private val tintColor: Color,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        LinenRowPressNode(interactionSource, tintColor)
}

private class LinenRowPressNode(
    private val interactionSource: InteractionSource,
    private val tintColor: Color,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val maxAlpha = 0.85f
    private val outlineCache = PressHighlightOutlineCache()
    private var alphaAnim: Animatable<Float, AnimationVector1D>? = null
    private var animJob: Job? = null
    private var currentAlpha = 0f

    override fun onAttach() {
        coroutineScope.launch {
            var pressCount = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressCount++
                        val anim = alphaAnim ?: Animatable(0f).also { alphaAnim = it }
                        animJob?.cancel()
                        animJob = coroutineScope.launch {
                            anim.animateTo(maxAlpha, tween(45)) {
                                currentAlpha = value
                                invalidateDraw()
                            }
                        }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        pressCount = (pressCount - 1).coerceAtLeast(0)
                        if (pressCount == 0) {
                            animJob?.cancel()
                            currentAlpha = 0f
                            alphaAnim?.snapTo(0f)
                            invalidateDraw()
                        }
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val registry = currentValueOf(LocalMotionAnchorRegistry)
        // 抓拍源快照的帧强制清空按压灰层，避免灰色 state layer 被烤进 sourceLayer 后在返程末段闪灰
        if (registry?.isCapturingSource == true || registry?.isRecordingSourceContent == true) {
            currentAlpha = 0f
            drawContent()
            return
        }
        drawInsetPressHighlight(
            color = tintColor,
            alpha = currentAlpha,
            cache = outlineCache,
        )
        drawContent()
    }
}

@Composable
fun LinenListRow(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingText: String? = null,
    trailingMono: Boolean = false,
    trailingStatusColor: Color? = null,
    trailingDotColor: Color? = null,
    showChevron: Boolean = true,
    isExternalLink: Boolean = false,
    minHeight: Dp = LinenCobaltSpacing.rowHeight,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val rowPressIndication = remember(colors.bgPressed) { LinenRowPressIndication(colors.bgPressed) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = null,
                        indication = rowPressIndication,
                        role = Role.Button,
                    ) {
                        // 可点击行统一在组件内给轻触感
                        haptics.tick()
                        onClick()
                    }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null || icon != null) {
            Box(
                modifier = Modifier.size(LinenCobaltSpacing.iconSlot),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    leadingIcon != null -> leadingIcon()
                    icon != null -> Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.width(LinenCobaltSpacing.iconTextGap))
        }
        Text(
            text = label,
            color = colors.ink,
            style = LinenCobaltTypography.rowLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingText != null) {
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier.weight(0.65f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (trailingDotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .background(trailingDotColor, CircleShape),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = trailingText,
                    color = trailingStatusColor ?: colors.tertiary,
                    style = if (trailingMono) {
                        LinenCobaltTypography.mono.copy(fontSize = 13.sp)
                    } else {
                        LinenCobaltTypography.rowSub.copy(
                            fontSize = 13.sp,
                            fontWeight = if (trailingStatusColor != null) FontWeight.Medium else FontWeight.Normal,
                        )
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isExternalLink) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = LinenLineIcons.OpenInNew,
                contentDescription = null,
                tint = colors.tertiary,
                modifier = Modifier.size(15.dp),
            )
        } else if (showChevron) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = LinenLineIcons.ChevronRight,
                contentDescription = null,
                tint = colors.tertiary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
fun LinenStaggeredItem(
    visible: Boolean,
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = reducedMotion
    val density = LocalDensity.current
    val enterOffsetPx = with(density) { 8.dp.toPx() }

    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else if (visible) {
            LinenMotion.Effects.enterSpec(
                preset = effectiveSpeed,
                spatial = LinenMotion.Spatial.Micro,
                ratio = 0.45f,
                delayMillis = 90 + index.coerceIn(0, 10) * LinenMotion.STAGGER_STEP_MS,
            )
        } else {
            LinenMotion.Effects.exitSpec(
                preset = effectiveSpeed,
                spatial = LinenMotion.Spatial.Micro,
                ratio = 0.35f,
            )
        },
        label = "staggerAlpha$index",
    )
    val translationY by animateFloatAsState(
        targetValue = if (visible || motionOff) 0f else enterOffsetPx,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            LinenMotion.pixelSpec(LinenMotion.Spatial.Micro, effectiveSpeed)
        },
        label = "staggerOffset$index",
    )

    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            this.translationY = translationY
        },
    ) {
        content()
    }
}

@Composable
fun LinenSwitchRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHeight: Dp = LinenCobaltSpacing.rowHeight,
    hapticOnToggle: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight)
            .linenPressHighlight(interactionSource)
            .toggleable(
                value = checked,
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onValueChange = { next ->
                    if (hapticOnToggle) {
                        haptics.click()
                    }
                    onCheckedChange(next)
                },
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(LinenCobaltSpacing.iconSlot),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.secondary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(LinenCobaltSpacing.iconTextGap))
        Text(
            text = label,
            color = colors.ink,
            style = LinenCobaltTypography.rowLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        LinenCompactSwitch(
            checked = checked,
            isPressed = isPressed,
        )
    }
}

@Composable
private fun LinenCompactSwitch(
    checked: Boolean,
    isPressed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionEnabled = !reducedMotion
    val thumbSpec = remember(effectiveSpeed, reducedMotion) {
        if (reducedMotion) {
            snap<Float>()
        } else {
            LinenMotion.spatialSpec(LinenMotion.Spatial.Micro, effectiveSpeed)
        }
    }

    val thumbOffsetState = animateFloatAsState(
        targetValue = if (checked) 18f else 0f,
        animationSpec = thumbSpec,
        label = "switchThumbX",
    )
    val thumbStretchState = animateFloatAsState(
        targetValue = if (isPressed && motionEnabled) 3f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else if (isPressed) {
            LinenMotion.interactivePressDownSpec(effectiveSpeed)
        } else {
            LinenMotion.interactiveReleaseSpec(effectiveSpeed)
        },
        label = "switchThumbStretch",
    )
    val checkedProgressState = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            LinenMotion.Effects.enterSpec(
                preset = effectiveSpeed,
                spatial = LinenMotion.Spatial.Micro,
                ratio = 0.48f,
            )
        },
        label = "switchCheckedProgress",
    )
    val thumbColorState = animateColorAsState(
        targetValue = if (checked) colors.switchOnThumb else colors.switchOffThumb,
        animationSpec = if (reducedMotion) {
            snap<Color>()
        } else {
            LinenMotion.Effects.colorSpec(
                preset = effectiveSpeed,
                spatial = LinenMotion.Spatial.Micro,
                ratio = 0.48f,
            )
        },
        label = "switchThumbColor",
    )
    val onTrackColor = colors.switchOnTrack
    val offTrackColor = colors.switchOffTrack

    Spacer(
        modifier = modifier
            .size(width = 44.dp, height = 26.dp)
            .drawBehind {
                val trackRadius = size.height / 2f
                val progress = checkedProgressState.value.coerceIn(0f, 1f)
                val trackColor = lerpColor(offTrackColor, onTrackColor, progress)
                drawRoundRect(
                    color = trackColor,
                    cornerRadius = CornerRadius(trackRadius, trackRadius),
                )
                // 微凹槽内边与顶沿柔和微影：与滑块底轨、分段槽保持同一套物理材质语言
                val innerStrokePx = 0.6.dp.toPx()
                val halfInner = innerStrokePx / 2f
                val slotRimBrush = if (colors.isDark) {
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = lerp(0.08f, 0.14f, progress)),
                        1f to Color.White.copy(alpha = 0.03f),
                    )
                } else {
                    Brush.verticalGradient(
                        0f to colors.shadowTint.copy(alpha = lerp(0.085f, 0.10f, progress)),
                        0.6f to Color.Transparent,
                        1f to Color.White.copy(alpha = lerp(0.42f, 0.16f, progress)),
                    )
                }
                drawRoundRect(
                    brush = slotRimBrush,
                    topLeft = Offset(halfInner, halfInner),
                    size = Size(size.width - innerStrokePx, size.height - innerStrokePx),
                    cornerRadius = CornerRadius(trackRadius - halfInner, trackRadius - halfInner),
                    style = Stroke(width = innerStrokePx),
                )

                // 20dp 晶莹微凸圆珠（与滑块圆珠 100% 同尺寸同高光环）
                val padPx = 3.dp.toPx()
                val thumbDiameter = 20.dp.toPx()
                val thumbRadius = thumbDiameter / 2f
                val maxTravelPx = 18.dp.toPx()
                val offsetPx = thumbOffsetState.value.dp.toPx().coerceIn(0f, maxTravelPx)
                val stretchPx = thumbStretchState.value.dp.toPx()
                val travelRatio = (offsetPx / maxTravelPx).coerceIn(0f, 1f)
                val thumbLeft = (padPx + offsetPx - stretchPx * travelRatio)
                    .coerceIn(padPx, size.width - padPx - thumbDiameter - stretchPx)
                val thumbWidth = thumbDiameter + stretchPx
                val thumbTop = (size.height - thumbDiameter) / 2f

                // 柔和单层悬浮微影
                drawRoundRect(
                    color = if (colors.isDark) Color.Black.copy(alpha = 0.24f) else colors.shadowTint.copy(alpha = 0.12f),
                    topLeft = Offset(thumbLeft, thumbTop + 1.1.dp.toPx()),
                    size = Size(thumbWidth, thumbDiameter),
                    cornerRadius = CornerRadius(thumbRadius, thumbRadius),
                )
                val thumbBase = thumbColorState.value
                drawRoundRect(
                    color = thumbBase,
                    topLeft = Offset(thumbLeft, thumbTop),
                    size = Size(thumbWidth, thumbDiameter),
                    cornerRadius = CornerRadius(thumbRadius, thumbRadius),
                )
                // 45° 冰白发丝高光环，对齐全站 Specular Glass 质感
                val thumbStrokePx = 0.75.dp.toPx()
                val thumbHalf = thumbStrokePx / 2f
                val thumbRimBrush = Brush.linearGradient(
                    0f to Color.White.copy(alpha = if (colors.isDark && progress > 0.5f) 0.26f else 0.88f),
                    0.5f to Color.White.copy(alpha = 0.14f),
                    1f to Color.White.copy(alpha = if (colors.isDark) 0.08f else 0.34f),
                    start = Offset(thumbLeft, thumbTop),
                    end = Offset(thumbLeft + thumbWidth, thumbTop + thumbDiameter),
                )
                drawRoundRect(
                    brush = thumbRimBrush,
                    topLeft = Offset(thumbLeft + thumbHalf, thumbTop + thumbHalf),
                    size = Size(
                        (thumbWidth - thumbStrokePx).coerceAtLeast(1f),
                        (thumbDiameter - thumbStrokePx).coerceAtLeast(1f),
                    ),
                    cornerRadius = CornerRadius(
                        (thumbRadius - thumbHalf).coerceAtLeast(0f),
                        (thumbRadius - thumbHalf).coerceAtLeast(0f),
                    ),
                    style = Stroke(width = thumbStrokePx),
                )
            },
    )
}

/**
 * 顶栏多按钮聚合胶囊条目：供 [LinenTopBarActionCluster] 的单手势三槽位精准命中使用。
 */
data class LinenTopBarClusterAction(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
)

/**
 * 顶栏多按钮聚合胶囊（整颗胶囊一个物理整体跟手位移/拉伸）：
 * - 外层静态布局容器承载 motionAnchor（保持容器转场起飞源坐标稳定）；
 * - 单个 [JellyTouchState]（TopBarCapsule）驱动表面层 `jellySurfaceTransform` 与内容层 `jellyContentTransform`；
 * - 单手势 Main pass 命中三个 38dp 槽位，整颗胶囊统一位移/回弹，槽位仅保留独立圆形按压高亮、触感与语义；
 * - 全部按压高亮透明度只在 `drawBehind` 读取，零逐帧重组。
 */
@Composable
fun LinenTopBarActionCluster(
    actions: List<LinenTopBarClusterAction>,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return

    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = rememberReducedMotion()
    val spec = JellyTouchSpec.TopBarCapsule
    val shape = CircleShape
    val state = rememberJellyTouchState()

    val pressSpring = remember(effectiveSpeed) {
        LinenMotion.interactivePressDown(effectiveSpeed)
    }
    val reboundSpring = remember(effectiveSpeed) {
        LinenMotion.jellyRebound(effectiveSpeed)
    }
    val offsetReboundSpring = remember(effectiveSpeed) {
        spring<Offset>(
            dampingRatio = LinenMotion.JELLY_REBOUND_DAMPING,
            stiffness = LinenMotion.responseToStiffness(
                LinenMotion.effectiveResponse(
                    LinenMotion.JELLY_REBOUND_BASE_RESPONSE,
                    effectiveSpeed,
                ),
            ),
            visibilityThreshold = Offset(0.5f, 0.5f),
        )
    }

    val slotSize = 38.dp
    val hPad = 4.dp
    val vPad = 2.dp
    val slotGap = 2.dp
    val clusterHeight = slotSize + vPad * 2
    val maxOffsetPx = with(density) { spec.maxOffset.toPx() }
    val dampingPx = with(density) { spec.dampingFactor.toPx() }
    val slotSizePx = with(density) { slotSize.toPx() }
    val hPadPx = with(density) { hPad.toPx() }
    val gapPx = with(density) { slotGap.toPx() }
    val horizontalTolerancePx = with(density) { 12.dp.toPx() }
    val verticalTolerancePx = with(density) { 24.dp.toPx() }
    val actionCount = actions.size
    val latestActions by rememberUpdatedState(actions)
    val latestHaptics by rememberUpdatedState(haptics)

    val pressedIndexState = remember { mutableIntStateOf(-1) }
    val highlightAlpha = remember { Animatable(0f) }
    val highlightJob = remember { arrayOfNulls<Job>(1) }

    Box(
        modifier = Modifier
            .height(clusterHeight)
            .then(modifier)
            .zIndex(if (state.isElevated) 16f else 0f)
            .pointerInput(
                actionCount,
                spec,
                motionOff,
                pressSpring,
                reboundSpring,
                offsetReboundSpring,
                maxOffsetPx,
                dampingPx,
                slotSizePx,
                hPadPx,
                gapPx,
                horizontalTolerancePx,
                verticalTolerancePx,
            ) {
                val touchSlop = viewConfiguration.touchSlop
                var gestureGen = 0

                fun cancelHighlight() {
                    highlightJob[0]?.cancel()
                    highlightJob[0] = null
                }

                fun animateHighlightTo(target: Float) {
                    cancelHighlight()
                    highlightJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        if (motionOff) {
                            highlightAlpha.snapTo(target)
                        } else {
                            highlightAlpha.animateTo(
                                targetValue = target,
                                animationSpec = tween(
                                    durationMillis = if (target > 0.5f) 60 else 110,
                                ),
                            )
                        }
                    }
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val count = latestActions.size
                    if (count == 0) return@awaitEachGesture
                    var downSlot = 0
                    var bestDist = Float.MAX_VALUE
                    for (i in 0 until count) {
                        val center = hPadPx + slotSizePx / 2f + i * (slotSizePx + gapPx)
                        val dist = abs(down.position.x - center)
                        if (dist < bestDist) {
                            bestDist = dist
                            downSlot = i
                        }
                    }
                    gestureGen++
                    val gen = gestureGen
                    pressedIndexState.intValue = downSlot
                    cancelHighlight()
                    highlightJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        if (motionOff) {
                            highlightAlpha.snapTo(1f)
                        } else {
                            highlightAlpha.snapTo(0f)
                            highlightAlpha.animateTo(1f, tween(durationMillis = 60))
                        }
                    }
                    val slotCenterX = hPadPx + slotSizePx / 2f + downSlot * (slotSizePx + gapPx)
                    val clusterCenterY = size.height / 2f
                    var withinPressedSlot = true

                    fun isWithinSlot(pos: Offset): Boolean =
                        abs(pos.x - slotCenterX) <= slotSizePx / 2f + horizontalTolerancePx &&
                            abs(pos.y - clusterCenterY) <= verticalTolerancePx

                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    var hasDragged = false
                    var dragMoveSamples = 0
                    var lastRawDx = 0f
                    var lastRawDy = 0f

                    state.onPressStart(scope, motionOff, pressSpring)
                    latestHaptics.tick()

                    var cancelledByGesture = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.changes.count { it.pressed } > 1) {
                                cancelledByGesture = true
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            if (change.isConsumed) {
                                cancelledByGesture = true
                                break
                            }
                            if (change.changedToUpIgnoreConsumed()) {
                                if (!cancelledByGesture && isWithinSlot(change.position)) {
                                    latestActions.getOrNull(downSlot)?.let { action ->
                                        latestHaptics.click()
                                        action.onClick()
                                    }
                                }
                                break
                            }
                            if (!change.pressed) break

                            val rawDx = change.position.x - down.position.x
                            val rawDy = change.position.y - down.position.y
                            lastRawDx = rawDx
                            lastRawDy = rawDy
                            val dragDist = hypot(rawDx.toDouble(), rawDy.toDouble())
                            if (dragDist > touchSlop * 0.25f) {
                                hasDragged = true
                                dragMoveSamples++
                            }
                            val nowWithin = isWithinSlot(change.position)
                            if (nowWithin != withinPressedSlot) {
                                withinPressedSlot = nowWithin
                                animateHighlightTo(if (nowWithin) 1f else 0f)
                            }
                            if (dragDist > touchSlop * 0.4f) {
                                change.consume()
                            }
                            val dx = JellyPhysics.rubberBand(rawDx, maxOffsetPx, dampingPx)
                            val dy = JellyPhysics.rubberBand(rawDy, maxOffsetPx, dampingPx)
                            state.onDragSnap(dx, dy, motionOff)
                        }
                    } finally {
                        val releaseVelocity: Offset
                        if (!motionOff && hasDragged && dragMoveSamples >= 2 && !cancelledByGesture) {
                            val rawVelocity = velocityTracker.calculateVelocity()
                            val maxOffsetForVel = maxOffsetPx.coerceAtLeast(1f)
                            val maxClampedPxPerSec = maxOffsetForVel * 12f
                            val releaseVx = if (rawVelocity.x.isFinite()) {
                                (rawVelocity.x * JellyPhysics.rubberBandDerivative(
                                    lastRawDx,
                                    maxOffsetForVel,
                                    dampingPx,
                                )).coerceIn(-maxClampedPxPerSec, maxClampedPxPerSec)
                            } else {
                                0f
                            }
                            val releaseVy = if (rawVelocity.y.isFinite()) {
                                (rawVelocity.y * JellyPhysics.rubberBandDerivative(
                                    lastRawDy,
                                    maxOffsetForVel,
                                    dampingPx,
                                )).coerceIn(-maxClampedPxPerSec, maxClampedPxPerSec)
                            } else {
                                0f
                            }
                            releaseVelocity = Offset(releaseVx, releaseVy)
                        } else {
                            releaseVelocity = Offset.Zero
                        }
                        state.onRelease(
                            scope = scope,
                            motionOff = motionOff,
                            reboundSpring = reboundSpring,
                            offsetReboundSpring = offsetReboundSpring,
                            initialVelocity = releaseVelocity,
                        )
                        if (cancelledByGesture) {
                            cancelHighlight()
                            pressedIndexState.intValue = -1
                            highlightJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                highlightAlpha.snapTo(0f)
                            }
                        } else {
                            cancelHighlight()
                            highlightJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                if (motionOff) {
                                    highlightAlpha.snapTo(0f)
                                } else {
                                    highlightAlpha.animateTo(0f, tween(durationMillis = 110))
                                }
                                if (gestureGen == gen && pressedIndexState.intValue == downSlot) {
                                    pressedIndexState.intValue = -1
                                }
                            }
                        }
                    }
                }
            },
    ) {
        val useGlassCluster = LocalGlassBackdrop.current != null &&
            LocalGlassBlurEnabled.current &&
            LocalGlassButtonsEnabled.current &&
            !motionOff &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        Box(
            modifier = Modifier
                .matchParentSize()
                .jellySurfaceTransform(
                    state = state,
                    spec = spec,
                    shape = shape,
                    luminousOverlayColor = Color.Transparent,
                    luminousRimColor = Color.Transparent,
                )
                .then(
                    if (useGlassCluster) {
                        Modifier.linenGlassSurface(
                            shape = CircleShape,
                            preset = LinenGlassPreset.PEBBLE_BUTTON,
                            elevation = 10.dp,
                        )
                    } else {
                        Modifier.linenPebbleSurface(CircleShape, LinenPebbleTone.SECONDARY)
                    },
                ),
        )
        Row(
            modifier = Modifier
                .jellyContentTransform(state, spec)
                .padding(horizontal = hPad, vertical = vPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(slotGap),
        ) {
            actions.forEachIndexed { index, action ->
                Box(
                    modifier = Modifier
                        .size(slotSize)
                        .semantics {
                            role = Role.Button
                            contentDescription = action.contentDescription
                            onClick(label = action.contentDescription) {
                                latestHaptics.click()
                                action.onClick()
                                true
                            }
                        }
                        .drawBehind {
                            if (pressedIndexState.intValue == index) {
                                val alpha = highlightAlpha.value.coerceIn(0f, 1f)
                                if (alpha > 0.001f) {
                                    drawCircle(
                                        color = colors.bgPressed.copy(alpha = 0.7f * alpha),
                                        radius = size.minDimension / 2f,
                                    )
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = if (colors.isDark) Color(0xFFEDEDEF) else colors.ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * 顶栏正圆形图标按钮：
 * - 默认统一 `42dp × 42dp` 正圆（与右侧 `42dp` 文字胶囊严格同高同基线），聚合胶囊子按钮可覆写 `38dp`；
 * - 浅色模式采用无框纯白悬浮岛 + 柔和冷调投影，深色模式采用无硬框冷灰浮岛；
 * - `surfaceVisible = false` 供聚合胶囊内的子按钮复用点击与按压，但不再画第二层圆底。
 */
@Composable
fun LinenTopBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isAccent: Boolean = false,
    surfaceVisible: Boolean = true,
    buttonSize: androidx.compose.ui.unit.Dp = 42.dp,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
) {
    val colors = LocalLinenColors.current
    val shape = CircleShape
    val fg = when {
        isAccent -> colors.cobalt
        colors.isDark -> Color(0xFFEDEDEF)
        else -> colors.ink
    }

    val useGlassButton = surfaceVisible &&
        LocalGlassBackdrop.current != null &&
        LocalGlassBlurEnabled.current &&
        LocalGlassButtonsEnabled.current &&
        !rememberReducedMotion() &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val surfaceModifier = when {
        useGlassButton -> Modifier.linenGlassSurface(
            shape = shape,
            preset = LinenGlassPreset.PEBBLE_BUTTON,
            elevation = 10.dp,
            tintColor = if (isAccent) colors.cardActionAccentBg else null,
        )
        surfaceVisible -> Modifier.linenPebbleSurface(
            shape = shape,
            tone = if (isAccent) LinenPebbleTone.ACCENT else LinenPebbleTone.SECONDARY,
        )
        else -> Modifier
    }

    JellyInteractive(
        spec = JellyTouchSpec.Circular,
        shape = shape,
        luminousOverlayColor = if (isAccent) colors.cobalt.copy(alpha = 0.08f) else colors.bgPressed.copy(alpha = 0.7f),
        luminousRimColor = if (isAccent) colors.cobaltRest else Color.Transparent,
        onClick = onClick,
        modifier = modifier.size(buttonSize),
        surfaceModifier = surfaceModifier,
        hapticOnPress = false,
        hapticOnClick = true,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun LinenBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LinenTopBarIconButton(
        icon = LinenLineIcons.ArrowBack,
        contentDescription = "返回",
        onClick = onClick,
        modifier = modifier,
    )
}
