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
    if (sm <= 0.001) {
        return half4(0.0);
    }
    float mask = pow(sm, max(uCurvePow, 0.001));
    if (mask <= 0.002) {
        return half4(0.0);
    }

    half4 src = backdrop.eval(fragCoord);
    float3 lin = max(float3(src.rgb), float3(0.0));
    lin = lin * lin;

    float luma = dot(lin, float3(0.2126, 0.7152, 0.0722));
    float sat = mix(1.0, mix(1.62, 1.72, uIsDark), uVibrancyWeight);
    float3 vib = mix(float3(luma), lin, sat);

    float3 lightToned = mix(
        lin,
        mix(float3(0.22), float3(1.0), clamp(vib * 1.03, 0.0, 1.0)),
        uVibrancyWeight
    );
    float3 darkToned = mix(
        lin,
        clamp(vib * 0.58, 0.0, 0.42),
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
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !radiusPx.isFinite() ||
            !startY.isFinite() ||
            !endY.isFinite() ||
            !curvePow.isFinite() ||
            !vibrancyWeight.isFinite() ||
            radiusPx < 0.5f
        ) return null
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
 * ColorOS 16 / iOS 级「无边界渐进式边缘模糊」（现代 `ModifierNodeElement`，零 `composed {}`）：
 * - API 33+ 双阶低分硬件模糊 + AGSL 预乘 Alpha 平滑羽化；
 * - API 31–32 单阶柔化 + `BlendMode.DstIn` 纵向渐变遮罩 + 纸色渐隐雾；
 * - 关闭模糊 / 减弱动态效果 / 低版本无缝回退至无横线纸色渐隐渐变。
 */
fun Modifier.linenProgressiveGlassEdge(
    edge: ProgressiveGlassEdge,
    backdrop: LinenGlassBackdropState? = null,
    featherHeightDp: Dp = 36.dp,
    midBlurRadiusDp: Dp = 18.dp,
    deepBlurRadiusDp: Dp = 52.dp,
    overscanDp: Dp = 40.dp,
    tintColor: Color? = null,
    lightMaxTintAlpha: Float = 0.66f,
    darkMaxTintAlpha: Float = 0.74f,
    activeAlphaProvider: () -> Float = { 1f },
): Modifier = this then LinenProgressiveGlassEdgeElement(
    edge = edge,
    backdrop = backdrop,
    featherHeightDp = featherHeightDp,
    midBlurRadiusDp = midBlurRadiusDp,
    deepBlurRadiusDp = deepBlurRadiusDp,
    overscanDp = overscanDp,
    tintColor = tintColor,
    lightMaxTintAlpha = lightMaxTintAlpha,
    darkMaxTintAlpha = darkMaxTintAlpha,
    activeAlphaProvider = activeAlphaProvider,
)

