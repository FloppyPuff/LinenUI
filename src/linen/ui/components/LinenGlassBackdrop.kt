package linen.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalReducedMotion
import linen.ui.theme.shadowCompatibleShape
import kotlin.math.roundToInt


/** 滚动期全屏源层离屏重录的最小间隔（约 60Hz，跳过 120Hz 隔帧）；静止态不受限。 */
internal const val GLASS_SOURCE_SCROLL_MIN_INTERVAL_NANOS: Long = 12_000_000L

/**
 * 玻璃面本地离屏模糊层采样倍率：
 * - 大面积玻璃面（顶栏/抽屉/弹窗）采用 `0.25×` 降采样，单通大半径高斯模糊开销极低；
 * - 小面积悬浮透镜胶囊（底栏/圆钮/返回胶囊）采用 `0.45×` 采样，保证 AGSL 边缘凸透镜折射线条细腻锐利。
 */
internal const val GLASS_SURFACE_RECORD_DOWNSCALE: Float = 0.25f
internal const val GLASS_LENS_RECORD_DOWNSCALE: Float = 0.45f

/** 全局实时背景模糊总开关（默认开启，API 31+ 走硬件 RenderEffect；低版本或关闭态平滑回退纯色材质）。 */
val LocalGlassBlurEnabled = staticCompositionLocalOf { true }

/** 全站玻璃按钮材质总开关（默认开启；关闭时所有按钮、步进钮与悬浮胶囊平滑切回原版实体卵石组件）。 */
val LocalGlassButtonsEnabled = staticCompositionLocalOf { true }

/** 当前作用域内可供兄弟浮层采样的硬件背景模糊源（严禁子孙节点递归自采）。 */
val LocalGlassBackdrop = compositionLocalOf<LinenGlassBackdropState?> { null }

/**
 * 3-Tab 主壳活跃滚动状态上报器：
 * 让底部悬浮胶囊 Dock 在任意 Tab 页面纵向滚动时，以纯绘制阶段 Snapshot 读取实现 120Hz 实时重录与模糊，零重组。
 */
@Stable
class MainGlassScrollTracker {
    private val states = mutableStateListOf<ScrollState?>()

    fun register(tabIndex: Int, scrollState: ScrollState) {
        if (tabIndex < 0) return
        while (states.size <= tabIndex) {
            states.add(null)
        }
        if (states[tabIndex] !== scrollState) {
            states[tabIndex] = scrollState
        }
    }

    fun readScrollValue(tabIndex: Int): Int {
        return states.getOrNull(tabIndex)?.value ?: 0
    }

    fun isScrolling(tabIndex: Int): Boolean {
        return states.getOrNull(tabIndex)?.isScrollInProgress == true
    }
}

val LocalMainGlassScrollTracker = compositionLocalOf<MainGlassScrollTracker?> { null }

/**
 * 液态毛玻璃预设档位：
 * - [blurRadiusDp] 为全分辨率等效高斯标准差（`sigma`，内部按 `0.25×` 离屏录制并等比缩放模糊半径，兼顾奶油级柔化与 120Hz 性能）；
 * - 顶栏与底栏禁用左上白色反光斑（避免浅色暖纸底左上角发白），仅悬浮圆角胶囊/弹窗保留镜面光晕。
 */
