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


internal val COLLAPSED_BAR_HEIGHT = 44.dp
internal val TOP_BAR_BACKDROP_HEIGHT = 48.dp
internal val HEADER_COLLAPSE_DISTANCE = 44.dp
// 停在顶栏折叠距离的这两个比例之间时，滚动结束后自动吸附到 0 或折叠位
internal const val HEADER_SNAP_LOWER_FRACTION = 0.05f
internal const val HEADER_SNAP_UPPER_FRACTION = 0.95f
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
    val strings = LocalLinenStrings.current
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
                modifier = Modifier.widthIn(max = 160.dp),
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
    val strings = LocalLinenStrings.current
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
    val slotRimOffBrush = remember(colors.isDark, colors.shadowTint) {
        if (colors.isDark) {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.08f),
                1f to Color.White.copy(alpha = 0.03f),
            )
        } else {
            Brush.verticalGradient(
                0f to colors.shadowTint.copy(alpha = 0.085f),
                0.6f to Color.Transparent,
                1f to Color.White.copy(alpha = 0.42f),
            )
        }
    }
    val slotRimOnBrush = remember(colors.isDark, colors.shadowTint) {
        if (colors.isDark) {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.14f),
                1f to Color.White.copy(alpha = 0.03f),
            )
        } else {
            Brush.verticalGradient(
                0f to colors.shadowTint.copy(alpha = 0.10f),
                0.6f to Color.Transparent,
                1f to Color.White.copy(alpha = 0.16f),
            )
        }
    }
    val thumbRimOffBrush = remember(colors.isDark) {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.88f),
            0.5f to Color.White.copy(alpha = 0.14f),
            1f to Color.White.copy(alpha = if (colors.isDark) 0.08f else 0.34f),
        )
    }
    val thumbRimDarkOnBrush = remember {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.26f),
            0.5f to Color.White.copy(alpha = 0.14f),
            1f to Color.White.copy(alpha = 0.08f),
        )
    }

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
                // 微凹槽内边与顶沿柔和微影：双端点预缓存 Brush 叠绘，零逐帧对象分配
                val innerStrokePx = 0.6.dp.toPx()
                val halfInner = innerStrokePx / 2f
                val innerTopLeft = Offset(halfInner, halfInner)
                val innerSize = Size(size.width - innerStrokePx, size.height - innerStrokePx)
                val innerCorner = CornerRadius(trackRadius - halfInner, trackRadius - halfInner)
                val innerStroke = Stroke(width = innerStrokePx)
                if (progress < 0.999f) {
                    drawRoundRect(
                        brush = slotRimOffBrush,
                        topLeft = innerTopLeft,
                        size = innerSize,
                        cornerRadius = innerCorner,
                        alpha = 1f - progress,
                        style = innerStroke,
                    )
                }
                if (progress > 0.001f) {
                    drawRoundRect(
                        brush = slotRimOnBrush,
                        topLeft = innerTopLeft,
                        size = innerSize,
                        cornerRadius = innerCorner,
                        alpha = progress,
                        style = innerStroke,
                    )
                }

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
                // 45° 冰白发丝高光环：局部平移复用缓存 Brush，零逐帧分配
                val thumbStrokePx = 0.75.dp.toPx()
                val thumbHalf = thumbStrokePx / 2f
                val activeThumbRim = if (colors.isDark && progress > 0.5f) {
                    thumbRimDarkOnBrush
                } else {
                    thumbRimOffBrush
                }
                translate(left = thumbLeft, top = thumbTop) {
                    drawRoundRect(
                        brush = activeThumbRim,
                        topLeft = Offset(thumbHalf, thumbHalf),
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
                }
            },
    )
}

