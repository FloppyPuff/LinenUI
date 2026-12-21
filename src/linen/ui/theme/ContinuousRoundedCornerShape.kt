package linen.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Figma / iOS 连续圆角默认平滑度（60% 最接近 iOS continuous corner）。 */
const val CONTINUOUS_CORNER_DEFAULT_SMOOTHING = 0.6f

/** 小于该 DP 半径时平滑度开始线性衰减；达到该值后使用完整平滑度。 */
const val CONTINUOUS_CORNER_MIN_RADIUS_DP = 8f

/** 半径达到短边 42% 时开始向胶囊圆角平滑衰减。 */
const val CONTINUOUS_CORNER_PILL_RADIUS_RATIO = 0.42f

private const val SMALL_RADIUS_FADE_FLOOR_RATIO = 0.5f
private const val PILL_RADIUS_FULL_RATIO = 0.5f
private const val DEFAULT_MIN_SMOOTH_RADIUS_REFERENCE = 8f
private const val EPSILON = 0.001f
internal const val OUTLINE_CACHE_LIMIT = 32

/**
 * 连续平滑度权重（0..1），由小半径区间与近胶囊区间两段连续线性衰减相乘得到：
 * - 小半径：radius <= 50% * minSmoothRadiusPx 时为 0；线性升至 minSmoothRadiusPx 时为 1；
 * - 近胶囊：radius / minSide <= 42% 时为 1；线性降至 50% 短边（全胶囊）时为 0。
 * 边界处函数值连续，不会出现跨阈值跳变；后续仍由 Figma 过渡预算 clamp 进一步自然收束。
 */
internal fun continuousCornerSmoothingWeight(
    radius: Float,
    minSide: Float,
    minSmoothRadiusPx: Float,
): Float {
    if (radius <= EPSILON || minSide <= EPSILON) return 0f
    val smallFactor = if (minSmoothRadiusPx <= EPSILON) {
        1f
    } else {
        val fadeFloor = minSmoothRadiusPx * SMALL_RADIUS_FADE_FLOOR_RATIO
        val span = (minSmoothRadiusPx - fadeFloor).coerceAtLeast(EPSILON)
        ((radius - fadeFloor) / span).coerceIn(0f, 1f)
    }
    if (smallFactor <= 0f) return 0f
    val ratio = radius / minSide
    val capsuleFactor = when {
        ratio <= CONTINUOUS_CORNER_PILL_RADIUS_RATIO -> 1f
        ratio >= PILL_RADIUS_FULL_RATIO -> 0f
        else -> {
            val span = (PILL_RADIUS_FULL_RATIO - CONTINUOUS_CORNER_PILL_RADIUS_RATIO)
                .coerceAtLeast(EPSILON)
            ((PILL_RADIUS_FULL_RATIO - ratio) / span).coerceIn(0f, 1f)
        }
    }
    if (capsuleFactor <= 0f) return 0f
    return (smallFactor * capsuleFactor).coerceIn(0f, 1f)
}

private fun desiredCornerExtension(
    radius: Float,
    minSide: Float,
    minSmoothRadiusPx: Float,
    requestedSmoothing: Float,
): Float {
    if (radius <= EPSILON || requestedSmoothing <= EPSILON) return 0f
    val weight = continuousCornerSmoothingWeight(radius, minSide, minSmoothRadiusPx)
    val weightedSmoothing = requestedSmoothing * weight
    return if (weightedSmoothing > EPSILON) radius * weightedSmoothing else 0f
}

