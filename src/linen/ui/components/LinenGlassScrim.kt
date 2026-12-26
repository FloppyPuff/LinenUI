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


/**
 * 全屏模态遮罩的实时硬件背景模糊（现代 `ModifierNodeElement`，零 `composed {}`）：
 * - `0.5×` 半分辨率离屏 `GraphicsLayer` + `GlassLayerRecordCache` 跳帧复用；
 * - 模糊与压暗不透明度同步跟随 [activeAlphaProvider]；
 * - 低版本、关闭开关或减弱动态效果时自动回退纯色压暗遮罩。
 */
fun Modifier.linenGlassScrim(
    backdrop: LinenGlassBackdropState? = null,
    blurRadiusDp: Dp = 32.dp,
    scrimColor: Color = Color.Black,
    scrimMaxAlpha: Float = 0.24f,
    fallbackScrimMaxAlpha: Float = 0.34f,
    activeAlphaProvider: () -> Float = { 1f },
): Modifier = this then LinenGlassScrimElement(
    backdrop = backdrop,
    blurRadiusDp = blurRadiusDp,
    scrimColor = scrimColor,
    scrimMaxAlpha = scrimMaxAlpha,
    fallbackScrimMaxAlpha = fallbackScrimMaxAlpha,
    activeAlphaProvider = activeAlphaProvider,
)

private data class LinenGlassScrimElement(
    val backdrop: LinenGlassBackdropState?,
    val blurRadiusDp: Dp,
    val scrimColor: Color,
    val scrimMaxAlpha: Float,
    val fallbackScrimMaxAlpha: Float,
    val activeAlphaProvider: () -> Float,
) : ModifierNodeElement<LinenGlassScrimNode>() {
    override fun create(): LinenGlassScrimNode = LinenGlassScrimNode(
        backdrop = backdrop,
        blurRadiusDp = blurRadiusDp,
        scrimColor = scrimColor,
        scrimMaxAlpha = scrimMaxAlpha,
        fallbackScrimMaxAlpha = fallbackScrimMaxAlpha,
        activeAlphaProvider = activeAlphaProvider,
    )

    override fun update(node: LinenGlassScrimNode) {
        node.updateParams(
            backdrop = backdrop,
            blurRadiusDp = blurRadiusDp,
            scrimColor = scrimColor,
            scrimMaxAlpha = scrimMaxAlpha,
            fallbackScrimMaxAlpha = fallbackScrimMaxAlpha,
            activeAlphaProvider = activeAlphaProvider,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "linenGlassScrim"
        properties["blurRadiusDp"] = blurRadiusDp
    }
}

private class LinenGlassScrimNode(
    private var backdrop: LinenGlassBackdropState?,
    private var blurRadiusDp: Dp,
    private var scrimColor: Color,
    private var scrimMaxAlpha: Float,
    private var fallbackScrimMaxAlpha: Float,
    private var activeAlphaProvider: () -> Float,
) : Modifier.Node(), GlobalPositionAwareModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {

    private var halfResBlurLayer: GraphicsLayer? = null
    private var layerGraphicsContext: GraphicsContext? = null
    private val effectCache = GlassRenderEffectCache()
    private val recordCache = GlassLayerRecordCache()
    private var targetCoords: LayoutCoordinates? = null
    private var targetPosInRoot: Offset = Offset.Zero

    fun updateParams(
        backdrop: LinenGlassBackdropState?,
        blurRadiusDp: Dp,
        scrimColor: Color,
        scrimMaxAlpha: Float,
        fallbackScrimMaxAlpha: Float,
        activeAlphaProvider: () -> Float,
    ) {
        this.backdrop = backdrop
        this.blurRadiusDp = blurRadiusDp
        this.scrimColor = scrimColor
        this.scrimMaxAlpha = scrimMaxAlpha
        this.fallbackScrimMaxAlpha = fallbackScrimMaxAlpha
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
        val existing = halfResBlurLayer
        if (existing != null && layerGraphicsContext === ctx) return existing
        releaseLayer()
        val created = ctx.createGraphicsLayer()
        halfResBlurLayer = created
        layerGraphicsContext = ctx
        recordCache.reset()
        return created
    }

    private fun releaseLayer() {
        val layer = halfResBlurLayer
        val ctx = layerGraphicsContext
        if (layer != null && ctx != null) {
            runCatching { ctx.releaseGraphicsLayer(layer) }
        }
        halfResBlurLayer = null
        layerGraphicsContext = null
        recordCache.reset()
    }

    override fun onDetach() {
        releaseLayer()
    }

    override fun ContentDrawScope.draw() {
        val intensity = activeAlphaProvider().coerceIn(0f, 1f)
        if (intensity <= 0.004f) {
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

        var drewBlur = false
        if (!hardwareReady) {
            releaseLayer()
        } else {
            val bd = resolvedBackdrop
            if (
                bd.hasRecordedContent &&
                !bd.isRecordingSource &&
                !bd.isPaused &&
                !isDescendantOfGlassSource(targetCoords, bd.sourceCoords) &&
                size.width >= 4f &&
                size.height >= 4f
            ) {
                val downscale = GLASS_SURFACE_RECORD_DOWNSCALE
                val halfBlurPx = glassHalfResBlurRadiusPx(
                    blurRadiusPx = blurRadiusDp.toPx(),
                    downscale = downscale,
                    minPx = 1f,
                    maxPx = 64f,
                )
                val effect = effectCache.resolve(halfBlurPx, colors.isDark)
                if (effect != null) {
                    val blurLayer = acquireLayer(currentValueOf(LocalGraphicsContext))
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
                    bd.invalidationProvider()
                    blurLayer.clip = true
                    blurLayer.renderEffect = effect
                    blurLayer.alpha = intensity
                    if (
                        recordCache.needsRecord(
                            sourceVersion = bd.sourceVersion,
                            relX = relPos.x,
                            relY = relPos.y,
                            widthPx = halfW,
                            heightPx = halfH,
                            paperColor = colors.paper,
                            effect = effect,
                        )
                    ) {
                        blurLayer.record(size = IntSize(halfW, halfH)) {
                            drawRect(colors.paper)
                            scale(scaleX = downscale, scaleY = downscale, pivot = Offset.Zero) {
                                translate(left = -relPos.x, top = -relPos.y) {
                                    drawLayer(bd.sourceLayer)
                                }
                            }
                        }
                        recordCache.markRecorded(
                            sourceVersion = bd.sourceVersion,
                            relX = relPos.x,
                            relY = relPos.y,
                            widthPx = halfW,
                            heightPx = halfH,
                            paperColor = colors.paper,
                            effect = effect,
                        )
                    }
                    scale(
                        scaleX = size.width / halfW.toFloat(),
                        scaleY = size.height / halfH.toFloat(),
                        pivot = Offset.Zero,
                    ) {
                        drawLayer(blurLayer)
                    }
                    drewBlur = true
                }
            }
        }
        val dimAlpha = (if (drewBlur) scrimMaxAlpha else fallbackScrimMaxAlpha) * intensity
        if (dimAlpha > 0.002f) {
            drawRect(scrimColor.copy(alpha = dimAlpha))
        }
        drawContent()
    }
}