enum class LinenGlassPreset(
    val blurRadiusDp: Dp,
    val overscanDp: Dp,
    val lightTopAlpha: Float,
    val lightBottomAlpha: Float,
    val darkTopAlpha: Float,
    val darkBottomAlpha: Float,
    val lightSheenAlpha: Float,
    val darkSheenAlpha: Float,
    val drawSpecularRim: Boolean,
    val drawTopRim: Boolean = false,
    val enableLensRefraction: Boolean = false,
) {
    /**
     * 底部悬浮液态玻璃 Dock：高半径奶油模糊（30dp 彻底融化字形）+ 高透白玉/深黑底染 +
     * API 33+ 边缘凸透镜真实背景折射、微色散与亮源触发玻璃棱边聚光。
     */
    FLOATING_DOCK(
        blurRadiusDp = 44.dp,
        overscanDp = 38.dp,
        lightTopAlpha = 0.34f,
        lightBottomAlpha = 0.28f,
        darkTopAlpha = 0.42f,
        darkBottomAlpha = 0.52f,
        lightSheenAlpha = 0.18f,
        darkSheenAlpha = 0.055f,
        drawSpecularRim = true,
        enableLensRefraction = true,
    ),
    /** 悬浮回正胶囊（回到今日 / 回到本周）：轻盈通透液态折射胶囊。 */
    FLOATING_CAPSULE(
        blurRadiusDp = 40.dp,
        overscanDp = 34.dp,
        lightTopAlpha = 0.34f,
        lightBottomAlpha = 0.28f,
        darkTopAlpha = 0.44f,
        darkBottomAlpha = 0.54f,
        lightSheenAlpha = 0.20f,
        darkSheenAlpha = 0.06f,
        drawSpecularRim = true,
        enableLensRefraction = true,
    ),
    /** 顶部圆钮 / 聚合操作胶囊：细腻卵石液态玻璃折射质感。 */
    PEBBLE_BUTTON(
        blurRadiusDp = 40.dp,
        overscanDp = 34.dp,
        lightTopAlpha = 0.34f,
        lightBottomAlpha = 0.28f,
        darkTopAlpha = 0.44f,
        darkBottomAlpha = 0.54f,
        lightSheenAlpha = 0.20f,
        darkSheenAlpha = 0.06f,
        drawSpecularRim = true,
        enableLensRefraction = true,
    ),
    /**
     * 高对比主操作液态玻璃按钮（顶栏「保存/应用」与底部常驻主 CTA）：
     * - 保持高可读锚点浓度（浅色曜石黑 0.78→0.84 / 深色珍珠白 0.82→0.76），文字对比度 > 11:1；
     * - 同时开启 API 33+ 边缘凸透镜折射与 45° 发丝玻璃高光环，底层滚动内容划过时泛出克制暗流光影。
     */
    ANCHOR_BUTTON(
        blurRadiusDp = 34.dp,
        overscanDp = 30.dp,
        lightTopAlpha = 0.78f,
        lightBottomAlpha = 0.84f,
        darkTopAlpha = 0.82f,
        darkBottomAlpha = 0.76f,
        lightSheenAlpha = 0.16f,
        darkSheenAlpha = 0.10f,
        drawSpecularRim = true,
        enableLensRefraction = true,
    ),
    /** 顶部吸顶/悬浮栏：ColorOS / iOS 级 48dp 奶油毛玻璃，彻底融化底层字形并温柔透出课卡色雾。 */
    TOP_BAR(
        blurRadiusDp = 48.dp,
        overscanDp = 40.dp,
        lightTopAlpha = 0.34f,
        lightBottomAlpha = 0.25f,
        darkTopAlpha = 0.38f,
        darkBottomAlpha = 0.28f,
        lightSheenAlpha = 0f,
        darkSheenAlpha = 0f,
        drawSpecularRim = false,
    ),
    /** 详情/编辑页底部常驻操作栏：大半径奶油虚化，内容滑入后柔和晕染。 */
    BOTTOM_BAR(
        blurRadiusDp = 46.dp,
        overscanDp = 38.dp,
        lightTopAlpha = 0.25f,
        lightBottomAlpha = 0.36f,
        darkTopAlpha = 0.30f,
        darkBottomAlpha = 0.42f,
        lightSheenAlpha = 0f,
        darkSheenAlpha = 0f,
        drawSpecularRim = false,
        drawTopRim = false,
    ),
    /** 底部抽屉面板：52dp 强奶油高斯模糊 + 清晰顶部高光边，兼顾丰富透色与表单高可读性。 */
    SHEET(
        blurRadiusDp = 52.dp,
        overscanDp = 42.dp,
        lightTopAlpha = 0.38f,
        lightBottomAlpha = 0.48f,
        darkTopAlpha = 0.40f,
        darkBottomAlpha = 0.52f,
        lightSheenAlpha = 0.14f,
        darkSheenAlpha = 0.08f,
        drawSpecularRim = false,
        drawTopRim = true,
    ),
    /** 模态对话框卡片：52dp 饱满奶油磨砂玻璃 + 双重光学微描边。 */
    DIALOG(
        blurRadiusDp = 52.dp,
        overscanDp = 42.dp,
        lightTopAlpha = 0.42f,
        lightBottomAlpha = 0.52f,
        darkTopAlpha = 0.44f,
        darkBottomAlpha = 0.54f,
        lightSheenAlpha = 0.16f,
        darkSheenAlpha = 0.09f,
        drawSpecularRim = true,
    ),
    /** 悬浮提示 Toast 胶囊：高反差反色磨砂液态玻璃。 */
    TOAST(
        blurRadiusDp = 34.dp,
        overscanDp = 30.dp,
        lightTopAlpha = 0.62f,
        lightBottomAlpha = 0.54f,
        darkTopAlpha = 0.66f,
        darkBottomAlpha = 0.58f,
        lightSheenAlpha = 0.16f,
        darkSheenAlpha = 0.09f,
        drawSpecularRim = true,
        enableLensRefraction = true,
    ),
}