/**
 * 构建 Figma / iOS Corner Smoothing 连续圆角矩形路径。
 *
 * - 复用传入的 [outPath]（内部 `reset()` 后原地写入），热路径零 `Path`、零数组、零对象分配；
 * - 四角独立半径，允许 0dp 直角（如仅顶部圆角的底部 Sheet）；
 * - 相邻角平滑过渡段按每边可用余量严格分配并 clamp，杜绝过渡段重叠/自相交；
 * - 小半径（[minSmoothRadiusPx] 的 50%→100% 区间）与接近胶囊（短边 42%→50% 区间）采用连续线性衰减，
 *   避免硬阈值跳变；半径低于 50% 阈值或达到全胶囊（50% 短边）时平滑度衰减为 0，自然退化为标准圆角；
 * - 中央圆弧采用 ≤90° 的精确三次贝塞尔弧段近似（避免 `Path.arcTo(Rect)` 逐帧分配 Rect），
 *   所有段仅使用 `moveTo / lineTo / cubicTo / close`，满足 120Hz 逐帧零 GC 分配；
 * - 返回值表示是否存在启用连续平滑的角；全部平滑度衰减为 0 时返回 false（路径仍为标准圆角轮廓）。
 *
 * 所有尺寸/半径/阈值单位一致（运行时为像素；[minSmoothRadiusPx] 由调用方按当前 density 传入 `8.dp.toPx()`）。
 */
