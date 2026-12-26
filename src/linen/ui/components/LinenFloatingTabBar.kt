package linen.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenMotion
import linen.ui.theme.DisplayFontFamily
import linen.ui.theme.LinenCobaltColors
import linen.ui.theme.LinenCobaltSpacing
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * LinenUI 底部悬浮「液态玻璃透镜」导航栏（[LinenFloatingTabBar]）：
 * - 固定等宽 3 槽位（图标上 21dp + 精致小标签下 10.5sp 常驻）：热区零漂移、跨页零抖动；
 * - 单一连续物理进度源（点击 / 拖拽 / 翻页共用 `progress ∈ [0, count-1]` + 真实速度继承）；
 * - 静止克制高对比微雾玻璃透镜，按压/拖拽实时浮起放大 + 速度拉伸 + API 33+ AGSL 边缘折射微光；
 * - 全程在 `drawBehind` / `graphicsLayer` 读取动画状态，120Hz 零重组、零逐帧分配。
 */

@Immutable
data class LinenTabItem(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
    /** 落定微表情旋转起始幅度（如设置齿轮传 `32f` → 从 -24° 柔和转回 0°），默认 `0f` */
    val rotateDegreesOnSelect: Float = 0f,
    /** 图标光学尺寸校正（默认 `1f`） */
    val iconScale: Float = 1f,
)

/** 底部悬浮 Tab 栏柔和纯色雾丸滑块在不同色票下的语义色组（纯函数派生，便于全 4 套色票单测校验）。 */
internal data class LiquidTabLensPalette(
    /** 静止态柔和纯色雾丸底色（无描边、无投影、无渐变） */
    val indicatorFill: Color,
    /** 按压/拖拽态微提亮纯色雾丸底色 */
    val indicatorActiveFill: Color,
    val activeContent: Color,
    val inactiveContent: Color,
)

internal fun resolveLiquidTabLensPalette(colors: LinenCobaltColors): LiquidTabLensPalette =
    if (colors.isDark) {
        LiquidTabLensPalette(
            indicatorFill = Color.White.copy(alpha = 0.14f),
            indicatorActiveFill = Color.White.copy(alpha = 0.185f),
            activeContent = lerpColor(colors.cardActionAccentFg, Color.White, 0.20f),
            inactiveContent = colors.tabUnselectedFg,
        )
    } else {
        LiquidTabLensPalette(
            indicatorFill = colors.ink.copy(alpha = 0.085f),
            indicatorActiveFill = colors.ink.copy(alpha = 0.125f),
            activeContent = lerpColor(colors.cardActionAccentFg, colors.ink, 0.18f),
            inactiveContent = colors.tabUnselectedFg,
        )
    }

/** 固定等宽单槽位几何（px，相对内轨左缘）。 */
internal data class TabSlotGeometry(
    val index: Int,
    val leftPx: Float,
    val widthPx: Float,
    val centerPx: Float,
)

/** 固定等宽 Tab 栏实时几何：槽位恒定不移位，仅透镜随连续进度自由滑行。 */
internal data class TabBarGeometry(
    val progress: Float,
    val slots: List<TabSlotGeometry>,
    val lensLeftPx: Float,
    val lensRightPx: Float,
    val lensCenterPx: Float,
    val lensWidthPx: Float,
    val totalWidthPx: Float,
)

/** 内轨坐标系下的选中胶囊安全包围盒（严格钳制于 `[0, trackWidth] × [0, trackHeight]`）。 */
internal data class TabPillBounds(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float,
) {
    val rightPx: Float get() = leftPx + widthPx
    val bottomPx: Float get() = topPx + heightPx
}

/** 固定等宽液态透镜 Tab 栏纯数学计算核。 */
internal object FloatingTabBarMath {
    /** 透镜速度拉伸上限（11%） */
    const val MAX_STRETCH = 0.11f
    const val STRETCH_PER_DP_PER_SEC = 0.00018f
    /** 拖拽越界橡皮筋最大槽位偏量 */
    const val DRAG_MAX_OVERSCROLL_SLOTS = 0.28f

    /** 计算严格收敛于内轨边界且垂直居中的选中胶囊包围盒（避免缩放 pivot 偏移或侵入外圈 padding）。 */
    fun computeClampedPillBounds(
        lensCenterPx: Float,
        lensWidthPx: Float,
        trackWidthPx: Float,
        trackHeightPx: Float,
        scaleX: Float,
        scaleY: Float,
    ): TabPillBounds {
        val safeTrackW = trackWidthPx.coerceAtLeast(1f)
        val safeTrackH = trackHeightPx.coerceAtLeast(1f)
        val scaledW = (lensWidthPx * scaleX.coerceAtLeast(0.5f))
            .coerceIn(minOf(safeTrackH, safeTrackW), safeTrackW)
        val scaledH = (safeTrackH * scaleY.coerceAtLeast(0.5f))
            .coerceIn(safeTrackH * 0.85f, safeTrackH)
        val left = (lensCenterPx - scaledW * 0.5f)
            .coerceIn(0f, (safeTrackW - scaledW).coerceAtLeast(0f))
        val top = (safeTrackH - scaledH) * 0.5f
        return TabPillBounds(
            leftPx = left,
            topPx = top,
            widthPx = scaledW,
            heightPx = scaledH,
        )
    }

    /** RTL 镜像：把原始内轨 X 坐标转换为从逻辑起点（index=0）量起的 X 坐标。 */
    fun toTrackX(
        rawTrackXPx: Float,
        totalInnerWidthPx: Float,
        isRtl: Boolean,
    ): Float = if (isRtl) totalInnerWidthPx - rawTrackXPx else rawTrackXPx

    /** RTL 镜像：将逻辑槽位下标映射到视觉槽位下标（从左到右 0..count-1）。 */
    fun visualSlotIndex(
        logicalIndex: Int,
        count: Int,
        isRtl: Boolean,
    ): Int {
        val maxIdx = (count - 1).coerceAtLeast(0)
        return if (isRtl) (maxIdx - logicalIndex).coerceIn(0, maxIdx) else logicalIndex.coerceIn(0, maxIdx)
    }

    /** RTL 镜像：将逻辑连续进度映射到视觉连续进度（从左到右 0..count-1）。 */
    fun visualProgress(
        logicalProgress: Float,
        count: Int,
        isRtl: Boolean,
    ): Float {
        if (count <= 1) return 0f
        val maxF = (count - 1).toFloat()
        return if (isRtl) maxF - logicalProgress else logicalProgress
    }

