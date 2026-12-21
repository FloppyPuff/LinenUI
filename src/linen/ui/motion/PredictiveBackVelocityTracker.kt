package linen.ui.motion

/**
 * 预测性侧滑返回速率采样与归一化工具（纯 JVM 无 Android 依赖，可直接单测）：
 * - 记录系统 `BackEventCompat.progress`（0..1）随时间戳的瞬时变化速率（progress/s）；
 * - 忽略 `< 4ms` 的高频抖动/零时间差事件，杜绝 `dt == 0` 产生 `NaN` / `Infinity`；
 * - 松手距最后有效采样超过 `80ms`（手指已停稳）时自动归 `0f`；
 * - 仅对正向推进（`velocityPerSecond > 0`）施加 `0.35f` 柔和缩放并钳制在 `[0f, 2.2f]`，
 *   再按目标 `Animatable` 的运动方向乘以 [directionSign]（例如 `1f -> 0f` 传 `-1f`）。
 */
class PredictiveBackVelocityTracker(
    private val minSampleDtNanos: Long = MIN_SAMPLE_DT_NANOS,
    private val staleReleaseWindowNanos: Long = STALE_RELEASE_WINDOW_NANOS,
    private val maxRawVelocityPerSec: Float = MAX_RAW_VELOCITY_PER_SEC,
    private val releaseVelocityScale: Float = RELEASE_VELOCITY_SCALE,
    private val maxReleaseVelocity: Float = MAX_RELEASE_VELOCITY,
) {
    private var hasSample: Boolean = false
    private var sampleCount: Int = 0
    private var lastProgress: Float = 0f
    private var lastEventNanos: Long = 0L
    private var velocityPerSecond: Float = 0f

    fun reset() {
        hasSample = false
        sampleCount = 0
        lastProgress = 0f
        lastEventNanos = 0L
        velocityPerSecond = 0f
    }

    /**
     * 记录一帧预测返回进度采样。
     * 若 [progress] 非有限值或 `uptimeNanos - lastEventNanos < minSampleDtNanos`（含 `dt <= 0`），安全忽略。
     */
    fun record(progress: Float, uptimeNanos: Long = System.nanoTime()) {
        if (!progress.isFinite()) return
        val clamped = progress.coerceIn(0f, 1f)
        if (!hasSample) {
            hasSample = true
            lastProgress = clamped
            lastEventNanos = uptimeNanos
            velocityPerSecond = 0f
            return
        }
        val dtNanos = uptimeNanos - lastEventNanos
        if (dtNanos >= minSampleDtNanos) {
            val rawVelocity = (clamped - lastProgress) * NANOS_PER_SECOND / dtNanos.toFloat()
            if (rawVelocity.isFinite()) {
                val clampedRaw = rawVelocity.coerceIn(-maxRawVelocityPerSec, maxRawVelocityPerSec)
                // Smooth only forward progression; any stall/pullback clears positive momentum immediately.
                velocityPerSecond = if (sampleCount > 0 && clampedRaw > 0f && velocityPerSecond > 0f) {
                    velocityPerSecond * 0.35f + clampedRaw * 0.65f
                } else {
                    clampedRaw
                }
                sampleCount += 1
            }
            lastProgress = clamped
            lastEventNanos = uptimeNanos
        }
    }

    /**
     * 计算松手提交时的弹簧 `initialVelocity`。
     *
     * @param directionSign 目标 `Animatable` 的收起运动方向：`1f -> 0f` 传 `-1f`（返回负值向 0 加速），
     *   `0f -> 1f` 传 `+1f`。
     * @param nowNanos 当前单调时钟纳秒（测试可显式注入）。
     */
    fun computeReleaseVelocity(
        directionSign: Float = -1f,
        nowNanos: Long = System.nanoTime(),
    ): Float {
        if (!hasSample || !directionSign.isFinite() || directionSign == 0f) return 0f
        val elapsedNanos = nowNanos - lastEventNanos
        if (elapsedNanos < 0L || elapsedNanos > staleReleaseWindowNanos) return 0f
        if (!velocityPerSecond.isFinite() || velocityPerSecond <= 0f) return 0f
        val magnitude = (velocityPerSecond * releaseVelocityScale).coerceIn(0f, maxReleaseVelocity)
        if (magnitude == 0f) return 0f
        val signed = if (directionSign < 0f) -magnitude else magnitude
        return if (signed.isFinite()) signed else 0f
    }

    companion object {
        const val MIN_SAMPLE_DT_NANOS = 4_000_000L
        const val STALE_RELEASE_WINDOW_NANOS = 80_000_000L
        const val MAX_RAW_VELOCITY_PER_SEC = 8f
        const val RELEASE_VELOCITY_SCALE = 0.35f
        const val MAX_RELEASE_VELOCITY = 2.2f
        private const val NANOS_PER_SECOND = 1_000_000_000f
    }
}