internal fun buildContinuousRoundedRectPath(
    outPath: Path,
    width: Float,
    height: Float,
    topLeftRadius: Float,
    topRightRadius: Float,
    bottomRightRadius: Float,
    bottomLeftRadius: Float,
    left: Float = 0f,
    top: Float = 0f,
    smoothing: Float = CONTINUOUS_CORNER_DEFAULT_SMOOTHING,
    minSmoothRadiusPx: Float = DEFAULT_MIN_SMOOTH_RADIUS_REFERENCE,
): Boolean {
    outPath.reset()
    val w = if (width.isFinite()) width.coerceAtLeast(0f) else 0f
    val h = if (height.isFinite()) height.coerceAtLeast(0f) else 0f
    if (w <= EPSILON || h <= EPSILON) return false

    val maxRadius = min(w, h) / 2f
    var rTL = sanitizeRadius(topLeftRadius, maxRadius)
    var rTR = sanitizeRadius(topRightRadius, maxRadius)
    var rBR = sanitizeRadius(bottomRightRadius, maxRadius)
    var rBL = sanitizeRadius(bottomLeftRadius, maxRadius)

    // 防御性边缘归一化（单角已夹紧到短边一半，极端浮点情况下再统一缩放）
    var radiusScale = 1f
    var pairSum = rTL + rTR
    if (pairSum > w + EPSILON && pairSum > EPSILON) radiusScale = min(radiusScale, (w / pairSum).coerceIn(0f, 1f))
    pairSum = rBL + rBR
    if (pairSum > w + EPSILON && pairSum > EPSILON) radiusScale = min(radiusScale, (w / pairSum).coerceIn(0f, 1f))
    pairSum = rTL + rBL
    if (pairSum > h + EPSILON && pairSum > EPSILON) radiusScale = min(radiusScale, (h / pairSum).coerceIn(0f, 1f))
    pairSum = rTR + rBR
    if (pairSum > h + EPSILON && pairSum > EPSILON) radiusScale = min(radiusScale, (h / pairSum).coerceIn(0f, 1f))
    if (radiusScale < 1f) {
        rTL *= radiusScale
        rTR *= radiusScale
        rBR *= radiusScale
        rBL *= radiusScale
    }

    val minSide = min(w, h)
    val requestedSmoothing = if (smoothing.isFinite()) smoothing.coerceIn(0f, 1f) else 0f
    val threshold = if (minSmoothRadiusPx.isFinite()) minSmoothRadiusPx.coerceAtLeast(0f) else 0f

    var eTL = desiredCornerExtension(rTL, minSide, threshold, requestedSmoothing)
    var eTR = desiredCornerExtension(rTR, minSide, threshold, requestedSmoothing)
    var eBR = desiredCornerExtension(rBR, minSide, threshold, requestedSmoothing)
    var eBL = desiredCornerExtension(rBL, minSide, threshold, requestedSmoothing)

    // 每边可用额外空间 = 边长 - 两侧基础半径；若两角过渡段需求超出余量，按需求比例压缩两侧延伸，
    // 之后每角取其在两条邻边上允许值（顺序处理只会继续减小，最终 p 之和绝不会超过边长度）。
    var extraSpace = (w - rTL - rTR).coerceAtLeast(0f)
    var sum = eTL + eTR
    if (sum > extraSpace + EPSILON && sum > EPSILON) {
        val scale = (extraSpace / sum).coerceIn(0f, 1f)
        eTL *= scale
        eTR *= scale
    }
    extraSpace = (h - rTR - rBR).coerceAtLeast(0f)
    sum = eTR + eBR
    if (sum > extraSpace + EPSILON && sum > EPSILON) {
        val scale = (extraSpace / sum).coerceIn(0f, 1f)
        eTR *= scale
        eBR *= scale
    }
    extraSpace = (w - rBR - rBL).coerceAtLeast(0f)
    sum = eBR + eBL
    if (sum > extraSpace + EPSILON && sum > EPSILON) {
        val scale = (extraSpace / sum).coerceIn(0f, 1f)
        eBR *= scale
        eBL *= scale
    }
    extraSpace = (h - rBL - rTL).coerceAtLeast(0f)
    sum = eBL + eTL
    if (sum > extraSpace + EPSILON && sum > EPSILON) {
        val scale = (extraSpace / sum).coerceIn(0f, 1f)
        eBL *= scale
        eTL *= scale
    }

    val hasSmoothing = eTL > EPSILON || eTR > EPSILON || eBR > EPSILON || eBL > EPSILON
    val l = left
    val t = top
    val r = l + w
    val b = t + h

    if (rTL <= EPSILON && rTR <= EPSILON && rBR <= EPSILON && rBL <= EPSILON) {
        outPath.moveTo(l, t)
        outPath.lineTo(r, t)
        outPath.lineTo(r, b)
        outPath.lineTo(l, b)
        outPath.close()
        return false
    }

    val pTL = rTL + eTL
    val pTR = rTR + eTR
    val pBR = rBR + eBR
    val pBL = rBL + eBL

    // 顺时针闭合路径：从 TL 角结束后的上边起点开始
    outPath.moveTo(l + pTL, t)
    // 上边 -> TR 角
    outPath.lineTo(r - pTR, t)
    emitContinuousCorner(outPath, r, t, inX = 1f, inY = 0f, outX = 0f, outY = 1f, radius = rTR, extension = eTR)
    // 右边 -> BR 角
    outPath.lineTo(r, b - pBR)
    emitContinuousCorner(outPath, r, b, inX = 0f, inY = 1f, outX = -1f, outY = 0f, radius = rBR, extension = eBR)
    // 下边 -> BL 角
    outPath.lineTo(l + pBL, b)
    emitContinuousCorner(outPath, l, b, inX = -1f, inY = 0f, outX = 0f, outY = -1f, radius = rBL, extension = eBL)
    // 左边 -> TL 角
    outPath.lineTo(l, t + pTL)
    emitContinuousCorner(outPath, l, t, inX = 0f, inY = -1f, outX = 1f, outY = 0f, radius = rTL, extension = eTL)
    outPath.close()

    return hasSmoothing
}

private fun sanitizeRadius(value: Float, maxRadius: Float): Float =
    if (value.isFinite()) value.coerceIn(0f, maxRadius.coerceAtLeast(0f)) else 0f

private fun toRadians(degrees: Double): Double = degrees * PI / 180.0

