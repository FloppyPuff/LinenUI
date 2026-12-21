package linen.ui.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveBackVelocityTrackerTest {

    @Test
    fun `steady swipe computes scaled directional release velocity`() {
        val tracker = PredictiveBackVelocityTracker()
        val t0 = 1_000_000_000L
        // 100ms 推进 0.20 => 2.0 progress/s => 缩放 0.35 => 0.7 progress/s
        tracker.record(0.10f, t0)
        tracker.record(0.20f, t0 + 50_000_000L)
        tracker.record(0.30f, t0 + 100_000_000L)

        val closeVelocity = tracker.computeReleaseVelocity(
            directionSign = -1f,
            nowNanos = t0 + 110_000_000L,
        )
        assertEquals(-0.7f, closeVelocity, 0.001f)

        val openVelocity = tracker.computeReleaseVelocity(
            directionSign = +1f,
            nowNanos = t0 + 110_000_000L,
        )
        assertEquals(0.7f, openVelocity, 0.001f)
    }

    @Test
    fun `fast flick is clamped to max release velocity without NaN or Infinity`() {
        val tracker = PredictiveBackVelocityTracker()
        val t0 = 2_000_000_000L
        // 5ms 内推进 0.90 => 原始 180 progress/s，先钳制到 8.0 => * 0.35 = 2.8 => 最终钳制到 2.2
        tracker.record(0.05f, t0)
        tracker.record(0.95f, t0 + 5_000_000L)

        val release = tracker.computeReleaseVelocity(
            directionSign = -1f,
            nowNanos = t0 + 10_000_000L,
        )
        assertTrue(release.isFinite())
        assertEquals(-PredictiveBackVelocityTracker.MAX_RELEASE_VELOCITY, release, 0.0001f)
    }

    @Test
    fun `zero dt and sub-threshold jitter never produce NaN or Infinity`() {
        val tracker = PredictiveBackVelocityTracker()
        val t0 = 3_000_000_000L
        tracker.record(0.10f, t0)
        // dt == 0 必须安全忽略
        tracker.record(0.50f, t0)
        // dt == 2ms (< 4ms 最小采样间隔) 也必须安全忽略
        tracker.record(0.60f, t0 + 2_000_000L)
        // 负 dt（时间戳回退）同样安全忽略
        tracker.record(0.70f, t0 - 1_000_000L)

        val release = tracker.computeReleaseVelocity(
            directionSign = -1f,
            nowNanos = t0 + 10_000_000L,
        )
        assertTrue(release.isFinite())
        assertEquals(0f, release, 0.0001f)
    }

    @Test
    fun `single sample, stale pause, pullback, non-finite inputs, and reset return zero`() {
        val tracker = PredictiveBackVelocityTracker()
        val t0 = 4_000_000_000L

        // 无采样
        assertEquals(0f, tracker.computeReleaseVelocity(-1f, t0), 0.0001f)

        // 单采样点
        tracker.record(0.25f, t0)
        assertEquals(0f, tracker.computeReleaseVelocity(-1f, t0 + 10_000_000L), 0.0001f)

        // 合法正向滑动后停稳 > 80ms 归零
        tracker.record(0.45f, t0 + 40_000_000L) // 5.0 progress/s => -1.75
        assertEquals(-1.75f, tracker.computeReleaseVelocity(-1f, t0 + 50_000_000L), 0.001f)
        assertEquals(0f, tracker.computeReleaseVelocity(-1f, t0 + 130_000_000L), 0.0001f)

        // 回拉（progress 减小）归零
        tracker.record(0.20f, t0 + 140_000_000L)
        assertEquals(0f, tracker.computeReleaseVelocity(-1f, t0 + 145_000_000L), 0.0001f)

        // 非有限输入安全忽略
        tracker.record(Float.NaN, t0 + 160_000_000L)
        tracker.record(Float.POSITIVE_INFINITY, t0 + 180_000_000L)
        assertEquals(0f, tracker.computeReleaseVelocity(-1f, t0 + 185_000_000L), 0.0001f)

        // directionSign 为 0 或 NaN 返回 0
        tracker.reset()
        tracker.record(0.10f, t0)
        tracker.record(0.30f, t0 + 50_000_000L)
        assertEquals(0f, tracker.computeReleaseVelocity(0f, t0 + 55_000_000L), 0.0001f)
        assertEquals(0f, tracker.computeReleaseVelocity(Float.NaN, t0 + 55_000_000L), 0.0001f)

        // reset 后清零
        tracker.reset()
        assertEquals(0f, tracker.computeReleaseVelocity(-1f, t0 + 55_000_000L), 0.0001f)
    }
}
