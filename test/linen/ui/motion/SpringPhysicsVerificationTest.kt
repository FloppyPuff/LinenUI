package linen.ui.motion

import linen.ui.theme.LinenMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 阶段二（P1）物理弹簧参数对标与解析轨迹零过冲验证单测：
 * - 遍历 SNAPPY / SMOOTH / ELEGANT 三档与全量 6+1 空间弹簧及非对称按压弹簧；
 * - 使用二阶阻尼振子精确解析解验证零过冲（<= 1.005f，容器起飞 <= 1.002f）与 120Hz 收敛帧数区间。
 */
class SpringPhysicsVerificationTest {

    private val activePresets = listOf(
        MotionSpeedPreset.SNAPPY,
        MotionSpeedPreset.SMOOTH,
        MotionSpeedPreset.ELEGANT,
    )

    @Test
    fun `smooth benchmark parameters strictly match target table`() {
        assertEquals(0.18f, LinenMotion.Spatial.Interactive.baseResponse, 0.0001f)
        assertEquals(0.88f, LinenMotion.Spatial.Interactive.baseDamping, 0.0001f)
        assertEquals(0.15f, LinenMotion.PRESS_DOWN_BASE_RESPONSE, 0.0001f)
        assertEquals(0.95f, LinenMotion.PRESS_DOWN_BASE_DAMPING, 0.0001f)

        assertEquals(0.24f, LinenMotion.Spatial.Micro.baseResponse, 0.0001f)
        assertEquals(0.84f, LinenMotion.Spatial.Micro.baseDamping, 0.0001f)

        assertEquals(0.31f, LinenMotion.Spatial.Compact.baseResponse, 0.0001f)
        assertEquals(0.86f, LinenMotion.Spatial.Compact.baseDamping, 0.0001f)

        assertEquals(0.33f, LinenMotion.Spatial.PagerSnap.baseResponse, 0.0001f)
        assertEquals(0.98f, LinenMotion.Spatial.PagerSnap.baseDamping, 0.0001f)

        assertEquals(0.36f, LinenMotion.Spatial.Surface.baseResponse, 0.0001f)
        assertEquals(0.95f, LinenMotion.Spatial.Surface.baseDamping, 0.0001f)

        assertEquals(0.285f, LinenMotion.Spatial.ContainerEnter.baseResponse, 0.0001f)
        assertEquals(1.00f, LinenMotion.Spatial.ContainerEnter.baseDamping, 0.0001f)

        assertEquals(0.335f, LinenMotion.Spatial.ContainerExit.baseResponse, 0.0001f)
        assertEquals(1.00f, LinenMotion.Spatial.ContainerExit.baseDamping, 0.0001f)
    }

    @Test
    fun `critical container springs stay responsive with zero overshoot and retain soft landing tail`() {
        activePresets.forEach { preset ->
            val profile = ContainerMotionTokens.profileFor(preset)
            listOf(profile.boundsSpring, profile.closeSpring).forEach { spring ->
                assertEquals("container damping must stay critically clamped", 1f, spring.dampingRatio, 0.0001f)
                val isEnter = spring === profile.boundsSpring
                val omega = sqrt(spring.stiffness)
                val v0 = if (isEnter) profile.openInitialVelocity else 0f
                val t = 0.1f
                val progress = 1f - (1f + (omega - v0) * t) * exp(-omega * t)
                val minProgress100 = when {
                    preset == MotionSpeedPreset.SNAPPY -> 0.60f
                    preset == MotionSpeedPreset.SMOOTH -> if (isEnter) 0.60f else 0.50f
                    else -> 0.45f // ELEGANT 更舒缓从容
                }
                assertTrue(
                    "$preset spring should pass ${minProgress100 * 100}% at 100ms (got $progress)",
                    progress >= minProgress100,
                )
                val peak = analyticPeak(spring.stiffness, spring.dampingRatio, v0)
                assertTrue("$preset spring must have zero overshoot (peak=$peak)", peak <= 1.002f)
            }
        }
        assertTrue(LinenMotion.responseToStiffness(0.285f) in 460f..520f)
        assertTrue(LinenMotion.responseToStiffness(0.335f) in 340f..365f)
        val elegantExitPeriod = LinenMotion.effectiveResponse(
            LinenMotion.Spatial.ContainerExit.baseResponse,
            MotionSpeedPreset.ELEGANT,
        )
        assertEquals(0.3953f, elegantExitPeriod, 0.001f)
        assertTrue(LinenMotion.responseToStiffness(elegantExitPeriod) in 245f..260f)
        assertEquals(0.003f, ContainerMotionTokens.CLOSE_VISIBILITY_THRESHOLD, 0.00001f)
    }