private fun emitContinuousCorner(
    outPath: Path,
    vertexX: Float,
    vertexY: Float,
    inX: Float,
    inY: Float,
    outX: Float,
    outY: Float,
    radius: Float,
    extension: Float,
) {
    if (radius <= EPSILON) return
    val r = radius
    val e = extension.coerceIn(0f, r.coerceAtLeast(0f))
    val effectiveSmoothing = if (r > EPSILON) (e / r).coerceIn(0f, 1f) else 0f
    val p = r + e
    if (p <= EPSILON) return
    val arcMeasureDegrees = 90f * (1f - effectiveSmoothing)
    val angleAlpha = (90f - arcMeasureDegrees) / 2f
    val p3ToP4 = r * tan(toRadians((angleAlpha / 2f).toDouble())).toFloat()
    val beta = 45f * effectiveSmoothing
    val c = p3ToP4 * cos(toRadians(beta.toDouble())).toFloat()
    val d = c * tan(toRadians(beta.toDouble())).toFloat()
    val arcSectionLength = (sin(toRadians((arcMeasureDegrees / 2f).toDouble())) * r * sqrt(2.0)).toFloat()
    val b = ((p - arcSectionLength - c - d) / 3f).coerceAtLeast(0f)
    val a = 2f * b
    val hasCurvedShoulder = effectiveSmoothing > EPSILON && (a > EPSILON || b > EPSILON || c > EPSILON || d > EPSILON)

    val s0x = vertexX - inX * p
    val s0y = vertexY - inY * p
    val s3x = vertexX + outX * p
    val s3y = vertexY + outY * p
    val centerX = vertexX - inX * r + outX * r
    val centerY = vertexY - inY * r + outY * r
    val s1x = s0x + inX * (a + b + c) + outX * d
    val s1y = s0y + inY * (a + b + c) + outY * d
    val s2x = s3x - inX * d - outX * (a + b + c)
    val s2y = s3y - inY * d - outY * (a + b + c)

    if (hasCurvedShoulder) {
        outPath.cubicTo(
            s0x + inX * a,
            s0y + inY * a,
            s0x + inX * (a + b),
            s0y + inY * (a + b),
            s1x,
            s1y,
        )
    }

    if (arcMeasureDegrees > EPSILON) {
        // 中央圆弧：≤90° 三次贝塞尔弧段近似，避免 Path.arcTo(Rect) 的逐帧 Rect 分配
        val startAngle = atan2((s1y - centerY).toDouble(), (s1x - centerX).toDouble())
        val sweepRadians = arcMeasureDegrees * PI / 180.0
        val endAngle = startAngle + sweepRadians
        val startTanX = -sin(startAngle)
        val startTanY = cos(startAngle)
        val endTanX = -sin(endAngle)
        val endTanY = cos(endAngle)
        val handle = (4.0 / 3.0) * tan(sweepRadians / 4.0) * r.toDouble()
        outPath.cubicTo(
            (s1x + startTanX * handle).toFloat(),
            (s1y + startTanY * handle).toFloat(),
            (s2x - endTanX * handle).toFloat(),
            (s2y - endTanY * handle).toFloat(),
            s2x,
            s2y,
        )
    }

    if (hasCurvedShoulder) {
        outPath.cubicTo(
            s2x + inX * d + outX * c,
            s2y + inY * d + outY * c,
            s2x + inX * d + outX * (b + c),
            s2y + inY * d + outY * (b + c),
            s3x,
            s3y,
        )
    }
}

internal data class OutlineCacheKey(
    val width: Float,
    val height: Float,
    val topLeft: Float,
    val topRight: Float,
    val bottomRight: Float,
    val bottomLeft: Float,
    val minSmoothRadiusPx: Float,
)

/**
 * 线程安全的有界 Outline 环形缓存：
 * - 每次缓存未命中都通过 [pathFactory] 创建全新的 `Path` 实例并写入 `Outline.Generic`；
 * - 淘汰旧项只覆盖环形数组中的引用，绝不 `reset()` / 复用被淘汰的 `Path`，
 *   因此仍被其他 DrawNode / 组合树持有的旧 `Outline` 路径始终有效，不会被后续尺寸污染；
 * - 读、写与重复键回填均在同一锁内完成，适配共享单例 Shape 的并发测量/合成场景；
 * - 默认容量 [OUTLINE_CACHE_LIMIT]（32），避免多高度卡片页面缓存抖动。
 */
