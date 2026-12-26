package linen.ui.navigation

import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import linen.ui.theme.LocalReducedMotion
import kotlin.math.abs

/**
 * 主 Tab 景深切页单帧几何（纯数学计算，可在 JVM 直接单测）。
 */
data class LinenTabPagerTransitionFrame(
    val scale: Float,
    val alpha: Float,
    val translationYDp: Float,
)

/**
 * 根据当前连续翻页位置 [pagePosition] 与页面下标 [page]，计算 `smoothstep` 景深过渡参数：
 * - 居中页保持 `scale = 1f`、`alpha = 1f`、`translationYDp = 0f`；
 * - 相邻页（`|page - pagePosition| >= 1f`）平滑收敛至微缩、轻下沉与淡出态。
 */
fun computeTabPagerTransitionFrame(
    pagePosition: Float,
    page: Int,
    minScale: Float = 0.935f,
    minAlpha: Float = 0.35f,
    maxDropDp: Float = 14f,
): LinenTabPagerTransitionFrame {
    if (!pagePosition.isFinite()) {
        return LinenTabPagerTransitionFrame(scale = 1f, alpha = 1f, translationYDp = 0f)
    }
    val distance = abs(page - pagePosition).coerceIn(0f, 1f)
    val proximity = 1f - distance
    val eased = proximity * proximity * (3f - 2f * proximity)
    return LinenTabPagerTransitionFrame(
        scale = lerp(minScale, 1f, eased),
        alpha = lerp(minAlpha, 1f, eased),
        translationYDp = lerp(maxDropDp, 0f, eased),
    )
}

/**
 * 主 Tab 切页景深过渡修饰符（现代 `ModifierNodeElement`，零 `composed {}`、120Hz 零重组）：
 * - 仅在绘制层读取 [pagerState] 连续进度，不引入实时模糊 / RenderEffect / 额外离屏层；
 * - 自动感知 [LocalReducedMotion]（或外部显式传 [reducedMotion]），开启减弱动态效果时完全直通。
 */
fun Modifier.linenTabPagerTransition(
    pagerState: PagerState,
    page: Int,
    reducedMotion: Boolean = false,
    minScale: Float = 0.935f,
    minAlpha: Float = 0.35f,
    maxDropDp: Float = 14f,
): Modifier = this then LinenTabPagerTransitionElement(
    pagerState = pagerState,
    page = page,
    reducedMotion = reducedMotion,
    minScale = minScale,
    minAlpha = minAlpha,
    maxDropDp = maxDropDp,
)

private data class LinenTabPagerTransitionElement(
    val pagerState: PagerState,
    val page: Int,
    val reducedMotion: Boolean,
    val minScale: Float,
    val minAlpha: Float,
    val maxDropDp: Float,
) : ModifierNodeElement<LinenTabPagerTransitionNode>() {
    override fun create(): LinenTabPagerTransitionNode = LinenTabPagerTransitionNode(
        pagerState = pagerState,
        page = page,
        reducedMotion = reducedMotion,
        minScale = minScale,
        minAlpha = minAlpha,
        maxDropDp = maxDropDp,
    )

    override fun update(node: LinenTabPagerTransitionNode) {
        node.updateParams(
            pagerState = pagerState,
            page = page,
            reducedMotion = reducedMotion,
            minScale = minScale,
            minAlpha = minAlpha,
            maxDropDp = maxDropDp,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "linenTabPagerTransition"
        properties["page"] = page
        properties["reducedMotion"] = reducedMotion
    }
}

private class LinenTabPagerTransitionNode(
    private var pagerState: PagerState,
    private var page: Int,
    private var reducedMotion: Boolean,
    private var minScale: Float,
    private var minAlpha: Float,
    private var maxDropDp: Float,
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {

    private val layerBlock: GraphicsLayerScope.() -> Unit = {
        if (reducedMotion || currentValueOf(LocalReducedMotion)) {
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
            translationY = 0f
        } else {
            val pos = pagerState.currentPage + pagerState.currentPageOffsetFraction
            val frame = computeTabPagerTransitionFrame(
                pagePosition = pos,
                page = page,
                minScale = minScale,
                minAlpha = minAlpha,
                maxDropDp = maxDropDp,
            )
            scaleX = frame.scale
            scaleY = frame.scale
            alpha = frame.alpha
            translationY = frame.translationYDp.dp.toPx()
        }
    }

    fun updateParams(
        pagerState: PagerState,
        page: Int,
        reducedMotion: Boolean,
        minScale: Float,
        minAlpha: Float,
        maxDropDp: Float,
    ) {
        this.pagerState = pagerState
        this.page = page
        this.reducedMotion = reducedMotion
        this.minScale = minScale
        this.minAlpha = minAlpha
        this.maxDropDp = maxDropDp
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