    @Test
    fun `all spatial and press springs have valid stiffness and damping across active tiers`() {
        LinenMotion.Spatial.entries.forEach { token ->
            val springs = activePresets.associateWith { preset ->
                LinenMotion.spatialSpring(token, preset)
            }
            springs.forEach { (preset, spec) ->
                assertTrue("$token@$preset stiffness must be > 0", spec.stiffness > 0f)
                assertTrue(
                    "$token@$preset damping (${spec.dampingRatio}) must be in (0, 1]",
                    spec.dampingRatio > 0f && spec.dampingRatio <= 1f,
                )
            }
            assertTrue(
                "$token stiffness must strictly decrease SNAPPY > SMOOTH > ELEGANT",
                springs.getValue(MotionSpeedPreset.SNAPPY).stiffness >
                    springs.getValue(MotionSpeedPreset.SMOOTH).stiffness &&
                    springs.getValue(MotionSpeedPreset.SMOOTH).stiffness >
                    springs.getValue(MotionSpeedPreset.ELEGANT).stiffness,
            )
        }

        activePresets.forEach { preset ->
            val pressDown = LinenMotion.interactivePressDown(preset)
            val release = LinenMotion.interactiveRelease(preset)
            assertTrue("pressDown@$preset stiffness > 0", pressDown.stiffness > 0f)
            assertTrue("pressDown@$preset damping in (0, 1]", pressDown.dampingRatio in 0.01f..1f)
            assertTrue("release@$preset stiffness > 0", release.stiffness > 0f)
            assertTrue("release@$preset damping in (0, 1]", release.dampingRatio in 0.01f..1f)
            assertTrue("pressDown@$preset must be stiffer than release", pressDown.stiffness > release.stiffness)
        }
    }

    @Test
    fun `containerEnter with openInitialVelocity and pagerSnap have zero overshoot and clean 120hz convergence`() {
        activePresets.forEach { preset ->
            val profile = ContainerMotionTokens.profileFor(preset)
            val enter = profile.boundsSpring
            val v0 = profile.openInitialVelocity

            // 零过冲必要条件：v0² < k
            assertTrue("ContainerEnter@$preset v0² < k failed", v0 * v0 < enter.stiffness)

            val enterResult = sampleAnalyticSpring(
                stiffness = enter.stiffness,
                dampingRatio = enter.dampingRatio,
                initialVelocity = v0,
                visibilityThreshold = enter.visibilityThreshold ?: LinenMotion.NORMALIZED_VISIBILITY,
            )
            assertTrue(
                "ContainerEnter@$preset peak ${enterResult.peak} must be <= 1.002f",
                enterResult.peak <= 1.002f,
            )
            assertTrue(
                "ContainerEnter@$preset peak ${enterResult.peak} must be <= 1.005f",
                enterResult.peak <= 1.005f,
            )
            assertTrue(
                "ContainerEnter@$preset settle frames (${enterResult.settleFrames120Hz}) must be within 24..96f@120Hz",
                enterResult.settleFrames120Hz in 24f..96f,
            )

            // PagerSnap 零过冲与收敛验证
            val pager = LinenMotion.spatialSpring(LinenMotion.Spatial.PagerSnap, preset)
            val pagerResult = sampleAnalyticSpring(
                stiffness = pager.stiffness,
                dampingRatio = pager.dampingRatio,
                initialVelocity = 0f,
                visibilityThreshold = pager.visibilityThreshold ?: LinenMotion.NORMALIZED_VISIBILITY,
            )
            assertTrue(
                "PagerSnap@$preset peak ${pagerResult.peak} must be <= 1.005f",
                pagerResult.peak <= 1.005f,
            )
            assertTrue(
                "PagerSnap@$preset settle frames (${pagerResult.settleFrames120Hz}) must be within 24..96f@120Hz",
                pagerResult.settleFrames120Hz in 24f..96f,
            )
        }
    }