    fun smoothStep(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** 固定等宽几何计算：所有槽位恒定等宽，透镜中心严格线性映射 `progress * slotWidth + slotWidth / 2`。 */
    fun computeEqualSlotGeometry(
        progress: Float,
        count: Int,
        slotWidthPx: Float,
    ): TabBarGeometry {
        val safeCount = count.coerceAtLeast(1)
        val safeSlotW = slotWidthPx.coerceAtLeast(1f)
        val maxIndex = (safeCount - 1).toFloat()
        val clamped = progress.coerceIn(0f, maxIndex)
        val slots = ArrayList<TabSlotGeometry>(safeCount)
        for (i in 0 until safeCount) {
            val left = i * safeSlotW
            slots.add(
                TabSlotGeometry(
                    index = i,
                    leftPx = left,
                    widthPx = safeSlotW,
                    centerPx = left + safeSlotW * 0.5f,
                ),
            )
        }
        val totalWidth = safeSlotW * safeCount
        val center = (clamped + 0.5f) * safeSlotW
        val half = safeSlotW * 0.5f
        return TabBarGeometry(
            progress = clamped,
            slots = slots,
            lensLeftPx = center - half,
            lensRightPx = center + half,
            lensCenterPx = center,
            lensWidthPx = safeSlotW,
            totalWidthPx = totalWidth,
        )
    }

    /** 槽位内容与透镜实时区间的水平重叠比例（0f..1f），驱动图标线/实过渡与文字反色。 */
    fun itemOverlapRatio(
        itemCenterX: Float,
        itemHalfWidthPx: Float,
        lensLeftPx: Float,
        lensRightPx: Float,
    ): Float {
        val half = itemHalfWidthPx.coerceAtLeast(0f)
        if (half <= 0f || lensRightPx <= lensLeftPx) return 0f
        val left = itemCenterX - half
        val right = itemCenterX + half
        val overlap = (min(right, lensRightPx) - max(left, lensLeftPx)).coerceAtLeast(0f)
        return (overlap / (half * 2f)).coerceIn(0f, 1f)
    }

    /** 根据实时横滑速度（dp/s）计算液态拉伸比例 `[1f, 1f + MAX_STRETCH]`。 */
    fun capsuleStretch(velocityDpPerSec: Float): Float {
        val speed = abs(velocityDpPerSec)
        return (1f + speed * STRETCH_PER_DP_PER_SEC).coerceIn(1f, 1f + MAX_STRETCH)
    }

    /** 面积守恒纵向微压扁比例 `1 / sqrt(stretch)`。 */
    fun capsuleSquish(stretch: Float): Float {
        val s = stretch.coerceAtLeast(1f)
        return 1f / sqrt(s)
    }

    /** 选中标签显隐曲线：仅在透镜稳稳覆盖该槽位（overlap > 0.35）时柔滑浮现，未选中严格为 0。 */
    fun labelRevealFromOverlap(overlap: Float): Float {
        val raw = ((overlap.coerceIn(0f, 1f) - 0.35f) / 0.55f).coerceIn(0f, 1f)
        return smoothStep(raw)
    }

    /** 拖拽位移转连续进度：区间内 1:1 跟手，越界走双曲正切柔和橡皮筋。 */
    fun dragProgressFromDelta(
        startProgress: Float,
        deltaXPx: Float,
        slotWidthPx: Float,
        maxIndex: Int,
    ): Float {
        if (maxIndex <= 0 || slotWidthPx <= 0f) return 0f
        val raw = startProgress + deltaXPx / slotWidthPx
        val maxF = maxIndex.toFloat()
        return when {
            raw < 0f -> -(DRAG_MAX_OVERSCROLL_SLOTS * tanh(-raw / DRAG_MAX_OVERSCROLL_SLOTS))
            raw > maxF -> maxF + DRAG_MAX_OVERSCROLL_SLOTS * tanh((raw - maxF) / DRAG_MAX_OVERSCROLL_SLOTS)
            else -> raw
        }
    }

    /** 拖拽松手目标页裁决：短促轻扫超过阈值可前瞻一格，慢速松手就近吸附。 */
    fun resolveDragTargetIndex(
        dragProgress: Float,
        velocityXPxPerSec: Float,
        flingThresholdPxPerSec: Float,
        maxIndex: Int,
    ): Int {
        if (maxIndex <= 0) return 0
        val clamped = dragProgress.coerceIn(0f, maxIndex.toFloat())
        val base = clamped.roundToInt()
        return when {
            velocityXPxPerSec > flingThresholdPxPerSec ->
                min(maxIndex, floor(clamped).toInt() + 1)
            velocityXPxPerSec < -flingThresholdPxPerSec ->
                max(0, kotlin.math.ceil(clamped).toInt() - 1)
            else -> base
        }.coerceIn(0, maxIndex)
    }

    /** 等宽槽位点击命中索引（永不漂移）。 */
    fun resolveTapIndex(
        touchXInTrackPx: Float,
        slotWidthPx: Float,
        count: Int,
    ): Int {
        if (count <= 1 || slotWidthPx <= 0f) return 0
        return floor(touchXInTrackPx / slotWidthPx).toInt().coerceIn(0, count - 1)
    }
}

private const val DOCK_MAX_HORIZONTAL_SHIFT_DP = 5f
private const val DOCK_MAX_VERTICAL_FOLLOW_DP = 2.5f
private const val DOCK_VERTICAL_DAMPING_DP = 26f
private const val DOCK_MAX_HORIZONTAL_STRETCH = 0.022f
private const val DOCK_RELEASE_DAMPING = 0.65f
private const val DOCK_RELEASE_BASE_RESPONSE = 0.24f

/**
 * 底部渐隐遮罩（不可点击、不拦截触摸）：
 * - 120dp 高度内使用多段缓动停靠点从 Transparent 平滑压暗至页面背景色 95%（玻璃开启）～100%（纯色回退），
 *   让课表色块与设置页右侧绿色开关在进入悬浮底栏区域前更柔和地融入纸面；
 * - 导航栏底部安全条带保持 95%–100% 纸色收口；
 * - 关闭模糊、低版本或系统移除动画时使用更早到达不透明的纸色渐隐墙。
 */
@Composable
fun LinenBottomDockScrim(
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val glassActive = LocalGlassBackdrop.current != null &&
        LocalGlassBlurEnabled.current &&
        !reducedMotion &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // 硬件玻璃开启时，底部对称渐进模糊已由主壳兄弟层统一承接；页内源层保持 100% 原始色彩，杜绝提前洗白或二次模糊
    if (glassActive) return
    val scrimBrush = remember(colors.paper) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to colors.paper.copy(alpha = 0f),
                0.24f to colors.paper.copy(alpha = 0.42f),
                0.52f to colors.paper.copy(alpha = 0.90f),
                0.68f to colors.paper,
                1.00f to colors.paper,
            ),
        )
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(LinenCobaltSpacing.floatingDockScrimHeight)
                .background(scrimBrush),
        )
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.paper)
                .navigationBarsPadding(),
        )
    }
}

/**
 * 带悬浮底栏的一级页面滚动区底部留白（今日 / 课表 / 设置统一入口）。
 */