internal class ContinuousOutlineCache(
    private val capacity: Int = OUTLINE_CACHE_LIMIT,
    private val pathFactory: () -> Path = { Path() },
) {
    init {
        require(capacity > 0) { "ContinuousOutlineCache capacity must be > 0" }
    }

    private val lock = Any()
    private val keys = arrayOfNulls<OutlineCacheKey>(capacity)
    private val outlines = arrayOfNulls<Outline>(capacity)
    private var size = 0
    private var nextIndex = 0

    fun getOrCreate(
        key: OutlineCacheKey,
        buildPath: (Path) -> Unit,
    ): Outline {
        synchronized(lock) {
            for (i in 0 until size) {
                if (keys[i] == key) return outlines[i]!!
            }
        }
        val newPath = pathFactory()
        buildPath(newPath)
        val newOutline = Outline.Generic(newPath)
        synchronized(lock) {
            // 并发场景下另一线程可能已先写入同一 key：直接复用已有 Outline，新 Path 交给 GC（不 reset）
            for (i in 0 until size) {
                if (keys[i] == key) return outlines[i]!!
            }
            if (size < capacity) {
                keys[size] = key
                outlines[size] = newOutline
                size++
            } else {
                // 仅替换槽位引用；被淘汰的旧 Outline/Path 保持原样，绝不 reset 或复用
                keys[nextIndex] = key
                outlines[nextIndex] = newOutline
                nextIndex = (nextIndex + 1) % capacity
            }
        }
        return newOutline
    }

    internal fun cachedCount(): Int = synchronized(lock) { size }
}

/**
 * 不可变连续圆角 Shape：
 * - 四角独立 `CornerSize` + 平滑度 `smoothing`（默认 0.6）；
 * - 按布局方向自动映射 start/end 物理角；
 * - 内部使用有界线程安全 FIFO 环形缓存保存最多 32 个尺寸的 `Outline.Generic`；
 * - 提供 [shadowCompatibleShape] 供阴影层退化为标准 `RoundedCornerShape`，规避 API 26–28 通用路径投影问题。
 */
@Immutable
class ContinuousRoundedCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
    smoothing: Float = CONTINUOUS_CORNER_DEFAULT_SMOOTHING,
) : CornerBasedShape(
    topStart = topStart,
    topEnd = topEnd,
    bottomEnd = bottomEnd,
    bottomStart = bottomStart,
) {
    val smoothing: Float = smoothing.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    private val cornerDpReferences: FloatArray? = extractCornerDpReferences(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
    )
    private val outlineCache = ContinuousOutlineCache()

    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        if (!size.width.isFinite() || !size.height.isFinite() || size.width <= 0f || size.height <= 0f) {
            val w = if (size.width.isFinite()) size.width.coerceAtLeast(0f) else 0f
            val h = if (size.height.isFinite()) size.height.coerceAtLeast(0f) else 0f
            return Outline.Rectangle(Rect(0f, 0f, w, h))
        }
        val radiusSum = topStart + topEnd + bottomEnd + bottomStart
        if (!radiusSum.isFinite() || radiusSum <= 0f) {
            return Outline.Rectangle(size.toRect())
        }
        val ltr = layoutDirection == LayoutDirection.Ltr
        val tl = if (ltr) topStart else topEnd
        val tr = if (ltr) topEnd else topStart
        val br = if (ltr) bottomEnd else bottomStart
        val bl = if (ltr) bottomStart else bottomEnd

        val minSmoothRadiusPx = resolveMinSmoothRadiusPx(
            topStart = topStart,
            topEnd = topEnd,
            bottomEnd = bottomEnd,
            bottomStart = bottomStart,
        )
        val cacheKey = OutlineCacheKey(
            width = size.width,
            height = size.height,
            topLeft = tl,
            topRight = tr,
            bottomRight = br,
            bottomLeft = bl,
            minSmoothRadiusPx = minSmoothRadiusPx,
        )
        return outlineCache.getOrCreate(cacheKey) { path ->
            buildContinuousRoundedRectPath(
                outPath = path,
                width = size.width,
                height = size.height,
                topLeftRadius = tl,
                topRightRadius = tr,
                bottomRightRadius = br,
                bottomLeftRadius = bl,
                smoothing = smoothing,
                minSmoothRadiusPx = minSmoothRadiusPx,
            )
        }
    }

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize,
    ): ContinuousRoundedCornerShape = ContinuousRoundedCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
        smoothing = smoothing,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ContinuousRoundedCornerShape) return false
        if (topStart != other.topStart) return false
        if (topEnd != other.topEnd) return false
        if (bottomEnd != other.bottomEnd) return false
        if (bottomStart != other.bottomStart) return false
        return smoothing == other.smoothing
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + smoothing.hashCode()
        return result
    }

    override fun toString(): String =
        "ContinuousRoundedCornerShape(topStart = $topStart, topEnd = $topEnd, " +
            "bottomEnd = $bottomEnd, bottomStart = $bottomStart, smoothing = $smoothing)"

    private fun resolveMinSmoothRadiusPx(
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
    ): Float {
        val refs = cornerDpReferences ?: return DEFAULT_MIN_SMOOTH_RADIUS_REFERENCE
        val scale = densityScale(refs[0], topStart)
            ?: densityScale(refs[1], topEnd)
            ?: densityScale(refs[2], bottomEnd)
            ?: densityScale(refs[3], bottomStart)
            ?: return DEFAULT_MIN_SMOOTH_RADIUS_REFERENCE
        return CONTINUOUS_CORNER_MIN_RADIUS_DP * scale
    }
}

