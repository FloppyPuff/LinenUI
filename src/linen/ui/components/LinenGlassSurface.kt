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



@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal const val SYSTEM_OPTICAL_GLASS_AGSL = """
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

    // 2. 系统级 Vibrancy 中间调饱和度提纯（浅色 1.62x，深色 1.72x）
    float luma = dot(lin, float3(0.2126, 0.7152, 0.0722));
    float sat = mix(1.62, 1.72, uIsDark);
    float3 vib = mix(float3(luma), lin, sat);

    // 3. iOS 26 / ColorOS 16 清透玻璃亮度压限（抬升浅色暗阶至 0.18，杜绝深色文字/按钮透出变脏灰）
    float3 lightToned = mix(float3(0.18), float3(1.0), clamp(vib * 1.04, 0.0, 1.0));
    float3 darkToned = mix(float3(0.012), float3(0.76), clamp(vib * 0.86, 0.0, 1.0));
    float3 toned = mix(lightToned, darkToned, uIsDark);

    // 4. 回到显示空间并注入极细微高频磨砂颗粒消除 8-bit 渐变条带
    float3 srgb = sqrt(max(toned, float3(0.0)));
    float grain = (hashGrain(fragCoord) - 0.5) * mix(0.014, 0.010, uIsDark);
    float3 finalRgb = clamp(srgb + float3(grain), 0.0, 1.0);
    return half4(finalRgb, 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal const val LIQUID_REFRACTION_GLASS_AGSL = """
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
    float sat = mix(1.64, 1.76, uIsDark);
    float3 vib = mix(float3(luma), lin, sat);

    float3 lightToned = mix(float3(0.18), float3(1.0), clamp(vib * 1.04, 0.0, 1.0));
    float3 darkToned = mix(float3(0.012), float3(0.74), clamp(vib * 0.86, 0.0, 1.0));
    float3 toned = mix(lightToned, darkToned, uIsDark);
    float3 srgb = sqrt(max(toned, float3(0.0)));

    // 45° 对角玻璃曲面菲涅尔高光丝线（左上/右下同步受光），并由底层局部亮度触发光学棱边聚光（caustic rim）；
    // 严格守卫 pow(0.0, y)，避免 Vulkan SPIR-V / SkSL 产生 NaN 黑块。
    float edgeHair = (rimCurve > 0.0001) ? pow(rimCurve, 3.8) : 0.0;
    float localGlow = clamp(sqrt(max(luma, 0.0)) * 1.15, 0.0, 1.0);
    float topDot = clamp(dot(normal, float2(-0.42, -0.91)), 0.0, 1.0);
    float botDot = clamp(dot(normal, float2(0.42, 0.91)), 0.0, 1.0);
    float topFresnel = ((topDot > 0.0001) ? pow(topDot, 1.9) : 0.0) * edgeHair;
    float botFresnel = ((botDot > 0.0001) ? pow(botDot, 2.2) : 0.0) * edgeHair;
    float causticBoost = 1.0 + localGlow * mix(0.60, 1.45, uIsDark);
    float sheen = (topFresnel * mix(0.28, 0.14, uIsDark) + botFresnel * mix(0.14, 0.08, uIsDark)) * causticBoost;
    srgb = clamp(srgb + float3(sheen), 0.0, 1.0);

    float grain = (hashGrain(fragCoord) - 0.5) * mix(0.012, 0.008, uIsDark);
    return half4(clamp(srgb + float3(grain), 0.0, 1.0), 1.0);
}
"""


/**
 * 缓存每个玻璃浮层的硬件 `RenderEffect`（高半径奶油高斯模糊 + API 33+ AGSL 光学/折射后处理单通链式执行，零逐帧分配）。
 */
internal class GlassRenderEffectCache {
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
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !radiusPx.isFinite() ||
            !boxWidthPx.isFinite() ||
            !boxHeightPx.isFinite() ||
            !insetPx.isFinite() ||
            !rimWidthPx.isFinite() ||
            !refractPx.isFinite() ||
            radiusPx < 0.5f
        ) return null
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
internal fun createHardwareGlassEffect(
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
): Modifier {
    val withShadow = if (elevation > 0.dp) {
        this then LinenGlassSurfaceShadowElement(
            shape = shape.shadowCompatibleShape(),
            elevation = elevation,
            shadowAmbientColor = shadowAmbientColor,
            shadowSpotColor = shadowSpotColor,
        )
    } else {
        this
    }
    return withShadow
        .clip(shape) then LinenGlassSurfaceDrawElement(
        shape = shape,
        preset = preset,
        backdrop = backdrop,
        tintColor = tintColor,
        extraOffsetProvider = extraOffsetProvider,
        activeAlphaProvider = activeAlphaProvider,
    )
}

private data class LinenGlassSurfaceShadowElement(
    val shape: Shape,
    val elevation: Dp,
    val shadowAmbientColor: Color?,
    val shadowSpotColor: Color?,
) : ModifierNodeElement<LinenGlassSurfaceShadowNode>() {
    override fun create(): LinenGlassSurfaceShadowNode =
        LinenGlassSurfaceShadowNode(shape, elevation, shadowAmbientColor, shadowSpotColor)

    override fun update(node: LinenGlassSurfaceShadowNode) {
        node.updateParams(shape, elevation, shadowAmbientColor, shadowSpotColor)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "linenGlassSurfaceShadow"
        properties["elevation"] = elevation
    }
}

private class LinenGlassSurfaceShadowNode(
    private var shape: Shape,
    private var elevation: Dp,
    private var shadowAmbientColor: Color?,
    private var shadowSpotColor: Color?,
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {

    private val layerBlock: GraphicsLayerScope.() -> Unit = {
        val colors = currentValueOf(LocalLinenColors)
        val isDark = colors.isDark
        shadowElevation = elevation.toPx()
        this.shape = this@LinenGlassSurfaceShadowNode.shape
        clip = false
        ambientShadowColor = shadowAmbientColor
            ?: if (isDark) Color.Black.copy(alpha = 0.26f) else colors.shadowTint.copy(alpha = 0.045f)
        spotShadowColor = shadowSpotColor
            ?: if (isDark) Color.Black.copy(alpha = 0.36f) else colors.shadowTint.copy(alpha = 0.085f)
    }

    fun updateParams(
        shape: Shape,
        elevation: Dp,
        shadowAmbientColor: Color?,
        shadowSpotColor: Color?,
    ) {
        this.shape = shape
        this.elevation = elevation
        this.shadowAmbientColor = shadowAmbientColor
        this.shadowSpotColor = shadowSpotColor
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0, layerBlock = layerBlock)
        }
    }
}

private data class LinenGlassSurfaceDrawElement(
    val shape: Shape,
    val preset: LinenGlassPreset,
    val backdrop: LinenGlassBackdropState?,
    val tintColor: Color?,
    val extraOffsetProvider: () -> Offset,
    val activeAlphaProvider: () -> Float,
) : ModifierNodeElement<LinenGlassSurfaceDrawNode>() {
    override fun create(): LinenGlassSurfaceDrawNode = LinenGlassSurfaceDrawNode(
        shape = shape,
        preset = preset,
        backdrop = backdrop,
        tintColor = tintColor,
        extraOffsetProvider = extraOffsetProvider,
        activeAlphaProvider = activeAlphaProvider,
    )

    override fun update(node: LinenGlassSurfaceDrawNode) {
        node.updateParams(
            shape = shape,
            preset = preset,
            backdrop = backdrop,
            tintColor = tintColor,
            extraOffsetProvider = extraOffsetProvider,
            activeAlphaProvider = activeAlphaProvider,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "linenGlassSurface"
        properties["preset"] = preset
    }
}

private class LinenGlassSurfaceDrawNode(
    private var shape: Shape,
    private var preset: LinenGlassPreset,
    private var backdrop: LinenGlassBackdropState?,
    private var tintColor: Color?,
    private var extraOffsetProvider: () -> Offset,
    private var activeAlphaProvider: () -> Float,
) : Modifier.Node(), GlobalPositionAwareModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {

    private var localBlurLayer: GraphicsLayer? = null
    private var layerGraphicsContext: GraphicsContext? = null
    private val effectCache = GlassRenderEffectCache()
    private val recordCache = GlassLayerRecordCache()
    private var targetCoords: LayoutCoordinates? = null
    private var targetPosInRoot: Offset = Offset.Zero

    // Cached geometry & brushes
    private var cachedSize: Size = Size.Unspecified
    private var cachedDir: LayoutDirection? = null
    private var cachedDensity: Float = -1f
    private var cachedShape: Shape? = null
    private var cachedPreset: LinenGlassPreset? = null
    private var cachedIsDark: Boolean? = null
    private var cachedHardwareReady: Boolean? = null
    private var cachedBaseTint: Color = Color.Unspecified
    private var cachedShadowTint: Color = Color.Unspecified

    private var cachedOutline: Outline? = null
    private var cachedFillBrush: Brush? = null
    private var cachedSheenBrush: Brush? = null
    private var cachedRimBrush: Brush? = null
    private var cachedLightOuterBevelBrush: Brush? = null
    private var cachedRimStroke: Stroke = Stroke(width = 1f)
    private var cachedOuterBevelStroke: Stroke = Stroke(width = 1f)

    fun updateParams(
        shape: Shape,
        preset: LinenGlassPreset,
        backdrop: LinenGlassBackdropState?,
        tintColor: Color?,
        extraOffsetProvider: () -> Offset,
        activeAlphaProvider: () -> Float,
    ) {
        this.shape = shape
        this.preset = preset
        this.backdrop = backdrop
        this.tintColor = tintColor
        this.extraOffsetProvider = extraOffsetProvider
        this.activeAlphaProvider = activeAlphaProvider
        invalidateDraw()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            targetCoords = coordinates
            targetPosInRoot = coordinates.positionInRoot()
        }
    }

    private fun acquireLayer(ctx: GraphicsContext): GraphicsLayer {
        val existing = localBlurLayer
        if (existing != null && layerGraphicsContext === ctx) return existing
        releaseLayer()
        val created = ctx.createGraphicsLayer()
        localBlurLayer = created
        layerGraphicsContext = ctx
        recordCache.reset()
        return created
    }

    private fun releaseLayer() {
        val layer = localBlurLayer
        val ctx = layerGraphicsContext
        if (layer != null && ctx != null) {
            runCatching { ctx.releaseGraphicsLayer(layer) }
        }
        localBlurLayer = null
        layerGraphicsContext = null
        recordCache.reset()
    }

    override fun onDetach() {
        releaseLayer()
    }

    override fun ContentDrawScope.draw() {
        val intensity = activeAlphaProvider().coerceIn(0f, 1f)
        if (intensity <= 0.005f) {
            drawContent()
            return
        }

        val colors = currentValueOf(LocalLinenColors)
        val blurEnabled = currentValueOf(LocalGlassBlurEnabled)
        val reducedMotion = currentValueOf(LocalReducedMotion)
        val resolvedBackdrop = backdrop ?: currentValueOf(LocalGlassBackdrop)
        val hardwareReady = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            blurEnabled &&
            !reducedMotion &&
            resolvedBackdrop != null &&
            !resolvedBackdrop.isPaused
        val isDark = colors.isDark

        val baseTint = tintColor ?: when (preset) {
            LinenGlassPreset.TOP_BAR,
            LinenGlassPreset.BOTTOM_BAR,
            LinenGlassPreset.SHEET,
            -> colors.paper
            LinenGlassPreset.DIALOG -> colors.card
            LinenGlassPreset.TOAST -> colors.invertedBg
            LinenGlassPreset.FLOATING_DOCK -> colors.tabBarSurfaceTop
            LinenGlassPreset.FLOATING_CAPSULE -> colors.elevatedIslandTop
            LinenGlassPreset.PEBBLE_BUTTON -> colors.floatingIslandTop
            LinenGlassPreset.ANCHOR_BUTTON -> if (isDark) {
                colors.anchorGradTop
            } else {
                colors.obsidian
            }
        }

        if (
            cachedOutline == null ||
            cachedSize != size ||
            cachedDir != layoutDirection ||
            cachedDensity != density ||
            cachedShape != shape ||
            cachedPreset != preset ||
            cachedIsDark != isDark ||
            cachedHardwareReady != hardwareReady ||
            cachedBaseTint != baseTint ||
            cachedShadowTint != colors.shadowTint
        ) {
            cachedSize = size
            cachedDir = layoutDirection
            cachedDensity = density
            cachedShape = shape
            cachedPreset = preset
            cachedIsDark = isDark
            cachedHardwareReady = hardwareReady
            cachedBaseTint = baseTint
            cachedShadowTint = colors.shadowTint

            cachedOutline = shape.createOutline(size, layoutDirection, this)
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
            cachedFillBrush = Brush.verticalGradient(
                listOf(baseTint.copy(alpha = topAlpha), baseTint.copy(alpha = bottomAlpha)),
            )
            val sheenStart = Color.White.copy(alpha = if (isDark) preset.darkSheenAlpha else preset.lightSheenAlpha)
            cachedSheenBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to sheenStart,
                    0.46f to Color.Transparent,
                    1.00f to Color.Transparent,
                ),
                start = Offset.Zero,
                end = Offset(size.width * 0.85f, size.height),
            )
            cachedRimStroke = Stroke(width = (if (isDark) 0.75f else 1.15f).dp.toPx())
            cachedOuterBevelStroke = Stroke(width = 0.55.dp.toPx())
            val drawLightOuterBevel = !isDark && preset.drawSpecularRim && preset != LinenGlassPreset.ANCHOR_BUTTON
            cachedLightOuterBevelBrush = if (drawLightOuterBevel) {
                val base = colors.shadowTint
                val boost = if (hardwareReady) 1f else 0.90f
                Brush.verticalGradient(
                    0.00f to base.copy(alpha = 0.045f * boost),
                    0.50f to base.copy(alpha = 0.065f * boost),
                    1.00f to base.copy(alpha = 0.095f * boost),
                )
            } else {
                null
            }
            cachedRimBrush = if (isDark) {
                Brush.linearGradient(
                    colorStops = arrayOf(
                        0.00f to Color.White.copy(alpha = if (preset == LinenGlassPreset.FLOATING_DOCK) 0.28f else 0.26f),
                        0.24f to Color.White.copy(alpha = 0.08f),
                        0.50f to Color.White.copy(alpha = 0.025f),
                        0.76f to Color.White.copy(alpha = 0.065f),
                        1.00f to Color.White.copy(alpha = if (preset == LinenGlassPreset.FLOATING_DOCK) 0.16f else 0.14f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            } else {
                Brush.linearGradient(
                    colorStops = arrayOf(
                        0.00f to Color.White.copy(alpha = 0.96f),
                        0.26f to Color.White.copy(alpha = 0.42f),
                        0.50f to Color.White.copy(alpha = 0.06f),
                        0.76f to Color.White.copy(alpha = 0.28f),
                        1.00f to Color.White.copy(alpha = 0.72f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            }
        }

        if (!hardwareReady) {
            releaseLayer()
        } else {
            val bd = resolvedBackdrop
            if (
                bd.hasRecordedContent &&
                !bd.isRecordingSource &&
                !bd.isPaused &&
                !isDescendantOfGlassSource(targetCoords, bd.sourceCoords) &&
                size.width >= 2f &&
                size.height >= 2f
            ) {
                bd.invalidationProvider()
                val blurLayer = acquireLayer(currentValueOf(LocalGraphicsContext))
                val blurPx = preset.blurRadiusDp.toPx()
                val overscanPx = preset.overscanDp.toPx()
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
                    val dstCoords = targetCoords
                    val relPos = if (
                        srcCoords != null &&
                        dstCoords != null &&
                        srcCoords.isAttached &&
                        dstCoords.isAttached
                    ) {
                        runCatching { srcCoords.localPositionOf(dstCoords, Offset.Zero) }
                            .getOrElse { targetPosInRoot - bd.sourcePositionInRoot }
                    } else {
                        targetPosInRoot - bd.sourcePositionInRoot
                    }
                    val relX = relPos.x + extra.x
                    val relY = relPos.y + extra.y

                    blurLayer.clip = true
                    blurLayer.renderEffect = effect
                    blurLayer.alpha = intensity
                    if (
                        recordCache.needsRecord(
                            sourceVersion = bd.sourceVersion,
                            relX = relX,
                            relY = relY,
                            widthPx = halfW,
                            heightPx = halfH,
                            paperColor = colors.paper,
                            effect = effect,
                        )
                    ) {
                        blurLayer.record(size = IntSize(halfW, halfH)) {
                            drawRect(colors.paper)
                            scale(scaleX = downscale, scaleY = downscale, pivot = Offset.Zero) {
                                translate(left = -(relX - overscanPx), top = -(relY - overscanPx)) {
                                    drawLayer(bd.sourceLayer)
                                }
                            }
                        }
                        recordCache.markRecorded(
                            sourceVersion = bd.sourceVersion,
                            relX = relX,
                            relY = relY,
                            widthPx = halfW,
                            heightPx = halfH,
                            paperColor = colors.paper,
                            effect = effect,
                        )
                    }
                    translate(left = -overscanPx, top = -overscanPx) {
                        scale(
                            scaleX = paddedWidthPx / halfW.toFloat(),
                            scaleY = paddedHeightPx / halfH.toFloat(),
                            pivot = Offset.Zero,
                        ) {
                            drawLayer(blurLayer)
                        }
                    }
                }
            }
        }

        val fillBrush = cachedFillBrush
        val sheenBrush = cachedSheenBrush
        val rimBrush = cachedRimBrush
        val outline = cachedOutline
        if (fillBrush != null) {
            drawRect(brush = fillBrush, alpha = intensity)
        }
        if (hardwareReady && sheenBrush != null && (preset.lightSheenAlpha > 0f || preset.darkSheenAlpha > 0f)) {
            drawRect(brush = sheenBrush, alpha = intensity)
        }
        if (preset.drawSpecularRim && outline != null && rimBrush != null) {
            drawOutline(
                outline = outline,
                brush = rimBrush,
                alpha = intensity,
                style = cachedRimStroke,
            )
            cachedLightOuterBevelBrush?.let { bevel ->
                drawOutline(
                    outline = outline,
                    brush = bevel,
                    alpha = intensity,
                    style = cachedOuterBevelStroke,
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
        drawContent()
    }
}

