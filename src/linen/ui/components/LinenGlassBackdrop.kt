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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion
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
 * 让底部悬浮胶囊 Dock 在任意 Tab（今日 / 课表 / 设置）纵向滚动时，以纯绘制阶段 Snapshot 读取实现 120Hz 实时重录与模糊，零重组。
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
        lightTopAlpha = 0.28f,
        lightBottomAlpha = 0.25f,
        darkTopAlpha = 0.28f,
        darkBottomAlpha = 0.38f,
        lightSheenAlpha = 0.14f,
        darkSheenAlpha = 0.015f,
        drawSpecularRim = true,
        enableLensRefraction = true,
    ),
    /** 悬浮回正胶囊（回到今日 / 回到本周）：轻盈通透液态折射胶囊。 */
    FLOATING_CAPSULE(
        blurRadiusDp = 40.dp,
        overscanDp = 34.dp,
        lightTopAlpha = 0.28f,
        lightBottomAlpha = 0.25f,
        darkTopAlpha = 0.42f,
        darkBottomAlpha = 0.50f,
        lightSheenAlpha = 0.16f,
        darkSheenAlpha = 0.025f,
        drawSpecularRim = true,
        enableLensRefraction = true,
    ),
    /** 顶部圆钮 / 聚合操作胶囊：细腻卵石液态玻璃折射质感。 */
    PEBBLE_BUTTON(
        blurRadiusDp = 40.dp,
        overscanDp = 34.dp,
        lightTopAlpha = 0.28f,
        lightBottomAlpha = 0.25f,
        darkTopAlpha = 0.40f,
        darkBottomAlpha = 0.48f,
        lightSheenAlpha = 0.16f,
        darkSheenAlpha = 0.025f,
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
    val safeWidth = widthPx.coerceAtLeast(0f)
    val safeHeight = heightPx.coerceAtLeast(0f)
    val safeOverscan = overscanPx.coerceAtLeast(0f)
    val paddedWidthPx = (safeWidth + safeOverscan * 2f).coerceAtLeast(2f)
    val paddedHeightPx = (safeHeight + safeOverscan * 2f).coerceAtLeast(2f)
    val minHalf = minHalfPx.coerceAtLeast(1)
    val halfWidthPx = (paddedWidthPx * downscale).roundToInt().coerceAtLeast(minHalf)
    val halfHeightPx = (paddedHeightPx * downscale).roundToInt().coerceAtLeast(minHalf)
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
    var hasRecordedContent: Boolean = false
        internal set
    var sourceVersion: Long = 0L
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
 * 将当前容器标记为硬件模糊背景源（仅挂在被遮挡的底层内容容器上，供同级兄弟浮层采样）。
 * 当未启用模糊或硬件不支持时直接透传绘制，零额外离屏录制。
 */
fun Modifier.linenGlassSource(
    state: LinenGlassBackdropState,
): Modifier = composed {
    val blurEnabled = LocalGlassBlurEnabled.current
    val reducedMotion = rememberReducedMotion()
    val shouldRecord = blurEnabled && !reducedMotion && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                state.sourceCoords = coords
                state.sourcePositionInRoot = coords.positionInRoot()
            }
        }
        .then(
            if (shouldRecord) {
                Modifier.drawWithCache {
                    onDrawWithContent {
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
            } else {
                Modifier
            },
        )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private const val SYSTEM_OPTICAL_GLASS_AGSL = """
uniform shader backdrop;
uniform float uIsDark;

float hashGrain(float2 p) {
    return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);
}

half4 main(float2 fragCoord) {
    half4 src = backdrop.eval(fragCoord);
    // 1. 近似线性光域处理，避免 sRGB 混合暗边灰缝
    float3 lin = max(float3(src.rgb), float3(0.0));
    lin = lin * lin;

    // 2. 系统级 Vibrancy 中间调饱和度提纯（浅色 1.66x，深色 1.74x）
    float luma = dot(lin, float3(0.2126, 0.7152, 0.0722));
    float sat = mix(1.66, 1.74, uIsDark);
    float3 vib = mix(float3(luma), lin, sat);

    // 3. iOS / ColorOS 标志性亮度区间压限（减少浅色白雾洗色，让强模糊色晕真实透出；深色零抬灰）
    float3 lightToned = mix(float3(0.09), float3(1.0), clamp(vib * 1.04, 0.0, 1.0));
    float3 darkToned = clamp(vib * 0.80, 0.0, 0.74);
    float3 toned = mix(lightToned, darkToned, uIsDark);

    // 4. 回到显示空间并注入极细微高频磨砂颗粒消除 8-bit 渐变条带
    float3 srgb = sqrt(max(toned, float3(0.0)));
    float grain = (hashGrain(fragCoord) - 0.5) * mix(0.014, 0.010, uIsDark);
    float3 finalRgb = clamp(srgb + float3(grain), 0.0, 1.0);
    return half4(finalRgb, 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private const val LIQUID_REFRACTION_GLASS_AGSL = """
uniform shader backdrop;
uniform float2 uCenter;
uniform float2 uHalfBox;
uniform float uRadius;
uniform float uRimWidth;
uniform float uRefractPx;
uniform float uIsDark;

float hashGrain(float2 p) {
    return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);
}

float sdCapsule(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord - uCenter;
    float r = min(uRadius, min(uHalfBox.x, uHalfBox.y));
    float d = sdCapsule(p, uHalfBox, r);
    float inset = max(-d, 0.0);

    // 精确解析胶囊外法线：上下直边垂直折射，左右圆弧径向弯曲折射
    float2 q = abs(p) - uHalfBox + float2(r);
    float2 gradAbs = (max(q.x, q.y) > 0.0)
        ? normalize(max(q, 0.0) + float2(0.0001))
        : ((q.x > q.y) ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 signP = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
    float2 normal = gradAbs * signP;

    // 仅在玻璃边缘曲面肩部做凸透镜折射位移与极克制 RGB 三通道色散
    float rimCurve = exp(-inset / max(uRimWidth, 1.0));
    float bend = rimCurve * rimCurve;
    float2 offset = -normal * (bend * uRefractPx);

    float rCh = backdrop.eval(fragCoord + offset * 1.15).r;
    float gCh = backdrop.eval(fragCoord + offset).g;
    float bCh = backdrop.eval(fragCoord + offset * 0.85).b;

    // 与全站同源的系统级线性光 Vibrancy + 亮度压限
    float3 lin = max(float3(rCh, gCh, bCh), float3(0.0));
    lin = lin * lin;
    float luma = dot(lin, float3(0.2126, 0.7152, 0.0722));
    float sat = mix(1.68, 1.78, uIsDark);
    float3 vib = mix(float3(luma), lin, sat);

    float3 lightToned = mix(float3(0.08), float3(1.0), clamp(vib * 1.05, 0.0, 1.0));
    float3 darkToned = clamp(vib * 0.78, 0.0, 0.72);
    float3 toned = mix(lightToned, darkToned, uIsDark);
    float3 srgb = sqrt(max(toned, float3(0.0)));

    // 仅在极细外边缘呈现玻璃曲面菲涅尔高光丝线，并由底层局部亮度触发光学棱边聚光（caustic rim）；
    // 纯黑背景下保持克制细丝，绝不泛白发灰，亮色卡片滑过边缘时自然点亮玻璃棱边。
    float edgeHair = pow(rimCurve, 3.8);
    float localGlow = clamp(sqrt(luma) * 1.15, 0.0, 1.0);
    float topFresnel = pow(clamp(dot(normal, float2(-0.14, -0.99)), 0.0, 1.0), 1.9) * edgeHair;
    float botFresnel = pow(clamp(dot(normal, float2(0.14, 0.99)), 0.0, 1.0), 2.2) * edgeHair;
    float causticBoost = 1.0 + localGlow * mix(0.60, 1.45, uIsDark);
    float sheen = (topFresnel * mix(0.24, 0.14, uIsDark) + botFresnel * mix(0.09, 0.07, uIsDark)) * causticBoost;
    srgb = clamp(srgb + float3(sheen), 0.0, 1.0);

    float grain = (hashGrain(fragCoord) - 0.5) * mix(0.012, 0.008, uIsDark);
    return half4(clamp(srgb + float3(grain), 0.0, 1.0), 1.0);
}
"""

/** 渐进式边缘模糊方向：顶部向下自然羽化（顶栏）或底部向上自然羽化（底栏边缘）。 */
enum class ProgressiveGlassEdge {
    TOP,
    BOTTOM,
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private const val PROGRESSIVE_OPTICAL_GLASS_AGSL = """
uniform shader backdrop;
uniform float uIsDark;
uniform float uStartY;
uniform float uEndY;
uniform float uCurvePow;
uniform float uVibrancyWeight;

float hashGrain(float2 p) {
    return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);
}

half4 main(float2 fragCoord) {
    float span = uEndY - uStartY;
    float rawT = (abs(span) > 0.001) ? ((fragCoord.y - uStartY) / span) : 1.0;
    float t = clamp(rawT, 0.0, 1.0);
    float sm = t * t * (3.0 - 2.0 * t);
    float mask = pow(sm, uCurvePow);
    if (mask <= 0.002) {
        return half4(0.0);
    }

    half4 src = backdrop.eval(fragCoord);
    float3 lin = max(float3(src.rgb), float3(0.0));
    lin = lin * lin;

    float luma = dot(lin, float3(0.2126, 0.7152, 0.0722));
    float sat = mix(1.0, mix(1.68, 1.74, uIsDark), uVibrancyWeight);
    float3 vib = mix(float3(luma), lin, sat);

    float3 lightToned = mix(
        lin,
        mix(float3(0.06), float3(1.0), clamp(vib * 1.03, 0.0, 1.0)),
        uVibrancyWeight
    );
    float3 darkToned = mix(
        lin,
        clamp(vib * 0.82, 0.0, 0.76),
        uVibrancyWeight
    );
    float3 toned = mix(lightToned, darkToned, uIsDark);

    float3 srgb = sqrt(max(toned, float3(0.0)));
    float grain = (hashGrain(fragCoord) - 0.5) * mix(0.012, 0.008, uIsDark) * uVibrancyWeight;
    float3 finalRgb = clamp(srgb + float3(grain), 0.0, 1.0);
    // Skia / AGSL RuntimeShader 输出使用预乘 Alpha，免去额外 saveLayer 与 DstIn 遮罩
    return half4(finalRgb * mask, mask);
}
"""

/** 渐进式边缘模糊阶层用的硬件 RenderEffect 缓存，避免每帧重复构造 RuntimeShader。 */
private class ProgressiveGlassEffectCache {
    private var lastRadiusPx: Float = -1f
    private var lastDark: Boolean? = null
    private var lastStartY: Int = Int.MIN_VALUE
    private var lastEndY: Int = Int.MIN_VALUE
    private var lastCurvePow: Int = -1
    private var lastVib: Int = -1
    private var cached: RenderEffect? = null

    fun resolve(
        radiusPx: Float,
        isDark: Boolean,
        startY: Float,
        endY: Float,
        curvePow: Float,
        vibrancyWeight: Float,
    ): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radiusPx < 0.5f) return null
        val qRadius = (radiusPx * 4f).roundToInt() / 4f
        val qStart = startY.roundToInt()
        val qEnd = endY.roundToInt()
        val qCurve = (curvePow * 100f).roundToInt()
        val qVib = (vibrancyWeight * 100f).roundToInt()
        val existing = cached
        if (
            existing != null &&
            lastRadiusPx == qRadius &&
            lastDark == isDark &&
            lastStartY == qStart &&
            lastEndY == qEnd &&
            lastCurvePow == qCurve &&
            lastVib == qVib
        ) {
            return existing
        }
        val blur = AndroidRenderEffect.createBlurEffect(
            qRadius,
            qRadius,
            Shader.TileMode.CLAMP,
        )
        val built: RenderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val agsl = runCatching {
                val shader = RuntimeShader(PROGRESSIVE_OPTICAL_GLASS_AGSL)
                shader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
                shader.setFloatUniform("uStartY", startY)
                shader.setFloatUniform("uEndY", endY)
                shader.setFloatUniform("uCurvePow", curvePow)
                shader.setFloatUniform("uVibrancyWeight", vibrancyWeight)
                AndroidRenderEffect.createChainEffect(
                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "backdrop"),
                    blur,
                )
            }.getOrNull()
            (agsl ?: blur).asComposeRenderEffect()
        } else {
            val matrix = ColorMatrix().apply {
                setSaturation(if (isDark) 1.48f else 1.42f)
            }
            AndroidRenderEffect.createColorFilterEffect(
                ColorMatrixColorFilter(matrix),
                blur,
            ).asComposeRenderEffect()
        }
        lastRadiusPx = qRadius
        lastDark = isDark
        lastStartY = qStart
        lastEndY = qEnd
        lastCurvePow = qCurve
        lastVib = qVib
        cached = built
        return built
    }
}

/**
 * 计算渐进式边缘模糊两阶垂直羽化区间的纯函数（单位：局部离屏像素坐标）：
 * - 当传入有效 [featherHeightPx]（> 0）时，核心顶栏/底栏区（`0 .. total - feather`）全程保持 100% 奶油满模糊，
 *   仅在末端的物理羽化带内执行两阶平滑过渡，彻底杜绝高顶栏（今日页含日历条、外观页含预览卡）内容穿透标题/日历的穿帮；
 * - 未传或过小时自动按总高度安全比例退化。
 */
internal data class ProgressiveStageRange(
    val midStartY: Float,
    val midEndY: Float,
    val deepStartY: Float,
    val deepEndY: Float,
)

internal fun computeProgressiveStageRange(
    edge: ProgressiveGlassEdge,
    visibleHeightPx: Float,
    insetPx: Float,
    featherHeightPx: Float = 0f,
): ProgressiveStageRange {
    val h = visibleHeightPx.coerceAtLeast(4f)
    val effectiveFeather = if (featherHeightPx > 0f) {
        featherHeightPx.coerceIn(4f, h * 0.85f)
    } else {
        (h * 0.50f).coerceAtLeast(4f)
    }
    return when (edge) {
        ProgressiveGlassEdge.TOP -> {
            val bottomY = insetPx + h
            val coreBottomY = (bottomY - effectiveFeather).coerceAtLeast(insetPx + 2f)
            // 阶层 1（柔焦）：从最底沿 0% 起步，向上覆盖 75% 羽化带即达 100% 柔焦
            val midEnd = (bottomY - effectiveFeather * 0.75f).coerceAtLeast(insetPx + 1f)
            // 阶层 2（奶油全糊）：从羽化带底部 20% 处接力，到达核心顶栏底沿（coreBottomY）时 100% 满糊，彻底保护日历/标题不穿帮
            val deepStart = (bottomY - effectiveFeather * 0.18f).coerceAtLeast(coreBottomY + 2f)
            val deepEnd = (coreBottomY - effectiveFeather * 0.12f).coerceAtLeast(insetPx)
            ProgressiveStageRange(
                midStartY = bottomY,
                midEndY = midEnd,
                deepStartY = deepStart,
                deepEndY = deepEnd,
            )
        }
        ProgressiveGlassEdge.BOTTOM -> {
            val topY = insetPx
            val coreTopY = (topY + effectiveFeather).coerceAtMost(insetPx + h - 2f)
            val midEnd = (topY + effectiveFeather * 0.75f).coerceAtMost(insetPx + h - 1f)
            val deepStart = (topY + effectiveFeather * 0.18f).coerceAtMost(coreTopY - 2f)
            val deepEnd = (coreTopY + effectiveFeather * 0.12f).coerceAtMost(insetPx + h)
            ProgressiveStageRange(
                midStartY = topY,
                midEndY = midEnd,
                deepStartY = deepStart,
                deepEndY = deepEnd,
            )
        }
    }
}

/**
 * 缓存每个玻璃浮层的硬件 `RenderEffect`（高半径奶油高斯模糊 + API 33+ AGSL 光学/折射后处理单通链式执行，零逐帧分配）。
 */
private class GlassRenderEffectCache {
    private var lastRadiusPx: Float = -1f
    private var lastDark: Boolean? = null
    private var lastLensRefraction: Boolean = false
    private var lastBoxW: Int = -1
    private var lastBoxH: Int = -1
    private var lastInsetPx: Int = -1
    private var lastRimWidthPx: Float = -1f
    private var lastRefractPx: Float = -1f
    private var cached: RenderEffect? = null

    fun resolve(
        radiusPx: Float,
        isDark: Boolean,
        enableLensRefraction: Boolean = false,
        boxWidthPx: Float = 0f,
        boxHeightPx: Float = 0f,
        insetPx: Float = 0f,
        rimWidthPx: Float = 0f,
        refractPx: Float = 0f,
    ): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radiusPx < 0.5f) return null
        val qRadius = (radiusPx * 4f).roundToInt() / 4f
        val qBoxW = if (enableLensRefraction) boxWidthPx.roundToInt() else 0
        val qBoxH = if (enableLensRefraction) boxHeightPx.roundToInt() else 0
        val qInset = if (enableLensRefraction) insetPx.roundToInt() else 0
        val qRim = if (enableLensRefraction) (rimWidthPx * 4f).roundToInt() / 4f else 0f
        val qRefract = if (enableLensRefraction) (refractPx * 4f).roundToInt() / 4f else 0f
        val existing = cached
        if (
            existing != null &&
            lastRadiusPx == qRadius &&
            lastDark == isDark &&
            lastLensRefraction == enableLensRefraction &&
            lastBoxW == qBoxW &&
            lastBoxH == qBoxH &&
            lastInsetPx == qInset &&
            lastRimWidthPx == qRim &&
            lastRefractPx == qRefract
        ) {
            return existing
        }
        val created = createHardwareGlassEffect(
            radiusPx = qRadius,
            isDark = isDark,
            enableLensRefraction = enableLensRefraction,
            boxWidthPx = boxWidthPx,
            boxHeightPx = boxHeightPx,
            insetPx = insetPx,
            rimWidthPx = rimWidthPx,
            refractPx = refractPx,
        )
        lastRadiusPx = qRadius
        lastDark = isDark
        lastLensRefraction = enableLensRefraction
        lastBoxW = qBoxW
        lastBoxH = qBoxH
        lastInsetPx = qInset
        lastRimWidthPx = qRim
        lastRefractPx = qRefract
        cached = created
        return created
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun createHardwareGlassEffect(
    radiusPx: Float,
    isDark: Boolean,
    enableLensRefraction: Boolean,
    boxWidthPx: Float,
    boxHeightPx: Float,
    insetPx: Float,
    rimWidthPx: Float,
    refractPx: Float,
): RenderEffect {
    val blur = AndroidRenderEffect.createBlurEffect(
        radiusPx,
        radiusPx,
        Shader.TileMode.CLAMP,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val agslEffect = runCatching {
            if (enableLensRefraction && boxWidthPx > 4f && boxHeightPx > 4f) {
                val shader = RuntimeShader(LIQUID_REFRACTION_GLASS_AGSL)
                val halfW = boxWidthPx * 0.5f
                val halfH = boxHeightPx * 0.5f
                shader.setFloatUniform("uCenter", insetPx + halfW, insetPx + halfH)
                shader.setFloatUniform("uHalfBox", halfW, halfH)
                shader.setFloatUniform("uRadius", minOf(halfW, halfH))
                shader.setFloatUniform("uRimWidth", rimWidthPx.coerceAtLeast(1.5f))
                shader.setFloatUniform("uRefractPx", refractPx.coerceAtLeast(0f))
                shader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
                AndroidRenderEffect.createChainEffect(
                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "backdrop"),
                    blur,
                )
            } else {
                val shader = RuntimeShader(SYSTEM_OPTICAL_GLASS_AGSL)
                shader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
                AndroidRenderEffect.createChainEffect(
                    AndroidRenderEffect.createRuntimeShaderEffect(shader, "backdrop"),
                    blur,
                )
            }
        }.getOrNull()
        if (agslEffect != null) {
            return agslEffect.asComposeRenderEffect()
        }
    }
    // API 31–32 或异常兜底：硬件模糊 + 高饱和 Vibrancy 矩阵
    val matrix = ColorMatrix().apply {
        setSaturation(if (isDark) 1.56f else 1.48f)
    }
    val vibrancy = AndroidRenderEffect.createColorFilterEffect(
        ColorMatrixColorFilter(matrix),
        blur,
    )
    return vibrancy.asComposeRenderEffect()
}

/**
 * 实时液态毛玻璃表面修饰符（双轨引擎实时轨道）：
 * - Android 12+ 且开启背景模糊且处于非减弱动态效果态时，从同级兄弟 [backdrop] 采样局部区域（含 `overscanDp` 邻域过采样防黑边），
 *   经硬件 GPU 链式高斯模糊 + Vibrancy 渲染，叠加中性毛玻璃底染、左上柔光与 45° 镜面高光描边；
 * - 低版本、关闭开关、无兄弟源或处于录制重入态时，自动零开销回退至纯平/轻半透兜底表面。
 */
fun Modifier.linenGlassSurface(
    shape: Shape,
    preset: LinenGlassPreset,
    backdrop: LinenGlassBackdropState? = null,
    elevation: Dp = 0.dp,
    tintColor: Color? = null,
    extraOffsetProvider: () -> Offset = { Offset.Zero },
    activeAlphaProvider: () -> Float = { 1f },
    shadowAmbientColor: Color? = null,
    shadowSpotColor: Color? = null,
): Modifier = composed {
    val colors = LocalLinenColors.current
    val blurEnabled = LocalGlassBlurEnabled.current
    val reducedMotion = rememberReducedMotion()
    val resolvedBackdrop = backdrop ?: LocalGlassBackdrop.current
    val hardwareReady = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        blurEnabled &&
        !reducedMotion &&
        resolvedBackdrop != null &&
        !resolvedBackdrop.isPaused

    val isDark = colors.isDark
    val localBlurLayer = if (hardwareReady) rememberGraphicsLayer() else null
    val effectCache = remember { GlassRenderEffectCache() }
    val targetPosHolder = remember { arrayOf(Offset.Zero) }
    val targetCoordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }

    val baseTint = tintColor ?: when (preset) {
        LinenGlassPreset.TOP_BAR,
        LinenGlassPreset.BOTTOM_BAR,
        LinenGlassPreset.SHEET,
        -> colors.paper
        LinenGlassPreset.DIALOG -> colors.card
        LinenGlassPreset.TOAST -> if (isDark) Color(0xFFF6F7FB) else Color(0xFF14161D)
        LinenGlassPreset.FLOATING_DOCK -> if (isDark) {
            lerpColor(colors.paper, colors.tabBarSurfaceTop, 0.55f)
        } else {
            colors.tabBarSurfaceTop
        }
        LinenGlassPreset.FLOATING_CAPSULE -> if (isDark) {
            lerpColor(colors.paper, colors.elevatedIslandTop, 0.55f)
        } else {
            colors.elevatedIslandTop
        }
        LinenGlassPreset.PEBBLE_BUTTON -> if (isDark) {
            lerpColor(colors.paper, colors.floatingIslandTop, 0.55f)
        } else {
            colors.floatingIslandTop
        }
        LinenGlassPreset.ANCHOR_BUTTON -> if (isDark) {
            colors.anchorGradTop
        } else {
            colors.obsidian
        }
    }

    val topAlpha = if (hardwareReady) {
        if (isDark) preset.darkTopAlpha else preset.lightTopAlpha
    } else {
        when (preset) {
            LinenGlassPreset.TOP_BAR,
            LinenGlassPreset.BOTTOM_BAR,
            LinenGlassPreset.SHEET,
            LinenGlassPreset.DIALOG,
            -> 1f
            else -> if (isDark) 0.94f else 0.98f
        }
    }
    val bottomAlpha = if (hardwareReady) {
        if (isDark) preset.darkBottomAlpha else preset.lightBottomAlpha
    } else {
        topAlpha
    }

    val fillBrush = remember(baseTint, topAlpha, bottomAlpha) {
        Brush.verticalGradient(
            listOf(
                baseTint.copy(alpha = topAlpha),
                baseTint.copy(alpha = bottomAlpha),
            ),
        )
    }
    val sheenStart = Color.White.copy(alpha = if (isDark) preset.darkSheenAlpha else preset.lightSheenAlpha)
    val drawLightOuterBevel = !isDark && preset.drawSpecularRim && preset != LinenGlassPreset.ANCHOR_BUTTON
    val shadowShape = shape.shadowCompatibleShape()

    var mod: Modifier = this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            targetCoordsHolder[0] = coords
            targetPosHolder[0] = coords.positionInRoot()
        }
    }

    if (elevation > 0.dp) {
        val ambient = shadowAmbientColor
            ?: if (isDark) Color.Black.copy(alpha = 0.30f) else colors.shadowTint.copy(alpha = 0.095f)
        val spot = shadowSpotColor
            ?: if (isDark) Color.Black.copy(alpha = 0.42f) else colors.shadowTint.copy(alpha = 0.145f)
        mod = mod.shadow(
            elevation = elevation,
            shape = shadowShape,
            clip = false,
            ambientColor = ambient,
            spotColor = spot,
        )
    }

    mod
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val blurPx = preset.blurRadiusDp.toPx()
            val overscanPx = preset.overscanDp.toPx()
            val sheenBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to sheenStart,
                    0.46f to Color.Transparent,
                    1.00f to Color.Transparent,
                ),
                start = Offset.Zero,
                end = Offset(size.width * 0.85f, size.height),
            )
            val rimStroke = Stroke(width = (if (isDark) 0.75f else 1.4f).dp.toPx())
            val outerBevelStroke = Stroke(width = 0.85.dp.toPx())
            val lightOuterBevelBrush = if (drawLightOuterBevel) {
                val base = colors.shadowTint
                val boost = if (hardwareReady) 1f else 0.92f
                Brush.verticalGradient(
                    0.00f to base.copy(alpha = 0.11f * boost),
                    0.50f to base.copy(alpha = 0.155f * boost),
                    1.00f to base.copy(alpha = 0.22f * boost),
                )
            } else {
                null
            }
            val rimBrush = if (isDark) {
                Brush.verticalGradient(
                    0.00f to Color.White.copy(alpha = if (preset == LinenGlassPreset.FLOATING_DOCK) 0.28f else 0.20f),
                    0.22f to Color.White.copy(alpha = 0.05f),
                    0.78f to Color.White.copy(alpha = 0.03f),
                    1.00f to Color.White.copy(alpha = if (preset == LinenGlassPreset.FLOATING_DOCK) 0.15f else 0.09f),
                )
            } else {
                // 浅色内侧顶光反射：聚焦上沿与左上角，绝不抹掉最外缘的暗调折边轮廓
                Brush.verticalGradient(
                    0.00f to Color.White.copy(alpha = 0.86f),
                    0.34f to Color.White.copy(alpha = 0.26f),
                    0.72f to Color.Transparent,
                    1.00f to Color.White.copy(alpha = 0.22f),
                )
            }

            onDrawBehind {
                val intensity = activeAlphaProvider().coerceIn(0f, 1f)
                if (intensity <= 0.005f) return@onDrawBehind

                val bd = resolvedBackdrop
                if (
                    localBlurLayer != null &&
                    bd != null &&
                    bd.hasRecordedContent &&
                    !bd.isRecordingSource &&
                    !bd.isPaused &&
                    size.width >= 2f &&
                    size.height >= 2f
                ) {
                    // 与源层共享同一滚动/翻页 Snapshot 键：底层滑动每帧同步触发本玻璃层实时重绘模糊
                    bd.invalidationProvider()
                    val useLensRefraction = preset.enableLensRefraction &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    val downscale = if (useLensRefraction) {
                        GLASS_LENS_RECORD_DOWNSCALE
                    } else {
                        GLASS_SURFACE_RECORD_DOWNSCALE
                    }
                    val halfBlurPx = glassHalfResBlurRadiusPx(
                        blurRadiusPx = blurPx,
                        downscale = downscale,
                        minPx = 8f,
                        maxPx = 84f,
                    )
                    val effect = effectCache.resolve(
                        radiusPx = halfBlurPx,
                        isDark = isDark,
                        enableLensRefraction = useLensRefraction,
                        boxWidthPx = size.width * downscale,
                        boxHeightPx = size.height * downscale,
                        insetPx = overscanPx * downscale,
                        rimWidthPx = 9.5.dp.toPx() * downscale,
                        refractPx = 8.0.dp.toPx() * downscale,
                    )
                    if (effect != null) {
                        val geometry = computeGlassBlurLayerGeometry(
                            widthPx = size.width,
                            heightPx = size.height,
                            overscanPx = overscanPx,
                            downscale = downscale,
                            minHalfPx = 2,
                        )
                        val paddedWidthPx = geometry.paddedWidthPx
                        val paddedHeightPx = geometry.paddedHeightPx
                        val halfW = geometry.halfWidthPx
                        val halfH = geometry.halfHeightPx
                        val extra = extraOffsetProvider()
                        val srcCoords = bd.sourceCoords
                        val dstCoords = targetCoordsHolder[0]
                        val relPos = if (
                            srcCoords != null &&
                            dstCoords != null &&
                            srcCoords.isAttached &&
                            dstCoords.isAttached
                        ) {
                            runCatching { srcCoords.localPositionOf(dstCoords, Offset.Zero) }
                            .getOrElse { targetPosHolder[0] - bd.sourcePositionInRoot }
                        } else {
                            targetPosHolder[0] - bd.sourcePositionInRoot
                        }
                        val relX = relPos.x + extra.x
                        val relY = relPos.y + extra.y

                        localBlurLayer.clip = true
                        localBlurLayer.renderEffect = effect
                        localBlurLayer.alpha = intensity
                        localBlurLayer.record(size = IntSize(halfW, halfH)) {
                            // 关键：先铺 100% 不透明画布色托底，彻底阻断下方锐利未模糊兄弟层透过透明像素串出
                            drawRect(colors.paper)
                            scale(scaleX = downscale, scaleY = downscale, pivot = Offset.Zero) {
                                translate(left = -(relX - overscanPx), top = -(relY - overscanPx)) {
                                    drawLayer(bd.sourceLayer)
                                }
                            }
                        }
                        translate(left = -overscanPx, top = -overscanPx) {
                            scale(
                                scaleX = paddedWidthPx / halfW.toFloat(),
                                scaleY = paddedHeightPx / halfH.toFloat(),
                                pivot = Offset.Zero,
                            ) {
                                drawLayer(localBlurLayer)
                            }
                        }
                    }
                }

                // 叠加中性毛玻璃底染与左上微光漫反射
                drawRect(brush = fillBrush, alpha = intensity)
                if (hardwareReady && (preset.lightSheenAlpha > 0f || preset.darkSheenAlpha > 0f)) {
                    drawRect(brush = sheenBrush, alpha = intensity)
                }
                if (preset.drawSpecularRim) {
                    drawOutline(
                        outline = outline,
                        brush = rimBrush,
                        alpha = intensity,
                        style = rimStroke,
                    )
                    if (lightOuterBevelBrush != null) {
                        drawOutline(
                            outline = outline,
                            brush = lightOuterBevelBrush,
                            alpha = intensity,
                            style = outerBevelStroke,
                        )
                    }
                } else if (preset.drawTopRim) {
                    val topRimColor = if (isDark) {
                        Color.White.copy(alpha = 0.22f * intensity)
                    } else {
                        Color.White.copy(alpha = 0.82f * intensity)
                    }
                    drawLine(
                        color = topRimColor,
                        start = Offset(0f, 0.5.dp.toPx()),
                        end = Offset(size.width, 0.5.dp.toPx()),
                        strokeWidth = 0.9.dp.toPx(),
                    )
                }
            }
        }
}

/**
 * ColorOS 16 / iOS 级「无边界渐进式边缘模糊」（Progressive Edge Blur）：
 * - API 33+ 采用双阶低分硬件模糊（`midBlurRadiusDp` 柔焦过渡 + `deepBlurRadiusDp` 奶油全糊）与 AGSL 预乘 Alpha 平滑羽化，
 *   内容滚入顶栏或底栏边缘时先柔和失焦、再彻底融化为奶油光斑，彻底消除硬矩形边界与横线切割感；
 * - API 31–32 自动走单阶柔化 + 平滑纸色渐隐雾；关闭模糊 / 减弱动态效果 / 低版本无缝回退至无横线纸色渐隐渐变；
 * - 深色模式下纸色底染严格锁定 `colors.paper` 且零抬黑，保证高对比浅色控件滑入顶部后呈干净柔光而非灰雾。
 */
fun Modifier.linenProgressiveGlassEdge(
    edge: ProgressiveGlassEdge,
    backdrop: LinenGlassBackdropState? = null,
    featherHeightDp: Dp = 36.dp,
    midBlurRadiusDp: Dp = 18.dp,
    deepBlurRadiusDp: Dp = 52.dp,
    overscanDp: Dp = 40.dp,
    tintColor: Color? = null,
    lightMaxTintAlpha: Float = 0.48f,
    darkMaxTintAlpha: Float = 0.54f,
    activeAlphaProvider: () -> Float = { 1f },
): Modifier = composed {
    val colors = LocalLinenColors.current
    val blurEnabled = LocalGlassBlurEnabled.current
    val reducedMotion = rememberReducedMotion()
    val resolvedBackdrop = backdrop ?: LocalGlassBackdrop.current
    val hardwareReady = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        blurEnabled &&
        !reducedMotion &&
        resolvedBackdrop != null &&
        !resolvedBackdrop.isPaused
    val twoStageReady = hardwareReady && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val isDark = colors.isDark
    val midLayer = if (twoStageReady) rememberGraphicsLayer() else null
    val deepLayer = if (hardwareReady) rememberGraphicsLayer() else null
    val midEffectCache = remember { ProgressiveGlassEffectCache() }
    val deepEffectCache = remember { ProgressiveGlassEffectCache() }
    val targetPosHolder = remember { arrayOf(Offset.Zero) }
    val targetCoordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }

    val baseTint = tintColor ?: colors.paper
    val maxTintAlpha = if (isDark) darkMaxTintAlpha else lightMaxTintAlpha

    this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                targetCoordsHolder[0] = coords
                targetPosHolder[0] = coords.positionInRoot()
            }
        }
        .drawWithCache {
            val midBlurPx = midBlurRadiusDp.toPx()
            val deepBlurPx = deepBlurRadiusDp.toPx()
            val overscanPx = overscanDp.toPx()
            val featherPx = featherHeightDp.toPx().coerceIn(0f, (size.height * 0.85f).coerceAtLeast(1f))
            val featherFrac = if (size.height > 1f) (featherPx / size.height).coerceIn(0.12f, 0.85f) else 0.5f
            val coreFrac = (1f - featherFrac).coerceIn(0.15f, 0.88f)
            val overlayBrush = if (hardwareReady) {
                when (edge) {
                    ProgressiveGlassEdge.TOP -> Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to baseTint.copy(alpha = maxTintAlpha),
                            (coreFrac * 0.72f) to baseTint.copy(alpha = maxTintAlpha * 0.88f),
                            coreFrac to baseTint.copy(alpha = maxTintAlpha * 0.62f),
                            (coreFrac + featherFrac * 0.48f) to baseTint.copy(alpha = maxTintAlpha * 0.22f),
                            (coreFrac + featherFrac * 0.82f) to baseTint.copy(alpha = maxTintAlpha * 0.04f),
                            1.00f to baseTint.copy(alpha = 0f),
                        ),
                    )
                    ProgressiveGlassEdge.BOTTOM -> Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to baseTint.copy(alpha = 0f),
                            (featherFrac * 0.18f) to baseTint.copy(alpha = maxTintAlpha * 0.04f),
                            (featherFrac * 0.52f) to baseTint.copy(alpha = maxTintAlpha * 0.24f),
                            featherFrac to baseTint.copy(alpha = maxTintAlpha * 0.66f),
                            1.00f to baseTint.copy(alpha = maxTintAlpha),
                        ),
                    )
                }
            } else {
                when (edge) {
                    ProgressiveGlassEdge.TOP -> Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to baseTint,
                            coreFrac to baseTint.copy(alpha = 0.96f),
                            (coreFrac + featherFrac * 0.50f) to baseTint.copy(alpha = 0.56f),
                            (coreFrac + featherFrac * 0.85f) to baseTint.copy(alpha = 0.12f),
                            1.00f to baseTint.copy(alpha = 0f),
                        ),
                    )
                    ProgressiveGlassEdge.BOTTOM -> Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to baseTint.copy(alpha = 0f),
                            (featherFrac * 0.20f) to baseTint.copy(alpha = 0.18f),
                            (featherFrac * 0.55f) to baseTint.copy(alpha = 0.68f),
                            featherFrac to baseTint.copy(alpha = 0.96f),
                            1.00f to baseTint,
                        ),
                    )
                }
            }
            val midDownscale = 0.30f
            val deepDownscale = GLASS_SURFACE_RECORD_DOWNSCALE

            onDrawBehind {
                val intensity = activeAlphaProvider().coerceIn(0f, 1f)
                if (intensity <= 0.005f) return@onDrawBehind

                val bd = resolvedBackdrop
                if (
                    deepLayer != null &&
                    bd != null &&
                    bd.hasRecordedContent &&
                    !bd.isRecordingSource &&
                    !bd.isPaused &&
                    size.width >= 2f &&
                    size.height >= 4f
                ) {
                    bd.invalidationProvider()
                    val srcCoords = bd.sourceCoords
                    val dstCoords = targetCoordsHolder[0]
                    val relPos = if (
                        srcCoords != null &&
                        dstCoords != null &&
                        srcCoords.isAttached &&
                        dstCoords.isAttached
                    ) {
                        runCatching { srcCoords.localPositionOf(dstCoords, Offset.Zero) }
                            .getOrElse { targetPosHolder[0] - bd.sourcePositionInRoot }
                    } else {
                        targetPosHolder[0] - bd.sourcePositionInRoot
                    }

                    clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
                        // 阶层 1（API 33+）：中半径柔焦层，消除清→糊过渡带的文字重影
                        if (midLayer != null) {
                            val midGeo = computeGlassBlurLayerGeometry(
                                widthPx = size.width,
                                heightPx = size.height,
                                overscanPx = overscanPx,
                                downscale = midDownscale,
                                minHalfPx = 2,
                            )
                            val midRange = computeProgressiveStageRange(
                                edge = edge,
                                visibleHeightPx = size.height * midDownscale,
                                insetPx = overscanPx * midDownscale,
                                featherHeightPx = featherPx * midDownscale,
                            )
                            val midHalfBlur = glassHalfResBlurRadiusPx(
                                blurRadiusPx = midBlurPx,
                                downscale = midDownscale,
                                minPx = 3.5f,
                                maxPx = 36f,
                            )
                            val midEffect = midEffectCache.resolve(
                                radiusPx = midHalfBlur,
                                isDark = isDark,
                                startY = midRange.midStartY,
                                endY = midRange.midEndY,
                                curvePow = 1.15f,
                                vibrancyWeight = 0.35f,
                            )
                            if (midEffect != null) {
                                midLayer.clip = true
                                midLayer.renderEffect = midEffect
                                midLayer.alpha = intensity
                                midLayer.record(size = IntSize(midGeo.halfWidthPx, midGeo.halfHeightPx)) {
                                    drawRect(colors.paper)
                                    scale(scaleX = midDownscale, scaleY = midDownscale, pivot = Offset.Zero) {
                                        translate(left = -(relPos.x - overscanPx), top = -(relPos.y - overscanPx)) {
                                            drawLayer(bd.sourceLayer)
                                        }
                                    }
                                }
                                translate(left = -overscanPx, top = -overscanPx) {
                                    scale(
                                        scaleX = midGeo.paddedWidthPx / midGeo.halfWidthPx.toFloat(),
                                        scaleY = midGeo.paddedHeightPx / midGeo.halfHeightPx.toFloat(),
                                        pivot = Offset.Zero,
                                    ) {
                                        drawLayer(midLayer)
                                    }
                                }
                            }
                        }

                        // 阶层 2：大半径奶油模糊层，核心顶栏/底缘区彻底融化字形并叠加线性光 Vibrancy
                        val deepGeo = computeGlassBlurLayerGeometry(
                            widthPx = size.width,
                            heightPx = size.height,
                            overscanPx = overscanPx,
                            downscale = deepDownscale,
                            minHalfPx = 2,
                        )
                        val deepRange = computeProgressiveStageRange(
                            edge = edge,
                            visibleHeightPx = size.height * deepDownscale,
                            insetPx = overscanPx * deepDownscale,
                            featherHeightPx = featherPx * deepDownscale,
                        )
                        val deepHalfBlur = glassHalfResBlurRadiusPx(
                            blurRadiusPx = deepBlurPx,
                            downscale = deepDownscale,
                            minPx = 8f,
                            maxPx = 84f,
                        )
                        val deepEffect = deepEffectCache.resolve(
                            radiusPx = deepHalfBlur,
                            isDark = isDark,
                            startY = deepRange.deepStartY,
                            endY = deepRange.deepEndY,
                            curvePow = 1.45f,
                            vibrancyWeight = 1.0f,
                        )
                        if (deepEffect != null) {
                            deepLayer.clip = true
                            deepLayer.renderEffect = deepEffect
                            deepLayer.alpha = if (twoStageReady) intensity else intensity * 0.72f
                            deepLayer.record(size = IntSize(deepGeo.halfWidthPx, deepGeo.halfHeightPx)) {
                                drawRect(colors.paper)
                                scale(scaleX = deepDownscale, scaleY = deepDownscale, pivot = Offset.Zero) {
                                    translate(left = -(relPos.x - overscanPx), top = -(relPos.y - overscanPx)) {
                                        drawLayer(bd.sourceLayer)
                                    }
                                }
                            }
                            translate(left = -overscanPx, top = -overscanPx) {
                                scale(
                                    scaleX = deepGeo.paddedWidthPx / deepGeo.halfWidthPx.toFloat(),
                                    scaleY = deepGeo.paddedHeightPx / deepGeo.halfHeightPx.toFloat(),
                                    pivot = Offset.Zero,
                                ) {
                                    drawLayer(deepLayer)
                                }
                            }
                        }
                    }
                }

                // 顶部/底部平滑纸色渐隐雾：底沿/顶沿严格归零，绝无硬切分界线
                drawRect(brush = overlayBrush, alpha = intensity)
            }
        }
}

/**
 * 全屏模态遮罩的实时硬件背景模糊（供 [LinenModalDialog] / [LinenModalBottomSheet] 底层使用）：
 * - 采用 `0.5×` 半分辨率离屏 `GraphicsLayer` 录制（像素量减少 75%）+ 等比缩小模糊半径，再平滑放大回满屏，
 *   确保抽屉拖拽与弹窗弹簧动画全程稳锁 120Hz；
 * - 模糊与压暗不透明度同步跟随 [activeAlphaProvider]，进出场无任何硬切或闪烁；
 * - 低版本、关闭开关或减弱动态效果时自动回退纯色压暗遮罩。
 */
fun Modifier.linenGlassScrim(
    backdrop: LinenGlassBackdropState? = null,
    blurRadiusDp: Dp = 32.dp,
    scrimColor: Color = Color.Black,
    scrimMaxAlpha: Float = 0.24f,
    fallbackScrimMaxAlpha: Float = 0.34f,
    activeAlphaProvider: () -> Float = { 1f },
): Modifier = composed {
    val colors = LocalLinenColors.current
    val blurEnabled = LocalGlassBlurEnabled.current
    val reducedMotion = rememberReducedMotion()
    val resolvedBackdrop = backdrop ?: LocalGlassBackdrop.current
    val hardwareReady = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        blurEnabled &&
        !reducedMotion &&
        resolvedBackdrop != null &&
        !resolvedBackdrop.isPaused

    val isDark = colors.isDark
    val halfResBlurLayer = if (hardwareReady) rememberGraphicsLayer() else null
    val effectCache = remember { GlassRenderEffectCache() }
    val targetCoordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val targetPosHolder = remember { arrayOf(Offset.Zero) }

    this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                targetCoordsHolder[0] = coords
                targetPosHolder[0] = coords.positionInRoot()
            }
        }
        .drawWithCache {
            val downscale = 0.5f
            val halfBlurPx = glassHalfResBlurRadiusPx(
                blurRadiusPx = blurRadiusDp.toPx(),
                downscale = downscale,
                minPx = 1f,
                maxPx = Float.MAX_VALUE,
            )
            onDrawBehind {
                val intensity = activeAlphaProvider().coerceIn(0f, 1f)
                if (intensity <= 0.004f) return@onDrawBehind

                val bd = resolvedBackdrop
                var drewBlur = false
                if (
                    halfResBlurLayer != null &&
                    bd != null &&
                    bd.hasRecordedContent &&
                    !bd.isRecordingSource &&
                    !bd.isPaused &&
                    size.width >= 4f &&
                    size.height >= 4f
                ) {
                    val effect = effectCache.resolve(halfBlurPx, isDark)
                    if (effect != null) {
                        val geometry = computeGlassBlurLayerGeometry(
                            widthPx = size.width,
                            heightPx = size.height,
                            overscanPx = 0f,
                            downscale = downscale,
                            minHalfPx = 1,
                        )
                        val halfW = geometry.halfWidthPx
                        val halfH = geometry.halfHeightPx
                        val srcCoords = bd.sourceCoords
                        val dstCoords = targetCoordsHolder[0]
                        val relPos = if (
                            srcCoords != null &&
                            dstCoords != null &&
                            srcCoords.isAttached &&
                            dstCoords.isAttached
                        ) {
                            runCatching { srcCoords.localPositionOf(dstCoords, Offset.Zero) }
                            .getOrElse { targetPosHolder[0] - bd.sourcePositionInRoot }
                        } else {
                            targetPosHolder[0] - bd.sourcePositionInRoot
                        }
                        bd.invalidationProvider()
                        halfResBlurLayer.clip = true
                        halfResBlurLayer.renderEffect = effect
                        halfResBlurLayer.alpha = intensity
                        halfResBlurLayer.record(size = IntSize(halfW, halfH)) {
                            drawRect(colors.paper)
                            scale(scaleX = downscale, scaleY = downscale, pivot = Offset.Zero) {
                                translate(left = -relPos.x, top = -relPos.y) {
                                    drawLayer(bd.sourceLayer)
                                }
                            }
                        }
                        scale(
                            scaleX = size.width / halfW.toFloat(),
                            scaleY = size.height / halfH.toFloat(),
                            pivot = Offset.Zero,
                        ) {
                            drawLayer(halfResBlurLayer)
                        }
                        drewBlur = true
                    }
                }
                val dimAlpha = (if (drewBlur) scrimMaxAlpha else fallbackScrimMaxAlpha) * intensity
                if (dimAlpha > 0.002f) {
                    drawRect(scrimColor.copy(alpha = dimAlpha))
                }
            }
        }
}
