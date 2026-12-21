package linen.ui.components

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 果冻形变面积守恒模式：
 * - [CIRCULAR]：圆形/小型图标按钮，严格面积守恒 `scalePerp = 1 / scaleAlong`；
 * - [TEXT_CAPSULE]：含文字的胶囊/宽按钮，温和收缩 `scalePerp = 1 / sqrt(scaleAlong)` 防止文字压扁。
 */
enum class JellyAreaMode {
    CIRCULAR,
    TEXT_CAPSULE,
}

data class JellyStretchTransform(
    val dx: Float,
    val dy: Float,
    val angleDegrees: Float,
    val scaleAlong: Float,
    val scalePerp: Float,
    val tension: Float,
)

/**
 * 液态果冻物理微交互纯数学引擎（零 Android 依赖，可独立单测）。
 */
object JellyPhysics {

    /**
     * 非线性阻尼磁吸位移：`visualOffset = maxOffset * tanh(rawOffset / dampingFactor)`。
     * 保证任意大拖拽距离下输出严格收敛于 `(-maxOffset, +maxOffset)`，无硬截断卡顿。
     */
    fun rubberBand(
        rawPx: Float,
        maxOffsetPx: Float,
        dampingFactorPx: Float,
    ): Float {
        if (maxOffsetPx <= 0f || dampingFactorPx <= 0f || rawPx == 0f) return 0f
        return (maxOffsetPx * tanh((rawPx / dampingFactorPx).toDouble())).toFloat()
    }

    /**
     * `rubberBand` 对原始手部位移的精确导数：
     * `t = tanh(raw / dampingFactor)`，`d(visual)/d(raw) = (maxOffset / dampingFactor) * (1 - t²)`。
     * 用于把抬指瞬间的原始手指速度映射为真实视觉初速度。
     */
    fun rubberBandDerivative(
        rawPx: Float,
        maxOffsetPx: Float,
        dampingFactorPx: Float,
    ): Float {
        if (maxOffsetPx <= 0f || dampingFactorPx <= 0f) return 0f
        val t = tanh((rawPx / dampingFactorPx).toDouble()).toFloat()
        return (maxOffsetPx / dampingFactorPx) * (1f - t * t)
    }

    /**
     * 基于实时阻尼位移向量 `(dx, dy)` 计算 360° 任意角度果冻拉伸矩阵参数。
     */
    fun computeDirectionalStretch(
        dx: Float,
        dy: Float,
        maxOffsetPx: Float,
        maxStretch: Float,
        areaMode: JellyAreaMode,
    ): JellyStretchTransform {
        val distance = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (distance < 0.001f || maxOffsetPx <= 0f || maxStretch <= 0f) {
            return JellyStretchTransform(
                dx = dx,
                dy = dy,
                angleDegrees = 0f,
                scaleAlong = 1f,
                scalePerp = 1f,
                tension = 0f,
            )
        }
        val tension = (distance / maxOffsetPx).coerceIn(0f, 1f)
        val scaleAlong = 1f + maxStretch * tension
        val scalePerp = when (areaMode) {
            JellyAreaMode.CIRCULAR -> 1f / scaleAlong
            JellyAreaMode.TEXT_CAPSULE -> 1f / sqrt(scaleAlong.toDouble()).toFloat()
        }
        val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        return JellyStretchTransform(
            dx = dx,
            dy = dy,
            angleDegrees = angleDeg,
            scaleAlong = scaleAlong,
            scalePerp = scalePerp,
            tension = tension,
        )
    }

    /**
     * 松手点击热区判定：允许外扩 [slopPx]（默认 `24.dp`）缓冲边界，超出仅回弹不触发点击。
     */
    fun isWithinHitSlop(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        slopPx: Float,
    ): Boolean {
        val margin = slopPx.coerceAtLeast(0f)
        return x >= -margin && x <= width + margin && y >= -margin && y <= height + margin
    }

    /**
     * 底部悬浮导航栏速度驱动液态胶囊拉伸：
     * 随归一化速度 `velocityNormalized ∈ [0, 1]` 水平拉长至 `1 + maxStretchX`、纵向微压至 `1 - maxCompressY`。
     */
    fun computeTabVelocityStretch(
        velocityNormalized: Float,
        maxStretchX: Float = 0.045f,
        maxCompressY: Float = 0.03f,
    ): Pair<Float, Float> {
        val intensity = abs(velocityNormalized).coerceIn(0f, 1f)
        val scaleX = 1f + maxStretchX * intensity
        val scaleY = 1f - maxCompressY * intensity
        return scaleX to scaleY
    }

    /**
     * 方案 B 横向展开槽位权重归一化：
     * 保证任意动画帧上各槽位额外宽度权重之和恒等于 1.0（总宽绝对恒定、零抖动）。
     */
    fun normalizeExpandWeights(
        rawWeights: FloatArray,
        outNormalized: FloatArray,
    ) {
        val count = minOf(rawWeights.size, outNormalized.size)
        if (count == 0) return
        var sum = 0f
        for (i in 0 until count) {
            val clamped = rawWeights[i].coerceAtLeast(0f)
            outNormalized[i] = clamped
            sum += clamped
        }
        if (sum <= 0.0001f) {
            outNormalized[0] = 1f
            for (i in 1 until count) outNormalized[i] = 0f
        } else {
            val inv = 1f / sum
            for (i in 0 until count) {
                outNormalized[i] = outNormalized[i] * inv
            }
        }
    }

    /**
     * 方案 B 展开文字淡入/淡出透明度曲线：
     * 槽位展开超过 45% 后快速淡入，收起前半段率先淡出，杜绝动画过程折行或生硬裁切。
     */
    fun computeExpandTextAlpha(expandProgress: Float): Float {
        return ((expandProgress - 0.45f) / 0.40f).coerceIn(0f, 1f)
    }
}