    @Test
    fun `snappy short springs never degenerate into hard cuts and elegant surface matches legacy smooth`() {
        // ELEGANT Surface = 0.36s × 1.18 ≈ 0.425s，比 SMOOTH 更舒缓但仍紧致
        val elegantSurfacePeriod = LinenMotion.effectiveResponse(
            LinenMotion.Spatial.Surface.baseResponse,
            MotionSpeedPreset.ELEGANT,
        )
        assertEquals(0.4248f, elegantSurfacePeriod, 0.001f)

        // 收起周期较展开更长（刚度更低），保留 ColorOS 柔和落地余韵
        activePresets.forEach { preset ->
            val enter = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, preset)
            val exit = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerExit, preset)
            assertTrue(
                "ContainerExit should retain a softer landing tail than ContainerEnter for $preset",
                exit.stiffness < enter.stiffness,
            )
        }

        // SNAPPY 档下 Interactive 与 ContainerExit 不会过短看成硬切
        val snappyPressDown = LinenMotion.interactivePressDown(MotionSpeedPreset.SNAPPY)
        val pressRes = sampleAnalyticSpring(
            stiffness = snappyPressDown.stiffness,
            dampingRatio = snappyPressDown.dampingRatio,
            initialVelocity = 0f,
            visibilityThreshold = LinenMotion.NORMALIZED_VISIBILITY,
        )
        assertTrue("SNAPPY pressDown peak <= 1.005f", pressRes.peak <= 1.005f)
        assertTrue(
            "SNAPPY pressDown settle (${pressRes.settleFrames120Hz}f) must be >= 12f@120Hz",
            pressRes.settleFrames120Hz >= 12f,
        )

        val snappyExit = ContainerMotionTokens.profileFor(MotionSpeedPreset.SNAPPY).closeSpring
        val exitRes = sampleAnalyticSpring(
            stiffness = snappyExit.stiffness,
            dampingRatio = snappyExit.dampingRatio,
            initialVelocity = 0f,
            visibilityThreshold = snappyExit.visibilityThreshold ?: ContainerMotionTokens.CLOSE_VISIBILITY_THRESHOLD,
        )
        assertTrue("SNAPPY ContainerExit peak <= 1.005f", exitRes.peak <= 1.005f)
        assertTrue(
            "SNAPPY ContainerExit settle (${exitRes.settleFrames120Hz}f) must be in 24..60f@120Hz",
            exitRes.settleFrames120Hz in 24f..60f,
        )
    }

    private data class SpringSampleResult(
        val peak: Float,
        val settleSeconds: Float,
    ) {
        val settleFrames120Hz: Float get() = settleSeconds * 120f
    }

    /** 临界/欠阻尼解析峰值快速计算：用于零过冲断言 */
    private fun analyticPeak(stiffness: Float, dampingRatio: Float, initialVelocity: Float): Float {
        val omega = sqrt(stiffness)
        val zeta = dampingRatio
        if (zeta >= 1f) {
            // 临界阻尼 x(0)=0 -> 1: x(t)=1-(1+(omega-v0)t)e^{-omega t}
            val b = omega - initialVelocity
            if (b >= 0f) return 1f
            val tPeak = -initialVelocity / (omega * b)
            if (tPeak <= 0f) return 1f
            return 1f - (1f + b * tPeak) * exp(-omega * tPeak)
        }
        val omegaD = omega * sqrt(1f - zeta * zeta)
        val a = 1f
        val bTerm = (initialVelocity + zeta * omega * a) / omegaD
        val tPeak = kotlin.math.atan(bTerm / a) / omegaD
        return 1f - exp(-zeta * omega * tPeak) * (a * cos(omegaD * tPeak) + bTerm * sin(omegaD * tPeak))
    }

    /**
     * 二阶阻尼弹簧 x(0)=0, x'(0)=v0, target=1 的精确解析解采样（支持欠阻尼与临界阻尼）。
     */
    private fun sampleAnalyticSpring(
        stiffness: Float,
        dampingRatio: Float,
        initialVelocity: Float,
        visibilityThreshold: Float,
        maxSeconds: Float = 2.0f,
        dt: Float = 0.0005f,
    ): SpringSampleResult {
        val wn = sqrt(stiffness.toDouble())
        val z = dampingRatio.toDouble()
        val v0 = initialVelocity.toDouble()

        fun eval(t: Double): Double {
            val y = if (z < 0.9999) {
                val wd = wn * sqrt(1.0 - z * z)
                val b = (v0 - z * wn) / wd
                exp(-z * wn * t) * (-cos(wd * t) + b * sin(wd * t))
            } else {
                // 临界阻尼 z == 1
                exp(-wn * t) * (-1.0 + (v0 - wn) * t)
            }
            return 1.0 + y
        }

        var peak = 0.0
        var settleSec = maxSeconds.toDouble()
        var foundSettle = false
        val steps = (maxSeconds / dt).toInt()
        for (i in 1..steps) {
            val t = i * dt.toDouble()
            val x = eval(t)
            if (x > peak) peak = x
            if (!foundSettle && t > 0.02 && abs(1.0 - x) <= visibilityThreshold) {
                // 确认后续持续落在收敛带内（非首次穿零点）
                val staysSettled = abs(1.0 - eval(t + 0.01)) <= visibilityThreshold &&
                    abs(1.0 - eval(t + 0.04)) <= visibilityThreshold &&
                    abs(1.0 - eval(t + 0.08)) <= visibilityThreshold
                if (staysSettled) {
                    settleSec = t
                    foundSettle = true
                }
            }
        }
        return SpringSampleResult(peak = peak.toFloat(), settleSeconds = settleSec.toFloat())
    }
}
