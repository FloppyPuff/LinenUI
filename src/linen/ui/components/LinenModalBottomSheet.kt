package linen.ui.components

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import linen.ui.motion.PredictiveBackVelocityTracker
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenMotion
import linen.ui.theme.ContinuousRoundedCornerShape
import linen.ui.theme.LinenCobaltSpacing
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val LinenSheetShape = ContinuousRoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

/**
 * 共享 BottomSheet 的底层景深状态：
 * 页面通过 [Modifier.linenSheetDepth] 在 `graphicsLayer` 绘制阶段读取，
 * 弹窗通过同一个 [progress] 驱动自身位移 / 遮罩 / 背景缩放，动画期间零背景重组。
 */
@Stable
class LinenSheetDepthState internal constructor() {
    internal val progress = Animatable(0f)
    internal var dragFraction by mutableFloatStateOf(0f)
    internal var scaleEnabled by mutableStateOf(true)
}

@Composable
fun rememberLinenSheetDepthState(): LinenSheetDepthState = remember { LinenSheetDepthState() }

/** 页面容器景深微缩：完全展开时 0.968f，弹窗收起 / 下拉 / 预测性返回时连续回到 1f。 */
fun Modifier.linenSheetDepth(state: LinenSheetDepthState): Modifier = graphicsLayer {
    if (!state.scaleEnabled) {
        scaleX = 1f
        scaleY = 1f
        return@graphicsLayer
    }
    val p = (state.progress.value * (1f - state.dragFraction)).coerceIn(0f, 1f)
    val scale = 1f - 0.032f * p
    scaleX = scale
    scaleY = scale
}

/**
 * Linen Cobalt 应用内共享 BottomSheet：
 * - 保留最后一份内容快照，完成下滑 + 遮罩淡出后才卸载，彻底消除松手闪灭；
 * - 退场期间实际交互子树立即卸载、改绘非交互硬件快照，首帧即可放行底层点击且不改变任何布局几何；
 * - 长尾入场 / 干净退场，三档动画速度联动；
 * - 顶把手下拉、遮罩点击、保存成功、系统返回与预测性返回统一走同一条关闭通道；
 * - 预测性返回实时下沉 / 微缩，确认时从当前偏移无缝续接退场；
 * - 通过 [LinenSheetDepthState] 驱动背后页面在绘制层轻微景深后退。
 *
 * 调用方需保持本组件常驻，并用 [visible] 控制显隐；退场完成后再清理业务编辑态。
 */