/**
 * 半分辨率离屏模糊层的纯几何参数：
 * - [paddedWidthPx] / [paddedHeightPx] 为含邻域过采样的逻辑像素尺寸；
 * - [halfWidthPx] / [halfHeightPx] 为 `downscale` 后的录制层整数像素尺寸。
 */
internal data class GlassBlurLayerGeometry(
    val paddedWidthPx: Float,
    val paddedHeightPx: Float,
    val halfWidthPx: Int,
    val halfHeightPx: Int,
)

/** 计算半分辨率离屏模糊层的录制尺寸（供 `linenGlassSurface` / `linenGlassScrim` 共用，纯函数可单测）。 */
internal fun computeGlassBlurLayerGeometry(
    widthPx: Float,
    heightPx: Float,
    overscanPx: Float,
    downscale: Float,
    minHalfPx: Int,
): GlassBlurLayerGeometry {
    val safeWidth = if (widthPx.isFinite()) widthPx.coerceAtLeast(0f) else 0f
    val safeHeight = if (heightPx.isFinite()) heightPx.coerceAtLeast(0f) else 0f
    val safeOverscan = if (overscanPx.isFinite()) overscanPx.coerceAtLeast(0f) else 0f
    val safeDownscale = if (downscale.isFinite()) downscale.coerceAtLeast(0.01f) else 0.25f
    val paddedWidthPx = (safeWidth + safeOverscan * 2f).coerceAtLeast(2f)
    val paddedHeightPx = (safeHeight + safeOverscan * 2f).coerceAtLeast(2f)
    val minHalf = minHalfPx.coerceAtLeast(1)
    val halfWidthPx = (paddedWidthPx * safeDownscale).roundToInt().coerceAtLeast(minHalf)
    val halfHeightPx = (paddedHeightPx * safeDownscale).roundToInt().coerceAtLeast(minHalf)
    return GlassBlurLayerGeometry(
        paddedWidthPx = paddedWidthPx,
        paddedHeightPx = paddedHeightPx,
        halfWidthPx = halfWidthPx,
        halfHeightPx = halfHeightPx,
    )
}

/**
 * 滚动期的源层录制节流判定：仅在底层明确滚动时把全屏离屏重录降到约 60Hz（跳过 120Hz 隔帧），
 * 静止 / 惯性刚结束的下一帧必须强制刷新一次，保证毛玻璃与长按上下文截帧拿到最终画面。
 */
internal fun shouldThrottleGlassSourceRecord(
    activeScrolling: Boolean,
    lastRecordNanos: Long,
    nowNanos: Long,
    minIntervalNanos: Long,
): Boolean {
    if (!activeScrolling) return false
    if (lastRecordNanos <= 0L || minIntervalNanos <= 0L) return false
    val elapsed = nowNanos - lastRecordNanos
    return elapsed in 0 until minIntervalNanos
}

