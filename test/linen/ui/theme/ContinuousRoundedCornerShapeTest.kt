package linen.ui.theme

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class ContinuousRoundedCornerShapeTest {

    private fun buildPath(
        path: RecordingPath,
        width: Float,
        height: Float,
        topLeft: Float,
        topRight: Float = topLeft,
        bottomRight: Float = topLeft,
        bottomLeft: Float = topLeft,
        left: Float = 0f,
        top: Float = 0f,
        smoothing: Float = 0.6f,
        minSmoothRadiusPx: Float = 8f,
    ): Boolean = buildContinuousRoundedRectPath(
        outPath = path,
        width = width,
        height = height,
        topLeftRadius = topLeft,
        topRightRadius = topRight,
        bottomRightRadius = bottomRight,
        bottomLeftRadius = bottomLeft,
        left = left,
        top = top,
        smoothing = smoothing,
        minSmoothRadiusPx = minSmoothRadiusPx,
    )

    private fun assertClosedAndWithinBounds(
        path: RecordingPath,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
    ) {
        assertTrue("路径必须闭合", path.closed)
        assertEquals(path.startX, path.currentX, 0.05f)
        assertEquals(path.startY, path.currentY, 0.05f)
        val bounds = path.getBounds()
        assertTrue("minX 越界: ${bounds.left}", bounds.left >= left - 0.05f)
        assertTrue("minY 越界: ${bounds.top}", bounds.top >= top - 0.05f)
        assertTrue("maxX 越界: ${bounds.right}", bounds.right <= left + width + 0.05f)
        assertTrue("maxY 越界: ${bounds.bottom}", bounds.bottom <= top + height + 0.05f)
    }

    @Test
    fun `four equal corners produce symmetrical continuous path`() {
        val path = RecordingPath()
        val smoothed = buildPath(path, width = 240f, height = 160f, topLeft = 24f)
        assertTrue(smoothed)
        assertEquals(1, path.moveCount)
        assertEquals(4, path.lineCount)
        // 每角：两段过渡 cubic + 一段圆弧 cubic
        assertEquals(12, path.cubicCount)
        assertClosedAndWithinBounds(path, 0f, 0f, 240f, 160f)
    }

    @Test
    fun `top corners only with zero bottom radii stays flat at bottom`() {
        val path = RecordingPath()
        val smoothed = buildPath(
            path,
            width = 320f,
            height = 480f,
            topLeft = 20f,
            topRight = 20f,
            bottomRight = 0f,
            bottomLeft = 0f,
        )
        assertTrue(smoothed)
        assertEquals(6, path.cubicCount)
        assertEquals(4, path.lineCount)
        assertClosedAndWithinBounds(path, 0f, 0f, 320f, 480f)
    }

    @Test
    fun `single top-left corner and other zeros keeps closure`() {
        val path = RecordingPath()
        val smoothed = buildPath(
            path,
            width = 200f,
            height = 120f,
            topLeft = 24f,
            topRight = 0f,
            bottomRight = 0f,
            bottomLeft = 0f,
        )
        assertTrue(smoothed)
        assertEquals(3, path.cubicCount)
        assertClosedAndWithinBounds(path, 0f, 0f, 200f, 120f)
    }

    @Test
    fun `narrow and short sizes clamp radii and stay within bounds`() {
        val cases = listOf(
            Triple(12f, 200f, 24f),
            Triple(200f, 12f, 24f),
            Triple(30f, 24f, 24f),
            Triple(0.5f, 0.5f, 100f),
        )
        cases.forEach { (width, height, radius) ->
            val path = RecordingPath()
            val smoothed = buildPath(path, width = width, height = height, topLeft = radius)
            assertFalse("极窄/极矮尺寸应退化为标准圆角", smoothed)
            // 标准圆角：每角 1 段 90° 圆弧近似 cubic
            assertEquals(4, path.cubicCount)
            assertClosedAndWithinBounds(path, 0f, 0f, width, height)
        }
    }

    @Test
    fun `adjacent transition budgets clamp on tight edges without overflow`() {
        val path = RecordingPath()
        val smoothed = buildPath(path, width = 70f, height = 70f, topLeft = 24f)
        assertTrue(smoothed)
        assertEquals(12, path.cubicCount)
        assertClosedAndWithinBounds(path, 0f, 0f, 70f, 70f)
    }

    @Test
    fun `small radius fade floor degrades and mid band stays continuous`() {
        val atFloor = RecordingPath()
        assertFalse(buildPath(atFloor, width = 400f, height = 300f, topLeft = 4f))
        assertEquals(4, atFloor.cubicCount)
        assertClosedAndWithinBounds(atFloor, 0f, 0f, 400f, 300f)

        val inBand = RecordingPath()
        assertTrue(buildPath(inBand, width = 400f, height = 300f, topLeft = 5f))
        assertEquals(12, inBand.cubicCount)
        assertClosedAndWithinBounds(inBand, 0f, 0f, 400f, 300f)
    }

    @Test
    fun `full capsule radius degrades to standard rounded rect`() {
        val capsulePath = RecordingPath()
        val capsuleSmoothed = buildPath(capsulePath, width = 200f, height = 100f, topLeft = 50f)
        assertFalse(capsuleSmoothed)
        assertEquals(4, capsulePath.cubicCount)
        assertClosedAndWithinBounds(capsulePath, 0f, 0f, 200f, 100f)

        val justBelowPath = RecordingPath()
        val justBelowSmoothed = buildPath(justBelowPath, width = 200f, height = 100f, topLeft = 49f)
        assertTrue(justBelowSmoothed)
        assertEquals(12, justBelowPath.cubicCount)
        assertClosedAndWithinBounds(justBelowPath, 0f, 0f, 200f, 100f)
    }

    @Test
    fun `smoothing weight transitions continuously across small and capsule boundaries`() {
        // 小半径 4dp → 8dp 线性
        assertEquals(0f, continuousCornerSmoothingWeight(radius = 3.9f, minSide = 300f, minSmoothRadiusPx = 8f), 0.0001f)
        assertEquals(0f, continuousCornerSmoothingWeight(radius = 4f, minSide = 300f, minSmoothRadiusPx = 8f), 0.0001f)
        assertEquals(0.25f, continuousCornerSmoothingWeight(radius = 5f, minSide = 300f, minSmoothRadiusPx = 8f), 0.001f)
        assertEquals(0.50f, continuousCornerSmoothingWeight(radius = 6f, minSide = 300f, minSmoothRadiusPx = 8f), 0.001f)
        assertEquals(0.75f, continuousCornerSmoothingWeight(radius = 7f, minSide = 300f, minSmoothRadiusPx = 8f), 0.001f)
        assertEquals(1f, continuousCornerSmoothingWeight(radius = 8f, minSide = 300f, minSmoothRadiusPx = 8f), 0.0001f)
        assertEquals(1f, continuousCornerSmoothingWeight(radius = 9f, minSide = 300f, minSmoothRadiusPx = 8f), 0.0001f)
        val smallNear = continuousCornerSmoothingWeight(radius = 7.99f, minSide = 300f, minSmoothRadiusPx = 8f)
        val smallFar = continuousCornerSmoothingWeight(radius = 8.01f, minSide = 300f, minSmoothRadiusPx = 8f)
        assertTrue(abs(smallNear - smallFar) < 0.01f)

        // 胶囊 42% → 50% 线性衰减
        assertEquals(1f, continuousCornerSmoothingWeight(42f, minSide = 100f, minSmoothRadiusPx = 8f), 0.001f)
        assertEquals(0.5f, continuousCornerSmoothingWeight(46f, minSide = 100f, minSmoothRadiusPx = 8f), 0.001f)
        assertEquals(0.125f, continuousCornerSmoothingWeight(49f, minSide = 100f, minSmoothRadiusPx = 8f), 0.001f)
        assertEquals(0f, continuousCornerSmoothingWeight(50f, minSide = 100f, minSmoothRadiusPx = 8f), 0.0001f)
        val capsuleNear = continuousCornerSmoothingWeight(41.999f, minSide = 100f, minSmoothRadiusPx = 8f)
        val capsuleFar = continuousCornerSmoothingWeight(42.001f, minSide = 100f, minSmoothRadiusPx = 8f)
        assertTrue(abs(capsuleNear - capsuleFar) < 0.01f)
        val fullNear = continuousCornerSmoothingWeight(49.999f, minSide = 100f, minSmoothRadiusPx = 8f)
        val fullFar = continuousCornerSmoothingWeight(50.001f, minSide = 100f, minSmoothRadiusPx = 8f)
        assertTrue(abs(fullNear - fullFar) < 0.01f)
    }

    @Test
    fun `short grouped cards keep continuous smoothing across 52 and 56 dp heights`() {
        val weight52 = continuousCornerSmoothingWeight(radius = 24f, minSide = 52f, minSmoothRadiusPx = 8f)
        val weight56 = continuousCornerSmoothingWeight(radius = 24f, minSide = 56f, minSmoothRadiusPx = 8f)
        assertTrue("52dp 卡不应被硬阈值退化", weight52 > 0.4f)
        assertTrue("56dp 卡不应被硬阈值退化", weight56 > 0.8f)
        assertTrue(weight56 > weight52)

        val path52 = RecordingPath()
        val path56 = RecordingPath()
        assertTrue(buildPath(path52, width = 300f, height = 52f, topLeft = 24f))
        assertTrue(buildPath(path56, width = 300f, height = 56f, topLeft = 24f))
        assertEquals(12, path52.cubicCount)
        assertEquals(12, path56.cubicCount)
        assertClosedAndWithinBounds(path52, 0f, 0f, 300f, 52f)
        assertClosedAndWithinBounds(path56, 0f, 0f, 300f, 56f)
    }

    @Test
    fun `reused path supports asymmetric container radii and extreme sizes without overflow`() {
        val path = RecordingPath()

        // 模拟分组设置项仅上圆角 24dp 起点（360x54，非对称四角）
        buildPath(
            path,
            width = 360f,
            height = 54f,
            topLeft = 24f,
            topRight = 24f,
            bottomRight = 0f,
            bottomLeft = 0f,
            left = 10f,
            top = 20f,
        )
        assertEquals(1, path.resetCount)
        assertTrue(path.cubicCount in 4..12)
        assertClosedAndWithinBounds(path, 10f, 20f, 360f, 54f)

        // 复用同一 Path 原地重写：飞行中段 28dp 全圆角
        buildPath(
            path,
            width = 380f,
            height = 900f,
            topLeft = 28f,
            left = 5f,
            top = 40f,
        )
        assertEquals(2, path.resetCount)
        assertEquals(12, path.cubicCount)
        assertClosedAndWithinBounds(path, 5f, 40f, 380f, 900f)

        // 复用同一 Path 写入极端小尺寸与超大半径：必须自动 clamp 且不越界
        val extremeSmoothed = buildPath(
            path,
            width = 1.5f,
            height = 0.8f,
            topLeft = 999f,
            minSmoothRadiusPx = 24f,
        )
        assertFalse(extremeSmoothed)
        assertEquals(3, path.resetCount)
        assertClosedAndWithinBounds(path, 0f, 0f, 1.5f, 0.8f)
    }

    @Test
    fun `zero radii draw plain closed rectangle`() {
        val path = RecordingPath()
        val smoothed = buildPath(
            path,
            width = 100f,
            height = 80f,
            topLeft = 0f,
            left = 10f,
            top = 20f,
        )
        assertFalse(smoothed)
        assertEquals(0, path.cubicCount)
        assertClosedAndWithinBounds(path, 10f, 20f, 100f, 80f)
    }

    @Test
    fun `shape default smoothing equality and copy are stable`() {
        val shape = ContinuousRoundedCornerShape(24.dp)
        val copy = shape.copy()
        assertEquals(0.6f, shape.smoothing, 0.0001f)
        assertEquals(shape, copy)
        assertEquals(shape.hashCode(), copy.hashCode())
        assertEquals(shape, shape.copy(topStart = CornerSize(24.dp)))

        val changed = shape.copy(topStart = CornerSize(12.dp))
        assertNotEquals(shape, changed)

        val sheet = ContinuousRoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        assertNotEquals(shape, sheet)
        assertEquals(0f, sheet.bottomStart.toPx(androidx.compose.ui.geometry.Size(100f, 100f), density1x), 0.01f)
    }

    @Test
    fun `shadow compatible shape extracts standard rounded corners`() {
        val shape = ContinuousRoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        val shadowShape = shape.shadowCompatibleShape()
        assertTrue(shadowShape is RoundedCornerShape)
        val rounded = shadowShape as RoundedCornerShape
        assertEquals(CornerSize(20.dp), rounded.topStart)
        assertEquals(CornerSize(20.dp), rounded.topEnd)
        assertEquals(CornerSize(0.dp), rounded.bottomEnd)
        assertEquals(CornerSize(0.dp), rounded.bottomStart)

        val circle = androidx.compose.foundation.shape.CircleShape
        assertEquals(circle, circle.shadowCompatibleShape())
    }

    @Test
    fun `cache eviction never resets retained outline paths and recreates fresh paths`() {
        assertEquals(32, OUTLINE_CACHE_LIMIT)
        val createdPaths = ArrayList<RecordingPath>()
        val cache = ContinuousOutlineCache(
            pathFactory = { RecordingPath().also { createdPaths.add(it) } },
        )

        fun keyFor(width: Float, height: Float) = OutlineCacheKey(
            width = width,
            height = height,
            topLeft = 20f,
            topRight = 20f,
            bottomRight = 20f,
            bottomLeft = 20f,
            minSmoothRadiusPx = 8f,
        )

        fun buildFor(key: OutlineCacheKey, path: Path) {
            buildContinuousRoundedRectPath(
                outPath = path,
                width = key.width,
                height = key.height,
                topLeftRadius = key.topLeft,
                topRightRadius = key.topRight,
                bottomRightRadius = key.bottomRight,
                bottomLeftRadius = key.bottomLeft,
                minSmoothRadiusPx = key.minSmoothRadiusPx,
            )
        }

        val firstKey = keyFor(200f, 100f)
        val firstOutline = cache.getOrCreate(firstKey) { path -> buildFor(firstKey, path) }
        val firstPath = (firstOutline as Outline.Generic).path as RecordingPath
        val firstBounds = firstPath.getBounds()
        val firstCommandCount = firstPath.commandCount
        assertEquals(Rect(0f, 0f, 200f, 100f), firstBounds)
        assertEquals(1, firstPath.resetCount)

        // 命中缓存：不创建新 Path、不重置旧 Path
        assertSame(firstOutline, cache.getOrCreate(firstKey) { error("should hit cache") })

        // 连续创建超过缓存上限的不同尺寸
        val extraCount = OUTLINE_CACHE_LIMIT + 8
        for (i in 1..extraCount) {
            val key = keyFor(width = 200f + i, height = 100f + i)
            cache.getOrCreate(key) { path -> buildFor(key, path) }
        }
        assertEquals(OUTLINE_CACHE_LIMIT, cache.cachedCount())
        assertEquals(firstBounds, firstPath.getBounds())
        assertEquals(firstCommandCount, firstPath.commandCount)
        assertEquals(1, firstPath.resetCount)

        // 被淘汰 key 再次请求必须创建全新的 Path 实例，而不是 reset 旧 Path
        val recreatedOutline = cache.getOrCreate(firstKey) { path -> buildFor(firstKey, path) }
        val recreatedPath = (recreatedOutline as Outline.Generic).path
        assertNotSame(firstOutline, recreatedOutline)
        assertNotSame(firstPath, recreatedPath)
        assertTrue(recreatedPath is RecordingPath)
        assertEquals(firstBounds, firstPath.getBounds())
        assertEquals(firstCommandCount, firstPath.commandCount)
        assertEquals(1, firstPath.resetCount)
        assertEquals(Rect(0f, 0f, 200f, 100f), recreatedPath.getBounds())
        assertTrue(createdPaths.size >= extraCount + 2)
    }

    @Test
    fun `concurrent cache access stays safe and returns valid outlines`() {
        val cache = ContinuousOutlineCache(pathFactory = { RecordingPath() })
        val pool = Executors.newFixedThreadPool(4)
        try {
            val tasks = (0 until 128).map { index ->
                Callable {
                    val width = 200f + (index % 8)
                    val height = 100f + (index % 5)
                    val key = OutlineCacheKey(
                        width = width,
                        height = height,
                        topLeft = 20f,
                        topRight = 20f,
                        bottomRight = 20f,
                        bottomLeft = 20f,
                        minSmoothRadiusPx = 8f,
                    )
                    val outline = cache.getOrCreate(key) { path ->
                        buildContinuousRoundedRectPath(
                            outPath = path,
                            width = width,
                            height = height,
                            topLeftRadius = 20f,
                            topRightRadius = 20f,
                            bottomRightRadius = 20f,
                            bottomLeftRadius = 20f,
                            minSmoothRadiusPx = 8f,
                        )
                    }
                    val path = (outline as Outline.Generic).path
                    assertEquals(Rect(0f, 0f, width, height), path.getBounds())
                    outline
                }
            }
            val results = pool.invokeAll(tasks).map { it.get() }
            assertEquals(128, results.size)
            assertTrue(cache.cachedCount() in 1..OUTLINE_CACHE_LIMIT)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `non-finite sizes return safe rectangle outline without poisoning cache`() {
        val shape = ContinuousRoundedCornerShape(16.dp)
        val nanOutline = shape.createOutline(Size(Float.NaN, 100f), LayoutDirection.Ltr, density1x)
        val infOutline = shape.createOutline(Size(Float.POSITIVE_INFINITY, 100f), LayoutDirection.Ltr, density1x)
        assertTrue(nanOutline is Outline.Rectangle)
        assertTrue(infOutline is Outline.Rectangle)
        assertEquals(Rect(0f, 0f, 0f, 100f), (nanOutline as Outline.Rectangle).rect)
        assertEquals(Rect(0f, 0f, 0f, 100f), (infOutline as Outline.Rectangle).rect)
    }

    private val density1x = androidx.compose.ui.unit.Density(1f)
}

/**
 * 本地 JVM 单测用 Path 替身：记录命令数、边界、reset 次数与闭合状态，
 * 用于验证连续圆角路径几何及缓存淘汰绝不污染旧 Outline。
 */
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
private class RecordingPath : Path {
    override var fillType: PathFillType = PathFillType.NonZero
    override val isConvex: Boolean get() = true
    override val isEmpty: Boolean get() = commandCount == 0

    var resetCount = 0
        private set
    var commandCount = 0
        private set
    var moveCount = 0
        private set
    var lineCount = 0
        private set
    var cubicCount = 0
        private set
    var closed = false
        private set
    var startX = 0f
        private set
    var startY = 0f
        private set
    var currentX = 0f
        private set
    var currentY = 0f
        private set
    private var minX = Float.POSITIVE_INFINITY
    private var maxX = Float.NEGATIVE_INFINITY
    private var minY = Float.POSITIVE_INFINITY
    private var maxY = Float.NEGATIVE_INFINITY

    private fun includePoint(x: Float, y: Float) {
        if (x < minX) minX = x
        if (x > maxX) maxX = x
        if (y < minY) minY = y
        if (y > maxY) maxY = y
    }

    private fun includeArc(oval: Rect, startAngleDegrees: Float, sweepAngleDegrees: Float) {
        val cx = (oval.left + oval.right) / 2f
        val cy = (oval.top + oval.bottom) / 2f
        val rx = (oval.right - oval.left) / 2f
        val ry = (oval.bottom - oval.top) / 2f
        val steps = 12
        for (i in 0..steps) {
            val angle = Math.toRadians((startAngleDegrees + sweepAngleDegrees * i / steps).toDouble())
            includePoint(
                (cx + rx * cos(angle)).toFloat(),
                (cy + ry * sin(angle)).toFloat(),
            )
        }
        val endAngle = Math.toRadians((startAngleDegrees + sweepAngleDegrees).toDouble())
        currentX = (cx + rx * cos(endAngle)).toFloat()
        currentY = (cy + ry * sin(endAngle)).toFloat()
    }

    override fun reset() {
        resetCount++
        commandCount = 0
        moveCount = 0
        lineCount = 0
        cubicCount = 0
        closed = false
        startX = 0f
        startY = 0f
        currentX = 0f
        currentY = 0f
        minX = Float.POSITIVE_INFINITY
        maxX = Float.NEGATIVE_INFINITY
        minY = Float.POSITIVE_INFINITY
        maxY = Float.NEGATIVE_INFINITY
    }

    override fun moveTo(x: Float, y: Float) {
        commandCount++
        moveCount++
        startX = x
        startY = y
        currentX = x
        currentY = y
        includePoint(x, y)
    }

    override fun relativeMoveTo(dx: Float, dy: Float) = moveTo(currentX + dx, currentY + dy)

    override fun lineTo(x: Float, y: Float) {
        commandCount++
        lineCount++
        currentX = x
        currentY = y
        includePoint(x, y)
    }

    override fun relativeLineTo(dx: Float, dy: Float) = lineTo(currentX + dx, currentY + dy)

    override fun quadraticBezierTo(x1: Float, y1: Float, x2: Float, y2: Float) {
        commandCount++
        includePoint(x1, y1)
        includePoint(x2, y2)
        currentX = x2
        currentY = y2
    }

    override fun relativeQuadraticBezierTo(dx1: Float, dy1: Float, dx2: Float, dy2: Float) {
        quadraticBezierTo(currentX + dx1, currentY + dy1, currentX + dx2, currentY + dy2)
    }

    override fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        commandCount++
        cubicCount++
        includePoint(x1, y1)
        includePoint(x2, y2)
        includePoint(x3, y3)
        currentX = x3
        currentY = y3
    }

    override fun relativeCubicTo(dx1: Float, dy1: Float, dx2: Float, dy2: Float, dx3: Float, dy3: Float) {
        cubicTo(
            currentX + dx1,
            currentY + dy1,
            currentX + dx2,
            currentY + dy2,
            currentX + dx3,
            currentY + dy3,
        )
    }

    override fun arcTo(rect: Rect, startAngleDegrees: Float, sweepAngleDegrees: Float, forceMoveTo: Boolean) {
        commandCount++
        includeArc(rect, startAngleDegrees, sweepAngleDegrees)
    }

    override fun addRect(rect: Rect) {
        addRect(rect, Path.Direction.CounterClockwise)
    }

    override fun addRect(rect: Rect, direction: Path.Direction) {
        commandCount++
        includePoint(rect.left, rect.top)
        includePoint(rect.right, rect.bottom)
    }

    override fun addOval(oval: Rect) {
        addOval(oval, Path.Direction.CounterClockwise)
    }

    override fun addOval(oval: Rect, direction: Path.Direction) {
        commandCount++
        includePoint(oval.left, oval.top)
        includePoint(oval.right, oval.bottom)
    }

    override fun addRoundRect(roundRect: RoundRect) {
        addRoundRect(roundRect, Path.Direction.CounterClockwise)
    }

    override fun addRoundRect(roundRect: RoundRect, direction: Path.Direction) {
        commandCount++
        includePoint(roundRect.left, roundRect.top)
        includePoint(roundRect.right, roundRect.bottom)
    }

    override fun addArcRad(oval: Rect, startAngleRadians: Float, sweepAngleRadians: Float) {
        commandCount++
        includeArc(
            oval,
            Math.toDegrees(startAngleRadians.toDouble()).toFloat(),
            Math.toDegrees(sweepAngleRadians.toDouble()).toFloat(),
        )
    }

    override fun addArc(oval: Rect, startAngleDegrees: Float, sweepAngleDegrees: Float) {
        commandCount++
        includeArc(oval, startAngleDegrees, sweepAngleDegrees)
    }

    override fun addPath(path: Path, offset: Offset) {
        commandCount++
    }

    override fun close() {
        commandCount++
        closed = true
        currentX = startX
        currentY = startY
        includePoint(startX, startY)
    }

    override fun translate(offset: Offset) {
        if (minX <= maxX && minY <= maxY) {
            minX += offset.x
            maxX += offset.x
            minY += offset.y
            maxY += offset.y
        }
        currentX += offset.x
        currentY += offset.y
    }

    override fun transform(matrix: Matrix) = Unit

    override fun getBounds(): Rect =
        if (minX > maxX || minY > maxY) Rect.Zero else Rect(minX, minY, maxX, maxY)

    override fun op(path1: Path, path2: Path, operation: PathOperation): Boolean = false
}