@Composable
fun LinenModalBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
    depthState: LinenSheetDepthState = rememberLinenSheetDepthState(),
    containerColor: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalLinenColors.current
    val speed = rememberEffectiveMotionSpeed()
    val motionOff = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val progress = depthState.progress
    var mounted by remember { mutableStateOf(visible) }
    val latestContent by rememberUpdatedState(content)
    val retainedContent = remember { arrayOfNulls<(@Composable ColumnScope.() -> Unit)>(1) }
    if (visible) retainedContent[0] = latestContent
    val shownContent = if (visible) latestContent else retainedContent[0]

    val dragOffset = remember { mutableFloatStateOf(0f) }
    val predictiveFraction = remember { mutableFloatStateOf(0f) }
    val pendingExitVelocity = remember { mutableFloatStateOf(0f) }
    val predictiveVelocityTracker = remember { PredictiveBackVelocityTracker() }
    val dragResetJob = remember { arrayOfNulls<Job>(1) }
    val predictiveResetJob = remember { arrayOfNulls<Job>(1) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var sheetSnapshotSize by remember { mutableStateOf(IntSize.Zero) }
    val sheetSnapshotLayer = rememberGraphicsLayer()
    val density = LocalDensity.current
    val predictiveDriftPx = with(density) { 24.dp.toPx() }

    val surfaceSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.Surface, speed)
    val exitSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerExit, speed)
    val exitPixelSpring = LinenMotion.pixelSpring(LinenMotion.Spatial.ContainerExit, speed)
    val interactiveSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.Interactive, speed)
    val interactivePixelSpring = LinenMotion.pixelSpring(LinenMotion.Spatial.Interactive, speed)

    LaunchedEffect(motionOff) {
        depthState.scaleEnabled = !motionOff
    }

    LaunchedEffect(visible) {
        dragResetJob[0]?.cancel()
        predictiveResetJob[0]?.cancel()
        if (visible) {
            mounted = true
            dragOffset.floatValue = 0f
            predictiveFraction.floatValue = 0f
            pendingExitVelocity.floatValue = 0f
            depthState.dragFraction = 0f
            if (motionOff) {
                progress.snapTo(1f)
            } else {
                progress.animateTo(1f, surfaceSpring)
            }
        } else if (mounted) {
            if (motionOff) {
                progress.snapTo(0f)
                dragOffset.floatValue = 0f
            } else {
                coroutineScope {
                    launch {
                        animate(
                            initialValue = dragOffset.floatValue,
                            targetValue = 0f,
                            animationSpec = exitPixelSpring,
                        ) { value, _ ->
                            dragOffset.floatValue = value
                        }
                    }
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = exitSpring,
                        initialVelocity = pendingExitVelocity.floatValue,
                    )
                }
            }
            mounted = false
            retainedContent[0] = null
            depthState.dragFraction = 0f
            predictiveFraction.floatValue = 0f
            pendingExitVelocity.floatValue = 0f
            onDismissFinished()
        }
    }

    if (!mounted || shownContent == null) return

    PredictiveBackHandler(enabled = visible) { backEvents ->
        predictiveVelocityTracker.reset()
        pendingExitVelocity.floatValue = 0f
        try {
            backEvents.collect { event ->
                predictiveResetJob[0]?.cancel()
                val clamped = event.progress.coerceIn(0f, 1f)
                predictiveVelocityTracker.record(clamped)
                predictiveFraction.floatValue = clamped
                depthState.dragFraction = clamped * 0.25f
            }
            // 确认返回：progress 目标为 1f -> 0f，directionSign = -1f 传入负向释放初速向 0 加速
            pendingExitVelocity.floatValue = predictiveVelocityTracker.computeReleaseVelocity(directionSign = -1f)
            onDismissRequest()
        } catch (_: CancellationException) {
            predictiveVelocityTracker.reset()
            pendingExitVelocity.floatValue = 0f
            val start = predictiveFraction.floatValue
            predictiveResetJob[0]?.cancel()
            predictiveResetJob[0] = scope.launch {
                animate(
                    initialValue = start,
                    targetValue = 0f,
                    animationSpec = if (motionOff) snap() else interactiveSpring,
                ) { value, _ ->
                    predictiveFraction.floatValue = value
                    depthState.dragFraction = value * 0.25f
                }
            }
        }
    }

    val fallbackScrimAlpha = if (colors.isDark) 0.52f else 0.34f
    val glassScrimAlpha = if (colors.isDark) 0.38f else 0.18f
    val sheetGlassBackdrop = LocalGlassBackdrop.current
    val useGlassSheet = sheetGlassBackdrop != null &&
        LocalGlassBlurEnabled.current &&
        !motionOff &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val dragState = rememberDraggableState { delta ->
        val max = sheetHeightPx.toFloat().coerceAtLeast(1f)
        val next = dragOffset.floatValue + delta
        // 向下跟手；向上仅给 1/3 阻尼，形成明确边缘手感
        dragOffset.floatValue = if (next < 0f) next / 3f else next
        depthState.dragFraction = (dragOffset.floatValue / max).coerceIn(0f, 1f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(40f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .linenGlassScrim(
                    backdrop = sheetGlassBackdrop,
                    blurRadiusDp = 16.dp,
                    scrimColor = Color.Black,
                    scrimMaxAlpha = glassScrimAlpha,
                    fallbackScrimMaxAlpha = fallbackScrimAlpha,
                    activeAlphaProvider = {
                        (
                            progress.value *
                                (1f - depthState.dragFraction) *
                                (1f - predictiveFraction.floatValue * 0.35f)
                            ).coerceIn(0f, 1f)
                    },
                )
                .then(
                    if (visible) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismissRequest,
                        )
                    } else {
                        Modifier
                    },
                ),
        )

        val resolvedSheetBg = if (containerColor != Color.Unspecified) containerColor else colors.paper
        if (visible) {
            Column(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = (1f - progress.value) * size.height +
                            dragOffset.floatValue +
                            predictiveFraction.floatValue * predictiveDriftPx
                        val s = (1f - predictiveFraction.floatValue * 0.03f).coerceIn(0.96f, 1f)
                        scaleX = s
                        scaleY = s
                    }
                    .onSizeChanged {
                        sheetHeightPx = it.height
                        sheetSnapshotSize = it
                    }
                    .then(
                        if (useGlassSheet) {
                            Modifier.linenGlassSurface(
                                shape = LinenSheetShape,
                                preset = LinenGlassPreset.SHEET,
                                backdrop = sheetGlassBackdrop,
                                elevation = 16.dp,
                                tintColor = resolvedSheetBg,
                            )
                        } else {
                            Modifier
                                .clip(LinenSheetShape)
                                .background(resolvedSheetBg, LinenSheetShape)
                        },
                    )
                    .drawWithContent {
                        sheetSnapshotLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(sheetSnapshotLayer)
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                            down.consume()
                        }
                    }
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .draggable(
                            state = dragState,
                            orientation = Orientation.Vertical,
                            onDragStarted = {
                                dragResetJob[0]?.cancel()
                            },
                            onDragStopped = { velocity ->
                                val threshold = sheetHeightPx * 0.28f
                                if (dragOffset.floatValue > threshold || velocity > 900f) {
                                    pendingExitVelocity.floatValue = (
                                        -velocity / sheetHeightPx.toFloat().coerceAtLeast(1f)
                                        ).coerceIn(-12f, 0f)
                                    onDismissRequest()
                                } else {
                                    dragResetJob[0]?.cancel()
                                    dragResetJob[0] = scope.launch {
                                        animate(
                                            initialValue = dragOffset.floatValue,
                                            targetValue = 0f,
                                            animationSpec = interactivePixelSpring,
                                        ) { value, _ ->
                                            dragOffset.floatValue = value
                                            depthState.dragFraction = (
                                                value / sheetHeightPx.toFloat().coerceAtLeast(1f)
                                                ).coerceIn(0f, 1f)
                                        }
                                    }
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .background(colors.tertiary.copy(alpha = 0.46f), CircleShape),
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = LinenCobaltSpacing.margin)
                        .padding(bottom = 20.dp),
                ) {
                    CompositionLocalProvider(
                        LocalOnCardSurface provides true,
                        LocalGlassBackdrop provides null,
                    ) {
                        shownContent.invoke(this)
                    }
                }
            }
        } else if (sheetSnapshotSize.width > 0 && sheetSnapshotSize.height > 0) {
            val sheetWidthDp = with(density) { sheetSnapshotSize.width.toDp() }
            val sheetHeightDp = with(density) { sheetSnapshotSize.height.toDp() }
            Box(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .size(sheetWidthDp, sheetHeightDp)
                    .graphicsLayer {
                        translationY = (1f - progress.value) * size.height +
                            dragOffset.floatValue +
                            predictiveFraction.floatValue * predictiveDriftPx
                        val s = (1f - predictiveFraction.floatValue * 0.03f).coerceIn(0.96f, 1f)
                        scaleX = s
                        scaleY = s
                    }
                    .drawBehind { drawLayer(sheetSnapshotLayer) },
            )
        }
    }
}