/** 半分辨率模糊半径换算：按 `downscale` 等比缩小，并钳制在 [minPx]..[maxPx] 安全区间。 */
internal fun glassHalfResBlurRadiusPx(
    blurRadiusPx: Float,
    downscale: Float,
    minPx: Float,
    maxPx: Float,
): Float {
    if (!blurRadiusPx.isFinite() || !downscale.isFinite()) return minPx
    val minBound = minPx.coerceAtLeast(0.5f)
    val maxBound = maxPx.coerceAtLeast(minBound)
    val scaled = blurRadiusPx * downscale
    if (scaled.isNaN()) return minBound
    return scaled.coerceIn(minBound, maxBound)
}

/**
 * 消费者模糊层重录跳过判定（纯函数可单测）：
 * 仅当源层至少已录过一帧（`sourceVersion > 0`），且版本号、相对坐标（取整像素）、录制尺寸、
 * 托底画布色及 RenderEffect 引用均完全一致时才跳过 `GraphicsLayer.record(...)`，直接复用上一帧 GPU 缓存。
 */
internal class GlassLayerRecordCache {
    private var hasRecorded: Boolean = false
    private var lastSourceVersion: Long = -1L
    private var lastRelX: Int = Int.MIN_VALUE
    private var lastRelY: Int = Int.MIN_VALUE
    private var lastWidthPx: Int = -1
    private var lastHeightPx: Int = -1
    private var lastPaperColor: Color = Color.Unspecified
    private var lastEffect: Any? = null

    fun needsRecord(
        sourceVersion: Long,
        relX: Float,
        relY: Float,
        widthPx: Int,
        heightPx: Int,
        paperColor: Color,
        effect: Any?,
    ): Boolean {
        if (!hasRecorded || sourceVersion <= 0L) return true
        val qX = if (relX.isFinite()) relX.roundToInt() else return true
        val qY = if (relY.isFinite()) relY.roundToInt() else return true
        return lastSourceVersion != sourceVersion ||
            lastRelX != qX ||
            lastRelY != qY ||
            lastWidthPx != widthPx ||
            lastHeightPx != heightPx ||
            lastPaperColor != paperColor ||
            lastEffect !== effect
    }

    fun markRecorded(
        sourceVersion: Long,
        relX: Float,
        relY: Float,
        widthPx: Int,
        heightPx: Int,
        paperColor: Color,
        effect: Any?,
    ) {
        if (!relX.isFinite() || !relY.isFinite()) {
            hasRecorded = false
            return
        }
        hasRecorded = true
        lastSourceVersion = sourceVersion
        lastRelX = relX.roundToInt()
        lastRelY = relY.roundToInt()
        lastWidthPx = widthPx
        lastHeightPx = heightPx
        lastPaperColor = paperColor
        lastEffect = effect
    }

    fun reset() {
        hasRecorded = false
        lastSourceVersion = -1L
        lastEffect = null
    }
}

/**
 * 兄弟层硬件模糊背景源状态：
 * - [sourceLayer] 记录被模糊的滚动内容层；
 * - [invalidationProvider] 在绘制期读取底层滚动/翻页 Snapshot 值，确保滚动每帧同步失效重录源层与毛玻璃层（零重组）；
 * - [isRecordingSource] 重入防呆锁：若误将采样节点挂进源层子树，直接跳过采样防止 Android 17 / Vulkan 自引用崩溃；
 * - [isPaused] 在全屏二级页覆盖期暂停子层录制，零后台空转开销。
 */