private data class LinenProgressiveGlassEdgeElement(
    val edge: ProgressiveGlassEdge,
    val backdrop: LinenGlassBackdropState?,
    val featherHeightDp: Dp,
    val midBlurRadiusDp: Dp,
    val deepBlurRadiusDp: Dp,
    val overscanDp: Dp,
    val tintColor: Color?,
    val lightMaxTintAlpha: Float,
    val darkMaxTintAlpha: Float,
    val activeAlphaProvider: () -> Float,
) : ModifierNodeElement<LinenProgressiveGlassEdgeNode>() {
    override fun create(): LinenProgressiveGlassEdgeNode = LinenProgressiveGlassEdgeNode(
        edge = edge,
        backdrop = backdrop,
        featherHeightDp = featherHeightDp,
        midBlurRadiusDp = midBlurRadiusDp,
        deepBlurRadiusDp = deepBlurRadiusDp,
        overscanDp = overscanDp,
        tintColor = tintColor,
        lightMaxTintAlpha = lightMaxTintAlpha,
        darkMaxTintAlpha = darkMaxTintAlpha,
        activeAlphaProvider = activeAlphaProvider,
    )

    override fun update(node: LinenProgressiveGlassEdgeNode) {
        node.updateParams(
            edge = edge,
            backdrop = backdrop,
            featherHeightDp = featherHeightDp,
            midBlurRadiusDp = midBlurRadiusDp,
            deepBlurRadiusDp = deepBlurRadiusDp,
            overscanDp = overscanDp,
            tintColor = tintColor,
            lightMaxTintAlpha = lightMaxTintAlpha,
            darkMaxTintAlpha = darkMaxTintAlpha,
            activeAlphaProvider = activeAlphaProvider,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "linenProgressiveGlassEdge"
        properties["edge"] = edge
    }
}

private class LinenProgressiveGlassEdgeNode(
    private var edge: ProgressiveGlassEdge,
    private var backdrop: LinenGlassBackdropState?,
    private var featherHeightDp: Dp,
    private var midBlurRadiusDp: Dp,
    private var deepBlurRadiusDp: Dp,
    private var overscanDp: Dp,
    private var tintColor: Color?,
    private var lightMaxTintAlpha: Float,
    private var darkMaxTintAlpha: Float,
    private var activeAlphaProvider: () -> Float,
) : Modifier.Node(), GlobalPositionAwareModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {

    private var midLayer: GraphicsLayer? = null
    private var deepLayer: GraphicsLayer? = null
    private var layerGraphicsContext: GraphicsContext? = null
    private val midEffectCache = ProgressiveGlassEffectCache()
    private val deepEffectCache = ProgressiveGlassEffectCache()
    private val midRecordCache = GlassLayerRecordCache()
    private val deepRecordCache = GlassLayerRecordCache()
    private val legacyMaskPaint = Paint()
    private var targetCoords: LayoutCoordinates? = null
    private var targetPosInRoot: Offset = Offset.Zero

    private var cachedSize: Size = Size.Unspecified
    private var cachedEdge: ProgressiveGlassEdge? = null
    private var cachedHardwareReady: Boolean? = null
    private var cachedTwoStageReady: Boolean? = null
    private var cachedBaseTint: Color = Color.Unspecified
    private var cachedMaxTintAlpha: Float = -1f
    private var cachedFeatherDp: Dp = Dp.Unspecified
    private var cachedOverlayBrush: Brush? = null
    private var cachedLegacyMaskBrush: Brush? = null

    fun updateParams(
        edge: ProgressiveGlassEdge,
        backdrop: LinenGlassBackdropState?,
        featherHeightDp: Dp,
        midBlurRadiusDp: Dp,
        deepBlurRadiusDp: Dp,
        overscanDp: Dp,
        tintColor: Color?,
        lightMaxTintAlpha: Float,
        darkMaxTintAlpha: Float,
        activeAlphaProvider: () -> Float,
    ) {
        this.edge = edge
        this.backdrop = backdrop
        this.featherHeightDp = featherHeightDp
        this.midBlurRadiusDp = midBlurRadiusDp
        this.deepBlurRadiusDp = deepBlurRadiusDp
        this.overscanDp = overscanDp
        this.tintColor = tintColor
        this.lightMaxTintAlpha = lightMaxTintAlpha
        this.darkMaxTintAlpha = darkMaxTintAlpha
        this.activeAlphaProvider = activeAlphaProvider
        invalidateDraw()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            targetCoords = coordinates
            targetPosInRoot = coordinates.positionInRoot()
        }
    }

    private fun ensureLayers(ctx: GraphicsContext, needMid: Boolean) {
        if (layerGraphicsContext !== ctx) {
            releaseLayers()
            layerGraphicsContext = ctx
        }
        if (deepLayer == null) {
            deepLayer = ctx.createGraphicsLayer()
            deepRecordCache.reset()
        }
        if (needMid && midLayer == null) {
            midLayer = ctx.createGraphicsLayer()
            midRecordCache.reset()
        } else if (!needMid && midLayer != null) {
            runCatching { ctx.releaseGraphicsLayer(midLayer!!) }
            midLayer = null
            midRecordCache.reset()
        }
    }

    private fun releaseLayers() {
        val ctx = layerGraphicsContext
        if (ctx != null) {
            midLayer?.let { runCatching { ctx.releaseGraphicsLayer(it) } }
            deepLayer?.let { runCatching { ctx.releaseGraphicsLayer(it) } }
        }
        midLayer = null
        deepLayer = null
        layerGraphicsContext = null
        midRecordCache.reset()
        deepRecordCache.reset()
    }

    override fun onDetach() {
        releaseLayers()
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
        val twoStageReady = hardwareReady && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val isDark = colors.isDark
        val baseTint = tintColor ?: colors.paper
        val maxTintAlpha = if (isDark) darkMaxTintAlpha else lightMaxTintAlpha
        val featherPx = featherHeightDp.toPx().coerceIn(0f, (size.height * 0.85f).coerceAtLeast(1f))

        if (
            cachedOverlayBrush == null ||
            cachedSize != size ||
            cachedEdge != edge ||
            cachedHardwareReady != hardwareReady ||
            cachedTwoStageReady != twoStageReady ||
            cachedBaseTint != baseTint ||
            cachedMaxTintAlpha != maxTintAlpha ||
            cachedFeatherDp != featherHeightDp
        ) {
            cachedSize = size
            cachedEdge = edge
            cachedHardwareReady = hardwareReady
            cachedTwoStageReady = twoStageReady
            cachedBaseTint = baseTint
            cachedMaxTintAlpha = maxTintAlpha
            cachedFeatherDp = featherHeightDp

            val featherFrac = if (size.height > 1f) (featherPx / size.height).coerceIn(0.12f, 0.85f) else 0.5f
            val coreFrac = (1f - featherFrac).coerceIn(0.15f, 0.88f)
            cachedOverlayBrush = if (hardwareReady) {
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
            cachedLegacyMaskBrush = if (hardwareReady && !twoStageReady) {
                when (edge) {
                    ProgressiveGlassEdge.TOP -> Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Black,
                            coreFrac to Color.Black,
                            (coreFrac + featherFrac * 0.55f) to Color.Black.copy(alpha = 0.45f),
                            1.00f to Color.Transparent,
                        ),
                    )
                    ProgressiveGlassEdge.BOTTOM -> Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            (featherFrac * 0.45f) to Color.Black.copy(alpha = 0.45f),
                            featherFrac to Color.Black,
                            1.00f to Color.Black,
                        ),
                    )
                }
            } else {
                null
            }
        }

        if (!hardwareReady) {
            releaseLayers()
        } else {
            val bd = resolvedBackdrop
            if (
                bd.hasRecordedContent &&
                !bd.isRecordingSource &&
                !bd.isPaused &&
                !isDescendantOfGlassSource(targetCoords, bd.sourceCoords) &&
                size.width >= 2f &&
                size.height >= 4f
            ) {
                bd.invalidationProvider()
                ensureLayers(currentValueOf(LocalGraphicsContext), needMid = twoStageReady)
                val midDownscale = 0.30f
                val deepDownscale = GLASS_SURFACE_RECORD_DOWNSCALE
                val midBlurPx = midBlurRadiusDp.toPx()
                val deepBlurPx = deepBlurRadiusDp.toPx()
                val overscanPx = overscanDp.toPx()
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

                clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
                    val activeMidLayer = midLayer
                    if (activeMidLayer != null) {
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
                            activeMidLayer.clip = true
                            activeMidLayer.renderEffect = midEffect
                            activeMidLayer.alpha = intensity
                            if (
                                midRecordCache.needsRecord(
                                    sourceVersion = bd.sourceVersion,
                                    relX = relPos.x,
                                    relY = relPos.y,
                                    widthPx = midGeo.halfWidthPx,
                                    heightPx = midGeo.halfHeightPx,
                                    paperColor = colors.paper,
                                    effect = midEffect,
                                )
                            ) {
                                activeMidLayer.record(size = IntSize(midGeo.halfWidthPx, midGeo.halfHeightPx)) {
                                    drawRect(colors.paper)
                                    scale(scaleX = midDownscale, scaleY = midDownscale, pivot = Offset.Zero) {
                                        translate(left = -(relPos.x - overscanPx), top = -(relPos.y - overscanPx)) {
                                            drawLayer(bd.sourceLayer)
                                        }
                                    }
                                }
                                midRecordCache.markRecorded(
                                    sourceVersion = bd.sourceVersion,
                                    relX = relPos.x,
                                    relY = relPos.y,
                                    widthPx = midGeo.halfWidthPx,
                                    heightPx = midGeo.halfHeightPx,
                                    paperColor = colors.paper,
                                    effect = midEffect,
                                )
                            }
                            translate(left = -overscanPx, top = -overscanPx) {
                                scale(
                                    scaleX = midGeo.paddedWidthPx / midGeo.halfWidthPx.toFloat(),
                                    scaleY = midGeo.paddedHeightPx / midGeo.halfHeightPx.toFloat(),
                                    pivot = Offset.Zero,
                                ) {
                                    drawLayer(activeMidLayer)
                                }
                            }
                        }
                    }

                    val activeDeepLayer = deepLayer
                    if (activeDeepLayer != null) {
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
                            activeDeepLayer.clip = true
                            activeDeepLayer.renderEffect = deepEffect
                            activeDeepLayer.alpha = if (twoStageReady) intensity else intensity * 0.85f
                            if (
                                deepRecordCache.needsRecord(
                                    sourceVersion = bd.sourceVersion,
                                    relX = relPos.x,
                                    relY = relPos.y,
                                    widthPx = deepGeo.halfWidthPx,
                                    heightPx = deepGeo.halfHeightPx,
                                    paperColor = colors.paper,
                                    effect = deepEffect,
                                )
                            ) {
                                activeDeepLayer.record(size = IntSize(deepGeo.halfWidthPx, deepGeo.halfHeightPx)) {
                                    drawRect(colors.paper)
                                    scale(scaleX = deepDownscale, scaleY = deepDownscale, pivot = Offset.Zero) {
                                        translate(left = -(relPos.x - overscanPx), top = -(relPos.y - overscanPx)) {
                                            drawLayer(bd.sourceLayer)
                                        }
                                    }
                                }
                                deepRecordCache.markRecorded(
                                    sourceVersion = bd.sourceVersion,
                                    relX = relPos.x,
                                    relY = relPos.y,
                                    widthPx = deepGeo.halfWidthPx,
                                    heightPx = deepGeo.halfHeightPx,
                                    paperColor = colors.paper,
                                    effect = deepEffect,
                                )
                            }
                            val maskBrush = cachedLegacyMaskBrush
                            if (maskBrush != null) {
                                drawIntoCanvas { canvas ->
                                    canvas.saveLayer(
                                        bounds = Rect(0f, 0f, size.width, size.height),
                                        paint = legacyMaskPaint,
                                    )
                                    translate(left = -overscanPx, top = -overscanPx) {
                                        scale(
                                            scaleX = deepGeo.paddedWidthPx / deepGeo.halfWidthPx.toFloat(),
                                            scaleY = deepGeo.paddedHeightPx / deepGeo.halfHeightPx.toFloat(),
                                            pivot = Offset.Zero,
                                        ) {
                                            drawLayer(activeDeepLayer)
                                        }
                                    }
                                    drawRect(
                                        brush = maskBrush,
                                        blendMode = BlendMode.DstIn,
                                    )
                                    canvas.restore()
                                }
                            } else {
                                translate(left = -overscanPx, top = -overscanPx) {
                                    scale(
                                        scaleX = deepGeo.paddedWidthPx / deepGeo.halfWidthPx.toFloat(),
                                        scaleY = deepGeo.paddedHeightPx / deepGeo.halfHeightPx.toFloat(),
                                        pivot = Offset.Zero,
                                    ) {
                                        drawLayer(activeDeepLayer)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        cachedOverlayBrush?.let { brush ->
            drawRect(brush = brush, alpha = intensity)
        }
        drawContent()
    }
}