private fun densityScale(dp: Float, px: Float): Float? {
    if (dp <= 0f || px <= 0f) return null
    val scale = px / dp
    return if (scale.isFinite() && scale > 0f) scale else null
}

/** 创建四角同半径的连续圆角 Shape。 */
fun ContinuousRoundedCornerShape(
    radius: Dp,
    smoothing: Float = CONTINUOUS_CORNER_DEFAULT_SMOOTHING,
): ContinuousRoundedCornerShape = ContinuousRoundedCornerShape(
    topStart = CornerSize(radius),
    topEnd = CornerSize(radius),
    bottomEnd = CornerSize(radius),
    bottomStart = CornerSize(radius),
    smoothing = smoothing,
)

/** 创建四角独立半径（Dp）的连续圆角 Shape；未传的角默认 0dp。 */
fun ContinuousRoundedCornerShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
    smoothing: Float = CONTINUOUS_CORNER_DEFAULT_SMOOTHING,
): ContinuousRoundedCornerShape = ContinuousRoundedCornerShape(
    topStart = CornerSize(topStart),
    topEnd = CornerSize(topEnd),
    bottomEnd = CornerSize(bottomEnd),
    bottomStart = CornerSize(bottomStart),
    smoothing = smoothing,
)

/**
 * 阴影层专用 Shape：连续圆角退化为同半径标准 [RoundedCornerShape]（走原生 `Outline.Rounded` 投影），
 * 仅用于 `Modifier.shadow`；`clip` / `background` / `border` 仍使用连续圆角本体。
 */
internal fun Shape.shadowCompatibleShape(): Shape = when (this) {
    is ContinuousRoundedCornerShape -> RoundedCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
    )
    else -> this
}

private fun extractCornerDpReferences(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
): FloatArray? {
    val corners = arrayOf(topStart, topEnd, bottomEnd, bottomStart)
    val references = FloatArray(4)
    var found = false
    for (i in corners.indices) {
        val value = ((corners[i] as? InspectableValue)?.valueOverride as? Dp)?.value
        if (value != null && value.isFinite() && value > 0f) {
            references[i] = value
            found = true
        }
    }
    return if (found) references else null
}