@Stable
class LinenGlassBackdropState(
    val sourceLayer: GraphicsLayer,
) {
    var sourcePositionInRoot: Offset = Offset.Zero
        internal set
    var sourceCoords: LayoutCoordinates? = null
        internal set
    var hasRecordedContent: Boolean by mutableStateOf(false)
        internal set
    var sourceVersion: Long by mutableLongStateOf(0L)
        internal set
    var isRecordingSource: Boolean = false
        internal set
    var isPaused: Boolean by mutableStateOf(false)
    var invalidationProvider: () -> Int = { 0 }
    /** 底层滚动状态提供器：用于在 120Hz 连续滚动期对全屏源层录制做隔帧节流（绘制期读取，零重组）。 */
    var activeScrollProvider: (() -> Boolean)? = null
    internal var lastRecordNanos: Long = 0L
        private set

    fun recordAndDraw(scope: ContentDrawScope) {
        if (isRecordingSource || scope.size.width < 1f || scope.size.height < 1f) {
            scope.drawContent()
            return
        }
        isRecordingSource = true
        try {
            with(scope) {
                sourceLayer.record {
                    scope.drawContent()
                }
            }
            hasRecordedContent = true
            sourceVersion += 1L
            lastRecordNanos = System.nanoTime()
        } finally {
            isRecordingSource = false
        }
        scope.drawLayer(sourceLayer)
    }
}

@Composable
fun rememberLinenGlassBackdropState(
    externalLayer: GraphicsLayer? = null,
): LinenGlassBackdropState {
    val ownedLayer = if (externalLayer == null) rememberGraphicsLayer() else null
    val activeLayer = externalLayer ?: ownedLayer!!
    return remember(activeLayer) { LinenGlassBackdropState(activeLayer) }
}

/**
 * 将当前容器标记为硬件模糊背景源（现代 `ModifierNodeElement`，零 `composed {}` 子组合）。
 * 当未启用模糊或硬件不支持时直接透传绘制，零额外离屏录制。
 */
fun Modifier.linenGlassSource(
    state: LinenGlassBackdropState,
): Modifier = this then LinenGlassSourceElement(state)

private data class LinenGlassSourceElement(
    val state: LinenGlassBackdropState,
) : ModifierNodeElement<LinenGlassSourceNode>() {
    override fun create(): LinenGlassSourceNode = LinenGlassSourceNode(state)
    override fun update(node: LinenGlassSourceNode) {
        node.updateState(state)
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "linenGlassSource"
    }
}

private class LinenGlassSourceNode(
    private var state: LinenGlassBackdropState,
) : Modifier.Node(), GlobalPositionAwareModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {

    fun updateState(newState: LinenGlassBackdropState) {
        if (state !== newState) {
            state = newState
            invalidateDraw()
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            state.sourceCoords = coordinates
            state.sourcePositionInRoot = coordinates.positionInRoot()
        }
    }

    override fun ContentDrawScope.draw() {
        val blurEnabled = currentValueOf(LocalGlassBlurEnabled)
        val reducedMotion = currentValueOf(LocalReducedMotion)
        val shouldRecord = blurEnabled && !reducedMotion && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (!shouldRecord) {
            drawContent()
            return
        }
        // 在绘制期读取滚动/翻页 Snapshot 键，确保子滚动容器滑动时本源层逐帧重录（零重组）
        state.invalidationProvider()
        val scrolling = state.activeScrollProvider?.invoke() == true
        if (state.isPaused) {
            drawContent()
        } else if (
            state.hasRecordedContent &&
            shouldThrottleGlassSourceRecord(
                activeScrolling = scrolling,
                lastRecordNanos = state.lastRecordNanos,
                nowNanos = System.nanoTime(),
                minIntervalNanos = GLASS_SOURCE_SCROLL_MIN_INTERVAL_NANOS,
            )
        ) {
            // 跳过本帧离屏重录，直接绘内容到屏幕，毛玻璃沿用上一帧源层（肉眼无差）
            drawContent()
        } else {
            state.recordAndDraw(this)
        }
    }
}

/**
 * 沿布局祖先链判定采样节点是否误嵌套于源层子树内（防止构造 Vulkan RenderNode 环导致 Native Crash）。
 */
internal fun isDescendantOfGlassSource(
    targetCoords: LayoutCoordinates?,
    sourceCoords: LayoutCoordinates?,
): Boolean {
    if (targetCoords == null || sourceCoords == null || !targetCoords.isAttached || !sourceCoords.isAttached) {
        return false
    }
    var cur: LayoutCoordinates? = targetCoords
    var depth = 0
    while (cur != null && depth < 96) {
        if (cur === sourceCoords) return true
        cur = cur.parentLayoutCoordinates
        depth += 1
    }
    return false
}
