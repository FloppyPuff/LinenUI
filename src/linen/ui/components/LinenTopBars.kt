package linen.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import linen.ui.motion.LocalMotionAnchorRegistry
import linen.ui.motion.rememberEffectiveMotionSpeed
import kotlinx.coroutines.Job
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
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
import linen.ui.theme.LinenMotion
import linen.ui.theme.ContinuousRoundedCornerShape
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltSpacing
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenStrings
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt
import linen.ui.components.LinenLineIcons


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
    val strings = LocalLinenStrings.current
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
                        .semantics { contentDescription = strings.scrollToTop }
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
        var actionsWidthPx by remember { mutableIntStateOf(0) }
        val actionsEndPaddingDp = if (actions != null && actionsWidthPx > 0) {
            with(density) { actionsWidthPx.toDp() } + 8.dp
        } else {
            0.dp
        }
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
                            modifier = Modifier
                                .padding(end = actionsEndPaddingDp)
                                .graphicsLayer {
                                    translationY = expandedTopPx - scrollState.value.toFloat()
                                    alpha = titleToastAlphaState.value
                                },
                        ) {
                            Text(
                                text = title,
                                color = colors.ink,
                                style = LinenCobaltTypography.largeTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { heading() },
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
                                .padding(end = actionsEndPaddingDp)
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
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { heading() },
                            )
                        }
                    }
                } else {
                    Text(
                        text = title,
                        color = colors.ink,
                        style = LinenCobaltTypography.largeTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(end = actionsEndPaddingDp)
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
                            modifier = Modifier
                                .padding(end = actionsEndPaddingDp)
                                .graphicsLayer {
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
                            .height(COLLAPSED_BAR_HEIGHT)
                            .onSizeChanged { actionsWidthPx = it.width },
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