@Composable
fun LinenBottomDockContentSpacer(modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier
            .navigationBarsPadding()
            .height(LinenCobaltSpacing.bottomScrollClearance),
    )
}

@Composable
fun LinenFloatingTabBar(
    items: List<LinenTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onSelectWithSource: ((targetIndex: Int, fromDragRelease: Boolean) -> Unit)? = null,
    onDragTabChanged: ((Int) -> Unit)? = null,
    onDragProgressChanged: ((Float) -> Unit)? = null,
    onDragStateChanged: ((Boolean) -> Unit)? = null,
    swipePositionProvider: (() -> Float)? = null,
    isSwipeActive: Boolean = false,
    barWidth: Dp? = null,
    showBottomScrim: Boolean = true,
    onBarTopPositioned: ((Float) -> Unit)? = null,
) {
    if (items.isEmpty()) return

    val count = items.size
    val maxIndex = (count - 1).coerceAtLeast(0)
    val clampedSelected = selectedIndex.coerceIn(0, maxIndex)
    val colors = LocalLinenColors.current
    val lensPalette = remember(colors) { resolveLiquidTabLensPalette(colors) }
    val haptics = LocalLinenHaptics.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()

    val effectiveMotionSpeed = rememberEffectiveMotionSpeed()
    val reducedMotion = rememberReducedMotion()
    val glassBlurEnabled = LocalGlassBlurEnabled.current
    val useGlassSurface = LocalGlassBackdrop.current != null &&
        glassBlurEnabled &&
        !reducedMotion &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val barSpring: SpringSpec<Float> = remember(effectiveMotionSpeed) {
        LinenMotion.spatialSpring(LinenMotion.Spatial.Compact, effectiveMotionSpeed)
    }
    val microSpring: SpringSpec<Float> = remember(effectiveMotionSpeed) {
        LinenMotion.spatialSpring(LinenMotion.Spatial.Micro, effectiveMotionSpeed)
    }
    val iconBounceSpring: SpringSpec<Float> = remember(effectiveMotionSpeed) {
        spring(
            dampingRatio = 0.52f,
            stiffness = LinenMotion.responseToStiffness(
                LinenMotion.effectiveResponse(0.28f, effectiveMotionSpeed),
            ),
            visibilityThreshold = 0.002f,
        )
    }
    val iconRotateSpring: SpringSpec<Float> = remember(effectiveMotionSpeed) {
        spring(
            dampingRatio = 0.58f,
            stiffness = LinenMotion.responseToStiffness(
                LinenMotion.effectiveResponse(0.32f, effectiveMotionSpeed),
            ),
            visibilityThreshold = 0.05f,
        )
    }
    val dockShiftSpring = remember(effectiveMotionSpeed) {
        spring<Offset>(
            dampingRatio = DOCK_RELEASE_DAMPING,
            stiffness = LinenMotion.responseToStiffness(
                LinenMotion.effectiveResponse(DOCK_RELEASE_BASE_RESPONSE, effectiveMotionSpeed),
            ),
            visibilityThreshold = Offset(0.5f, 0.5f),
        )
    }
    val dockStretchSpring = remember(effectiveMotionSpeed) {
        spring<Float>(
            dampingRatio = DOCK_RELEASE_DAMPING,
            stiffness = LinenMotion.responseToStiffness(
                LinenMotion.effectiveResponse(DOCK_RELEASE_BASE_RESPONSE, effectiveMotionSpeed),
            ),
            visibilityThreshold = 0.001f,
        )
    }

    // 精简固定 3 等宽槽位：64dp × 3 = 192dp 内轨 + 左右 4dp = 200dp 外壳，高 52dp（44dp 同心透镜）
    val innerPadDp = 4.dp
    val defaultInnerWidthDp = 64.dp * count
    val minInnerWidthDp = 56.dp * count
    val innerWidthDp = barWidth?.let { (it - innerPadDp * 2).coerceAtLeast(minInnerWidthDp) } ?: defaultInnerWidthDp
    val outerWidthDp = innerWidthDp + innerPadDp * 2

    val innerPadPx = with(density) { innerPadDp.toPx() }
    val totalInnerWidthPx = with(density) { innerWidthDp.toPx() }
    val slotWidthPx = (totalInnerWidthPx / count).coerceAtLeast(1f)
    val iconBoxPx = with(density) { 20.dp.toPx() }
    val iconLabelGapPx = with(density) { 1.dp.toPx() }
    val labelRisePx = with(density) { 3.dp.toPx() }
    val iconLiftUnitPx = with(density) { 2.5.dp.toPx() }
    val flingThresholdPxPerSec = with(density) { 380.dp.toPx() }
    val tapVerticalTolerancePx = with(density) { 24.dp.toPx() }
    val tapHorizontalTolerancePx = with(density) { 10.dp.toPx() }

    val latestSelected by rememberUpdatedState(clampedSelected)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnSelectWithSource by rememberUpdatedState(onSelectWithSource)
    val latestOnDragTabChanged by rememberUpdatedState(onDragTabChanged)
    val latestOnDragProgressChanged by rememberUpdatedState(onDragProgressChanged)
    val latestOnDragStateChanged by rememberUpdatedState(onDragStateChanged)
    val latestOnBarTopPositioned by rememberUpdatedState(onBarTopPositioned)
    val latestHaptics by rememberUpdatedState(haptics)
    val latestSwipeProvider by rememberUpdatedState(swipePositionProvider)
    val latestSwipeActive by rememberUpdatedState(isSwipeActive)
    val latestMotionOff by rememberUpdatedState(reducedMotion)
    val latestBarSpring by rememberUpdatedState(barSpring)
    val latestMicroSpring by rememberUpdatedState(microSpring)
    val latestIconBounceSpring by rememberUpdatedState(iconBounceSpring)
    val latestIconRotateSpring by rememberUpdatedState(iconRotateSpring)
    val latestDockShiftSpring by rememberUpdatedState(dockShiftSpring)
    val latestDockStretchSpring by rememberUpdatedState(dockStretchSpring)

    // 单一连续物理进度源 + 透镜浮起/折射活跃度 + 差异化图标弹性微表情（X/Y 挤压回弹、轻跃上浮、阻尼旋转）
    val progress = remember { Animatable(clampedSelected.toFloat()) }
    val lensScale = remember { Animatable(1f) }
    val lensActivity = remember { Animatable(0f) }
    val delightScaleX = remember { Animatable(1f) }
    val delightScaleY = remember { Animatable(1f) }
    val delightRotation = remember { Animatable(0f) }
    val delightOffsetY = remember { Animatable(0f) }

    var isDragging by remember { mutableStateOf(false) }
    var dragOverrideActive by remember { mutableStateOf(false) }
    var dragProgressOverride by remember { mutableFloatStateOf(0f) }
    var dragVelocityDpPerSec by remember { mutableFloatStateOf(0f) }
    var lastAnimatedTarget by remember { mutableIntStateOf(clampedSelected) }
    var lastDelightedTab by remember { mutableIntStateOf(clampedSelected) }
    var delightIndex by remember { mutableIntStateOf(-1) }

    var activeTransitionJob by remember { mutableStateOf<Job?>(null) }
    var activeLensJob by remember { mutableStateOf<Job?>(null) }
    var delightJob by remember { mutableStateOf<Job?>(null) }

    var dockShift by remember { mutableStateOf(Offset.Zero) }
    var dockStretch by remember { mutableFloatStateOf(1f) }
    val dockShiftDriver = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val dockStretchDriver = remember { Animatable(1f) }
    val dockReleaseJob = remember { arrayOfNulls<Job>(1) }

    fun dispatchSelect(target: Int, fromDragRelease: Boolean) {
        val cb = latestOnSelectWithSource
        if (cb != null) cb(target, fromDragRelease) else latestOnSelect(target)
    }

    fun currentVisualProgress(): Float = when {
        dragOverrideActive -> dragProgressOverride
        !isDragging && latestSwipeActive && latestSwipeProvider != null ->
            latestSwipeProvider!!.invoke().coerceIn(0f, maxIndex.toFloat())
        else -> progress.value
    }

    fun cancelDockRelease() {
        dockReleaseJob[0]?.cancel()
        dockReleaseJob[0] = null
    }

    fun releaseDock() {
        cancelDockRelease()
        if (latestMotionOff) {
            dockShift = Offset.Zero
            dockStretch = 1f
            return
        }
        val startShift = dockShift
        val startStretch = dockStretch
        if (startShift == Offset.Zero && abs(startStretch - 1f) < 0.0005f) return
        dockReleaseJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            coroutineScope {
                launch {
                    dockShiftDriver.snapTo(startShift)
                    dockShiftDriver.animateTo(Offset.Zero, latestDockShiftSpring) { dockShift = value }
                }
                launch {
                    dockStretchDriver.snapTo(startStretch)
                    dockStretchDriver.animateTo(1f, latestDockStretchSpring) { dockStretch = value }
                }
            }
        }
    }

    fun applyDockDrag(overscrollProgress: Float, rawDy: Float) {
        cancelDockRelease()
        if (latestMotionOff) {
            dockShift = Offset.Zero
            dockStretch = 1f
            return
        }
        val clamped = overscrollProgress.coerceIn(0f, maxIndex.toFloat())
        val overscroll = overscrollProgress - clamped
        val overscrollPx = (if (isRtl) -overscroll else overscroll) * slotWidthPx
        val maxShiftX = with(density) { DOCK_MAX_HORIZONTAL_SHIFT_DP.dp.toPx() }
        val maxShiftY = with(density) { DOCK_MAX_VERTICAL_FOLLOW_DP.dp.toPx() }
        val dampingPx = with(density) { DOCK_VERTICAL_DAMPING_DP.dp.toPx() }
        val shiftX = JellyPhysics.rubberBand(overscrollPx, maxShiftX, dampingPx)
        val shiftY = JellyPhysics.rubberBand(rawDy, maxShiftY, dampingPx)
        val stretchRatio = (abs(overscroll) / FloatingTabBarMath.DRAG_MAX_OVERSCROLL_SLOTS).coerceIn(0f, 1f)
        dockShift = Offset(shiftX, shiftY)
        dockStretch = 1f + DOCK_MAX_HORIZONTAL_STRETCH * stretchRatio
    }

    fun animateLensState(targetScale: Float, targetActivity: Float) {
        activeLensJob?.cancel()
        activeLensJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (latestMotionOff) {
                lensScale.snapTo(1f)
                lensActivity.snapTo(0f)
            } else {
                coroutineScope {
                    launch { lensScale.animateTo(targetScale, latestMicroSpring) }
                    launch { lensActivity.animateTo(targetActivity, latestMicroSpring) }
                }
            }
        }
    }

    fun resetIconDelight() {
        delightJob?.cancel()
        delightJob = null
        delightIndex = -1
    }

    fun runIconDelight(index: Int, subtleHover: Boolean = false) {
        if (latestMotionOff || index !in items.indices) {
            resetIconDelight()
            return
        }
        if (!subtleHover) {
            lastDelightedTab = index
        }
        delightJob?.cancel()
        val item = items[index]
        val hasGearRotation = item.rotateDegreesOnSelect != 0f
        delightJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            when {
                subtleHover -> {
                    // 拖拽扫过槽位时的轻盈呼应脉动：各图标微抬/微弹/齿轮轻转
                    delightScaleX.snapTo(1.08f)
                    delightScaleY.snapTo(1.08f)
                    delightOffsetY.snapTo(if (index == 0) -iconLiftUnitPx * 0.6f else 0f)
                    delightRotation.snapTo(if (hasGearRotation) -22f else 0f)
                    ensureActive()
                    delightIndex = index
                    coroutineScope {
                        launch { delightScaleX.animateTo(1f, latestIconBounceSpring) }
                        launch { delightScaleY.animateTo(1f, latestIconBounceSpring) }
                        launch { delightOffsetY.animateTo(0f, latestIconBounceSpring) }
                        launch { delightRotation.animateTo(0f, latestIconRotateSpring) }
                    }
                }
                hasGearRotation -> {
                    // 设置齿轮：带自然机械微过冲的阻尼顺时针转动 + 轻弹
                    val startAngle = -(item.rotateDegreesOnSelect * 1.6f).coerceIn(36f, 56f)
                    delightScaleX.snapTo(0.88f)
                    delightScaleY.snapTo(0.88f)
                    delightOffsetY.snapTo(0f)
                    delightRotation.snapTo(startAngle)
                    ensureActive()
                    delightIndex = index
                    coroutineScope {
                        launch { delightScaleX.animateTo(1f, latestIconBounceSpring) }
                        launch { delightScaleY.animateTo(1f, latestIconBounceSpring) }
                        launch { delightRotation.animateTo(0f, latestIconRotateSpring) }
                    }
                }
                index == 0 -> {
                    // 首个 Tab 图标：先微蓄力下压 → 轻跃翻页式俏皮倾摆 → Q 弹回正
                    delightScaleX.snapTo(1.06f)
                    delightScaleY.snapTo(0.88f)
                    delightOffsetY.snapTo(-iconLiftUnitPx)
                    delightRotation.snapTo(-9f)
                    ensureActive()
                    delightIndex = index
                    coroutineScope {
                        launch { delightScaleX.animateTo(1f, latestIconBounceSpring) }
                        launch { delightScaleY.animateTo(1f, latestIconBounceSpring) }
                        launch { delightOffsetY.animateTo(0f, latestIconBounceSpring) }
                        launch { delightRotation.animateTo(0f, latestIconRotateSpring) }
                    }
                }
                else -> {
                    // 常规图标：微收蓄力 → 饱满果冻脉冲舒展回正
                    delightScaleX.snapTo(0.84f)
                    delightScaleY.snapTo(0.84f)
                    delightOffsetY.snapTo(-iconLiftUnitPx * 0.45f)
                    delightRotation.snapTo(6f)
                    ensureActive()
                    delightIndex = index
                    coroutineScope {
                        launch { delightScaleX.animateTo(1f, latestIconBounceSpring) }
                        launch { delightScaleY.animateTo(1f, latestIconBounceSpring) }
                        launch { delightOffsetY.animateTo(0f, latestIconBounceSpring) }
                        launch { delightRotation.animateTo(0f, latestIconRotateSpring) }
                    }
                }
            }
        }
    }

    fun animateToTarget(target: Int, initialVelocity: Float = 0f, runDelight: Boolean = true) {
        val clampedTarget = target.coerceIn(0, maxIndex)
        val inheritedVelocity = if (latestSwipeActive) 0f else progress.velocity
        activeTransitionJob?.cancel()
        lastAnimatedTarget = clampedTarget

        if (latestMotionOff) {
            resetIconDelight()
            lastDelightedTab = clampedTarget
            activeTransitionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                progress.snapTo(clampedTarget.toFloat())
                lensScale.snapTo(1f)
                lensActivity.snapTo(0f)
            }
            return
        }

        // 与透镜位移动画同帧并行启动图标微表情，彻底消除等弹簧收敛后再播放的滞后感
        if (runDelight) {
            runIconDelight(clampedTarget)
        } else {
            resetIconDelight()
        }

        val visualP = currentVisualProgress().coerceIn(0f, maxIndex.toFloat())
        val startVelocity = (if (initialVelocity != 0f) initialVelocity else inheritedVelocity)
            .coerceIn(-12f, 12f)
        activeTransitionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (abs(progress.value - visualP) > 0.0001f) {
                progress.snapTo(visualP)
            }
            progress.animateTo(
                targetValue = clampedTarget.toFloat(),
                animationSpec = latestBarSpring,
                initialVelocity = startVelocity,
            )
        }
    }

    fun selectTab(index: Int, fromDragRelease: Boolean = false) {
        val target = index.coerceIn(0, maxIndex)
        val visual = currentVisualProgress().coerceIn(0f, maxIndex.toFloat())
        val isSwitch = target != latestSelected
        if (!isSwitch) {
            if (abs(visual - target) < 0.01f) return
            if (activeTransitionJob?.isActive == true) return
        }
        latestHaptics.tick()
        animateToTarget(target, runDelight = isSwitch)
        dispatchSelect(target, fromDragRelease)
    }

    // 外部切页（如手滑页面或深链）引起选中页变化时，立即同步触发图标动画不滞后
    LaunchedEffect(clampedSelected) {
        if (!isDragging && clampedSelected != lastDelightedTab) {
            runIconDelight(clampedSelected)
        }
    }

    LaunchedEffect(clampedSelected, isDragging, isSwipeActive) {
        if (isDragging || isSwipeActive) return@LaunchedEffect
        val pagerEndPos = latestSwipeProvider?.invoke()?.coerceIn(0f, maxIndex.toFloat())
        if (activeTransitionJob?.isActive != true && pagerEndPos != null && abs(progress.value - pagerEndPos) > 0.001f) {
            progress.snapTo(pagerEndPos)
        }
        if (clampedSelected != lastAnimatedTarget && activeTransitionJob?.isActive != true) {
            animateToTarget(clampedSelected, runDelight = clampedSelected != lastDelightedTab)
        } else if (activeTransitionJob?.isActive != true && abs(progress.value - clampedSelected) > 0.001f) {
            if (pagerEndPos != null && abs(pagerEndPos - clampedSelected) > 0.01f) return@LaunchedEffect
            if (latestMotionOff) {
                progress.snapTo(clampedSelected.toFloat())
            } else {
                progress.animateTo(clampedSelected.toFloat(), latestBarSpring)
            }
        }
    }

    val dockTopSpecularBrush = remember(colors.isDark) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to Color.White.copy(alpha = if (colors.isDark) 0.14f else 0.55f),
                0.35f to Color.Transparent,
                1.00f to Color.Transparent,
            ),
        )
    }

    val progressProvider: () -> Float = { currentVisualProgress() }
    val lensScaleProvider: () -> Float = { lensScale.value }
    val lensActivityProvider: () -> Float = {
        val velBoost = if (latestMotionOff) 0f else (abs(currentVelocityDpPerSec(isDragging, dragVelocityDpPerSec, latestSwipeActive, progress.velocity, slotWidthPx, density.density)) / 420f).coerceIn(0f, 0.7f)
        max(lensActivity.value, velBoost).coerceIn(0f, 1f)
    }
    val stretchProvider: () -> Float = {
        if (latestMotionOff) {
            1f
        } else {
            val v = currentVelocityDpPerSec(isDragging, dragVelocityDpPerSec, latestSwipeActive, progress.velocity, slotWidthPx, density.density)
            FloatingTabBarMath.capsuleStretch(v)
        }
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (showBottomScrim) {
            LinenBottomDockScrim(modifier = Modifier.align(Alignment.BottomCenter))
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = LinenCobaltSpacing.floatingDockBottomMargin)
                .width(outerWidthDp)
                .height(LinenCobaltSpacing.bottomNavHeight)
                .graphicsLayer {
                    if (reducedMotion) return@graphicsLayer
                    translationX = dockShift.x
                    translationY = dockShift.y
                    val stretch = dockStretch.coerceAtLeast(0.5f)
                    scaleX = stretch
                    scaleY = 1f / sqrt(stretch)
                }
                .then(
                    if (useGlassSurface) {
                        Modifier.linenGlassSurface(
                            shape = CircleShape,
                            preset = LinenGlassPreset.FLOATING_DOCK,
                            elevation = if (colors.isDark) 10.dp else 12.dp,
                            extraOffsetProvider = { dockShift },
                            shadowAmbientColor = if (colors.isDark) Color.Black.copy(alpha = 0.28f) else colors.shadowTint.copy(alpha = 0.038f),
                            shadowSpotColor = if (colors.isDark) Color.Black.copy(alpha = 0.36f) else colors.shadowTint.copy(alpha = 0.072f),
                        )
                    } else {
                        Modifier
                            .shadow(
                                elevation = 8.dp,
                                shape = CircleShape,
                                clip = false,
                                ambientColor = if (colors.isDark) Color.Black.copy(alpha = 0.26f) else Color.Black.copy(alpha = 0.035f),
                                spotColor = if (colors.isDark) Color.Black.copy(alpha = 0.34f) else Color.Black.copy(alpha = 0.075f),
                            )
                            .background(
                                colors.tabBarSurfaceTop.copy(alpha = if (colors.isDark) 0.98f else 1f),
                                CircleShape,
                            )
                    },
                )
                .then(
                    if (!colors.isDark && useGlassSurface) {
                        // 浅色玻璃托盘极微白玉凹槽衬底，把悬浮透镜柔和托起
                        Modifier.background(colors.shadowTint.copy(alpha = 0.018f), CircleShape)
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (useGlassSurface) {
                        // 实时玻璃态由 FLOATING_DOCK 光学发丝边 + AGSL 亮源聚光主导，避免多层边框叠加变厚或发灰
                        Modifier
                    } else {
                        Modifier.border(
                            width = 0.5.dp,
                            color = if (colors.isDark) {
                                Color.White.copy(alpha = 0.07f)
                            } else {
                                Color.Black.copy(alpha = 0.065f)
                            },
                            shape = CircleShape,
                        )
                    },
                )
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        latestOnBarTopPositioned?.invoke(coords.boundsInRoot().top)
                    }
                }
                .pointerInput(count, innerPadPx, slotWidthPx, isRtl) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId = down.id
                        val downPos = down.position
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, downPos)

                        var dragging = false
                        var completedCleanly = false
                        var verticallyMoved = false
                        var lastPos = downPos
                        var lastMove = downPos
                        var lastMoveTime = down.uptimeMillis
                        var dragStartProgress = currentVisualProgress().coerceIn(0f, maxIndex.toFloat())
                        var dragStartX = downPos.x
                        var dragStartVisualIndex = dragStartProgress.roundToInt().coerceIn(0, maxIndex)
                        var lastDragProgress = dragStartProgress
                        var lastPreviewIndex = dragStartVisualIndex

                        animateLensState(targetScale = 0.975f, targetActivity = 0.45f)
                        dragVelocityDpPerSec = 0f

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } > 1) break
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                lastPos = change.position
                                velocityTracker.addPosition(change.uptimeMillis, change.position)

                                if (!change.pressed) {
                                    completedCleanly = true
                                    break
                                }

                                val dx = change.position.x - downPos.x
                                val dy = change.position.y - downPos.y
                                if (!dragging && abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.2f) {
                                    verticallyMoved = true
                                    break
                                }
                                if (!dragging && abs(dx) > touchSlop) {
                                    dragging = true
                                    cancelDockRelease()
                                    dockShift = Offset.Zero
                                    dockStretch = 1f
                                    latestOnDragStateChanged?.invoke(true)
                                    activeTransitionJob?.cancel()
                                    resetIconDelight()
                                    val startVisual = currentVisualProgress().coerceIn(0f, maxIndex.toFloat())
                                    dragStartProgress = startVisual
                                    dragStartVisualIndex = startVisual.roundToInt().coerceIn(0, maxIndex)
                                    dragStartX = change.position.x
                                    lastDragProgress = startVisual
                                    dragProgressOverride = startVisual
                                    dragOverrideActive = true
                                    isDragging = true
                                    lastPreviewIndex = dragStartVisualIndex
                                    latestOnDragProgressChanged?.invoke(startVisual)
                                    animateLensState(targetScale = 1.065f, targetActivity = 1f)
                                    change.consume()
                                }

                                if (dragging) {
                                    change.consume()
                                    val dt = (change.uptimeMillis - lastMoveTime).coerceAtLeast(1L)
                                    val rawVel = ((change.position.x - lastMove.x) * 1000f / dt) / density.density
                                    val logicalVel = if (isRtl) -rawVel else rawVel
                                    dragVelocityDpPerSec = lerp(dragVelocityDpPerSec, logicalVel, 0.35f)
                                    lastMove = change.position
                                    lastMoveTime = change.uptimeMillis

                                    val logicalDeltaX = if (isRtl) -(change.position.x - dragStartX) else (change.position.x - dragStartX)
                                    val nextProgress = FloatingTabBarMath.dragProgressFromDelta(
                                        startProgress = dragStartProgress,
                                        deltaXPx = logicalDeltaX,
                                        slotWidthPx = slotWidthPx,
                                        maxIndex = maxIndex,
                                    )
                                    lastDragProgress = nextProgress
                                    dragProgressOverride = nextProgress
                                    applyDockDrag(nextProgress, dy)
                                    latestOnDragProgressChanged?.invoke(nextProgress)

                                    val previewIndex = nextProgress.coerceIn(0f, maxIndex.toFloat()).roundToInt()
                                    if (previewIndex != lastPreviewIndex) {
                                        lastPreviewIndex = previewIndex
                                        lastAnimatedTarget = previewIndex
                                        latestHaptics.tick()
                                        runIconDelight(previewIndex, subtleHover = true)
                                        latestOnDragTabChanged?.invoke(previewIndex)
                                    }
                                }
                            }
                        } finally {
                            if (dragging) {
                                val rawVx = velocityTracker.calculateVelocity().x
                                val vx = if (isRtl) -rawVx else rawVx
                                val finalTarget = if (completedCleanly) {
                                    FloatingTabBarMath.resolveDragTargetIndex(
                                        dragProgress = lastDragProgress,
                                        velocityXPxPerSec = vx,
                                        flingThresholdPxPerSec = flingThresholdPxPerSec,
                                        maxIndex = maxIndex,
                                    )
                                } else {
                                    dragStartVisualIndex
                                }
                                if (completedCleanly && finalTarget != lastPreviewIndex) {
                                    latestHaptics.tick()
                                }
                                latestOnDragProgressChanged?.invoke(lastDragProgress)
                                val rawProgress = lastDragProgress
                                val didSwitch = completedCleanly && finalTarget != dragStartVisualIndex

                                isDragging = false
                                latestOnDragStateChanged?.invoke(false)
                                dragVelocityDpPerSec = 0f
                                animateLensState(targetScale = 1f, targetActivity = 0f)
                                releaseDock()
                                activeTransitionJob?.cancel()

                                // 拖拽松手：立即同步启动目标图标动画，同时透镜自带真实手势初速度平滑吸附目标槽，
                                // 主页面则由父级通过 Pager 完整切页动画滑入目标页，零回跳、零滞后。
                                if (didSwitch) {
                                    runIconDelight(finalTarget)
                                }
                                if (latestMotionOff) {
                                    activeTransitionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        progress.snapTo(finalTarget.toFloat())
                                        dragOverrideActive = false
                                    }
                                } else {
                                    activeTransitionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        progress.snapTo(rawProgress)
                                        dragOverrideActive = false
                                        progress.animateTo(
                                            targetValue = finalTarget.toFloat(),
                                            animationSpec = latestBarSpring,
                                            initialVelocity = (vx / slotWidthPx).coerceIn(-15f, 15f),
                                        )
                                    }
                                }
                                lastAnimatedTarget = finalTarget
                                dispatchSelect(finalTarget, fromDragRelease = true)
                            } else if (completedCleanly) {
                                animateLensState(targetScale = 1f, targetActivity = 0f)
                                releaseDock()
                                val inVertical = lastPos.y >= -tapVerticalTolerancePx &&
                                    lastPos.y <= size.height + tapVerticalTolerancePx
                                val inHorizontal = lastPos.x >= -tapHorizontalTolerancePx &&
                                    lastPos.x <= size.width + tapHorizontalTolerancePx
                                if (!verticallyMoved && inVertical && inHorizontal) {
                                    val hitIndex = FloatingTabBarMath.resolveTapIndex(
                                        touchXInTrackPx = FloatingTabBarMath.toTrackX(
                                            rawTrackXPx = lastPos.x - innerPadPx,
                                            totalInnerWidthPx = totalInnerWidthPx,
                                            isRtl = isRtl,
                                        ),
                                        slotWidthPx = slotWidthPx,
                                        count = count,
                                    )
                                    selectTab(hitIndex)
                                }
                            } else {
                                animateLensState(targetScale = 1f, targetActivity = 0f)
                                releaseDock()
                            }
                        }
                    }
                }
                .padding(innerPadDp),
        ) {
            LiquidTabBarContentLayer(
                items = items,
                selectedIndex = clampedSelected,
                isRtl = isRtl,
                useGlassSurface = useGlassSurface,
                isDark = colors.isDark,
                slotWidthPx = slotWidthPx,
                innerPadPx = innerPadPx,
                iconBoxPx = iconBoxPx,
                iconLabelGapPx = iconLabelGapPx,
                labelRisePx = labelRisePx,
                palette = lensPalette,
                progressProvider = progressProvider,
                stretchProvider = stretchProvider,
                lensScaleProvider = lensScaleProvider,
                lensActivityProvider = lensActivityProvider,
                delightIndexProvider = { delightIndex },
                delightScaleXProvider = { delightScaleX.value },
                delightScaleYProvider = { delightScaleY.value },
                delightOffsetYProvider = { delightOffsetY.value },
                delightRotationProvider = { delightRotation.value },
                onTabClick = { index -> selectTab(index) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun currentVelocityDpPerSec(
    isDragging: Boolean,
    dragVelocityDpPerSec: Float,
    isSwipeActive: Boolean,
    progressVelocity: Float,
    slotWidthPx: Float,
    density: Float,
): Float = when {
    isDragging -> dragVelocityDpPerSec
    isSwipeActive -> 0f
    else -> (progressVelocity * slotWidthPx) / density
}

@Composable
private fun LiquidTabBarContentLayer(
    items: List<LinenTabItem>,
    selectedIndex: Int,
    isRtl: Boolean,
    useGlassSurface: Boolean,
    isDark: Boolean,
    slotWidthPx: Float,
    innerPadPx: Float,
    iconBoxPx: Float,
    iconLabelGapPx: Float,
    labelRisePx: Float,
    palette: LiquidTabLensPalette,
    progressProvider: () -> Float,
    stretchProvider: () -> Float,
    lensScaleProvider: () -> Float,
    lensActivityProvider: () -> Float,
    delightIndexProvider: () -> Int,
    delightScaleXProvider: () -> Float,
    delightScaleYProvider: () -> Float,
    delightOffsetYProvider: () -> Float,
    delightRotationProvider: () -> Float,
    onTabClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = items.size
    val displayFontFamily = DisplayFontFamily
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val maxLabelWidthPx = (slotWidthPx - with(density) { 8.dp.toPx() }).roundToInt().coerceAtLeast(1)
    val labelLayouts = remember(items, displayFontFamily, density.density, density.fontScale, maxLabelWidthPx) {
        val style = TextStyle(
            fontFamily = displayFontFamily,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.1.sp,
        )
        items.map { item ->
            textMeasurer.measure(
                text = item.label,
                style = style,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = maxLabelWidthPx),
            )
        }
    }
    val outlinePainters = items.map { key(it.icon) { rememberVectorPainter(it.icon) } }
    val filledPainters = items.map { key(it.selectedIcon) { rememberVectorPainter(it.selectedIcon) } }
    val tintCache = remember(count) { Array(count) { TabIconTintCache() } }

    Layout(
        modifier = modifier.drawWithCache {
            onDrawBehind {
                if (count == 0) return@onDrawBehind
                val logicalP = progressProvider().coerceIn(0f, (count - 1).toFloat())
                val visualP = FloatingTabBarMath.visualProgress(logicalP, count, isRtl)
                val geometry = FloatingTabBarMath.computeEqualSlotGeometry(
                    progress = visualP,
                    count = count,
                    slotWidthPx = slotWidthPx,
                )
                val stretchX = stretchProvider().coerceAtLeast(1f)
                val pressScale = lensScaleProvider().coerceAtLeast(0.5f)
                val scaleX = (stretchX * pressScale).coerceAtLeast(0.5f)
                val scaleY = (FloatingTabBarMath.capsuleSquish(stretchX) * pressScale).coerceAtLeast(0.5f)

                val lensH = size.height
                val pillBounds = FloatingTabBarMath.computeClampedPillBounds(
                    lensCenterPx = geometry.lensCenterPx,
                    lensWidthPx = geometry.lensWidthPx,
                    trackWidthPx = size.width,
                    trackHeightPx = lensH,
                    scaleX = scaleX,
                    scaleY = scaleY,
                )
                val cornerR = pillBounds.heightPx * 0.5f

                // 1. 极简柔和纯色同心胶囊滑块（玻璃模式下叠加顶部晶质光泽与 45° 菲涅尔高光棱）
                val indicatorColor = lerpColor(
                    palette.indicatorFill,
                    palette.indicatorActiveFill,
                    lensActivityProvider().coerceIn(0f, 1f),
                )
                val pillTopLeft = Offset(pillBounds.leftPx, pillBounds.topPx)
                val pillSize = Size(pillBounds.widthPx, pillBounds.heightPx)
                val pillCorner = CornerRadius(cornerR, cornerR)
                drawRoundRect(
                    color = indicatorColor,
                    topLeft = pillTopLeft,
                    size = pillSize,
                    cornerRadius = pillCorner,
                )
                if (useGlassSurface) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color.White.copy(alpha = if (isDark) 0.045f else 0.36f),
                                0.65f to Color.Transparent,
                                1.00f to Color.Transparent,
                            ),
                            startY = pillBounds.topPx,
                            endY = pillBounds.bottomPx,
                        ),
                        topLeft = pillTopLeft,
                        size = pillSize,
                        cornerRadius = pillCorner,
                    )
                    val rimWidthPx = (if (isDark) 0.55.dp else 0.65.dp).toPx()
                    val halfRim = rimWidthPx * 0.5f
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colorStops = if (isDark) {
                                arrayOf(
                                    0.00f to Color.White.copy(alpha = 0.22f),
                                    0.50f to Color.White.copy(alpha = 0.03f),
                                    1.00f to Color.White.copy(alpha = 0.11f),
                                )
                            } else {
                                arrayOf(
                                    0.00f to Color.White.copy(alpha = 0.82f),
                                    0.50f to Color.White.copy(alpha = 0.12f),
                                    1.00f to Color.White.copy(alpha = 0.48f),
                                )
                            },
                            start = pillTopLeft,
                            end = Offset(pillBounds.rightPx, pillBounds.bottomPx),
                        ),
                        topLeft = Offset(pillBounds.leftPx + halfRim, pillBounds.topPx + halfRim),
                        size = Size(
                            (pillBounds.widthPx - rimWidthPx).coerceAtLeast(0f),
                            (pillBounds.heightPx - rimWidthPx).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius(
                            (cornerR - halfRim).coerceAtLeast(0f),
                            (cornerR - halfRim).coerceAtLeast(0f),
                        ),
                        style = Stroke(width = rimWidthPx),
                    )
                }

                // 2. 固定等宽槽位的精简排版：未选中仅居中显示图标，选中态图标柔和上抬并浮出精致小标签
                val pillLeft = pillBounds.leftPx
                val pillRight = pillBounds.rightPx
                val delightTarget = delightIndexProvider()
                val delightScaleXVal = delightScaleXProvider()
                val delightScaleYVal = delightScaleYProvider()
                val delightOffsetYVal = delightOffsetYProvider()
                val delightRotVal = delightRotationProvider()

                for (i in 0 until count) {
                    val slot = geometry.slots[FloatingTabBarMath.visualSlotIndex(i, count, isRtl)]
                    val layout = labelLayouts[i]
                    val overlap = FloatingTabBarMath.itemOverlapRatio(
                        itemCenterX = slot.centerPx,
                        itemHalfWidthPx = iconBoxPx * 0.65f,
                        lensLeftPx = pillLeft,
                        lensRightPx = pillRight,
                    )
                    val blend = FloatingTabBarMath.smoothStep(overlap)
                    val labelReveal = FloatingTabBarMath.labelRevealFromOverlap(overlap)
                    val fgColor = lerpColor(palette.inactiveContent, palette.activeContent, blend)

                    val selectedIconScale = 0.90f
                    val selectedGroupH = iconBoxPx * selectedIconScale + iconLabelGapPx + layout.size.height
                    val unselectedIconTop = (lensH - iconBoxPx) * 0.5f
                    val selectedIconTop = (lensH - selectedGroupH) * 0.5f - iconBoxPx * (1f - selectedIconScale) * 0.5f
                    val iconTop = lerp(unselectedIconTop, selectedIconTop, blend)

                    val isDelight = i == delightTarget
                    val baseIconScale = items[i].iconScale * lerp(1f, selectedIconScale, blend)
                    val iconScaleX = baseIconScale * (if (isDelight) delightScaleXVal.coerceAtLeast(0.5f) else 1f)
                    val iconScaleY = baseIconScale * (if (isDelight) delightScaleYVal.coerceAtLeast(0.5f) else 1f)
                    val offsetY = if (isDelight) delightOffsetYVal else 0f
                    val rot = if (isDelight) delightRotVal else 0f
                    val iconLeft = slot.centerPx - iconBoxPx * 0.5f

                    val itemAlpha = lerp(0.76f, 1f, blend)
                    val resolvedFilter = tintCache[i].resolve(fgColor)
                    drawTabIcon(
                        painter = outlinePainters[i],
                        colorFilter = resolvedFilter,
                        alpha = (1f - blend) * itemAlpha,
                        left = iconLeft,
                        top = iconTop,
                        boxSize = iconBoxPx,
                        scaleX = iconScaleX,
                        scaleY = iconScaleY,
                        rotationDegrees = rot,
                        translationY = offsetY,
                    )
                    drawTabIcon(
                        painter = filledPainters[i],
                        colorFilter = resolvedFilter,
                        alpha = blend * itemAlpha,
                        left = iconLeft,
                        top = iconTop,
                        boxSize = iconBoxPx,
                        scaleX = iconScaleX,
                        scaleY = iconScaleY,
                        rotationDegrees = rot,
                        translationY = offsetY,
                    )

                    // 仅选中项在透镜内浮现小标签，未选中项严格不绘制文字
                    if (labelReveal > 0.01f) {
                        val labelLeft = slot.centerPx - layout.size.width * 0.5f
                        val settledLabelTop = (lensH - selectedGroupH) * 0.5f +
                            iconBoxPx * selectedIconScale + iconLabelGapPx
                        val labelTop = settledLabelTop + (1f - labelReveal) * labelRisePx
                        drawText(
                            textLayoutResult = layout,
                            color = palette.activeContent,
                            topLeft = Offset(labelLeft, labelTop),
                            alpha = labelReveal,
                        )
                    }
                }
            }
        },
        content = {
            items.forEachIndexed { index, item ->
                Box(
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = item.label
                        role = Role.Tab
                        selected = index == selectedIndex
                        onClick(label = item.label) {
                            onTabClick(index)
                            true
                        }
                    },
                )
            }
        },
    ) { measurables, constraints ->
        val totalW = constraints.maxWidth
        val totalH = constraints.maxHeight
        val semanticH = (totalH + innerPadPx * 2f).roundToInt()
        val semanticTop = -innerPadPx.roundToInt()
        val slotWInt = slotWidthPx.roundToInt().coerceAtLeast(1)
        val placeables = measurables.map { m ->
            m.measure(Constraints.fixed(slotWInt, semanticH))
        }
        layout(totalW, totalH) {
            var x = 0
            for (p in placeables) {
                p.placeRelative(x, semanticTop)
                x += p.width
            }
        }
    }
}

private class TabIconTintCache {
    private var lastColor: Color = Color.Unspecified
    private var cachedFilter: ColorFilter? = null

    fun resolve(color: Color): ColorFilter {
        val existing = cachedFilter
        if (existing != null && lastColor == color) return existing
        return ColorFilter.tint(color).also {
            lastColor = color
            cachedFilter = it
        }
    }
}

private fun DrawScope.drawTabIcon(
    painter: VectorPainter,
    colorFilter: ColorFilter,
    alpha: Float,
    left: Float,
    top: Float,
    boxSize: Float,
    scaleX: Float,
    scaleY: Float,
    rotationDegrees: Float,
    translationY: Float,
) {
    if (alpha <= 0.01f) return
    withTransform({
        translate(left, top)
        translate(boxSize * 0.5f, boxSize * 0.5f + translationY)
        rotate(rotationDegrees, pivot = Offset.Zero)
        scale(scaleX, scaleY, pivot = Offset.Zero)
        translate(-boxSize * 0.5f, -boxSize * 0.5f)
    }) {
        with(painter) {
            draw(
                size = Size(boxSize, boxSize),
                alpha = alpha,
                colorFilter = colorFilter,
            )
        }
    }
}
