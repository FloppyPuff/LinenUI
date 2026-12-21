package linen.ui.theme

import androidx.compose.animation.core.SpringSpec
import linen.ui.motion.MotionSpeedPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class LinenMotionTest {

    @Test
    fun `responseToStiffness matches iOS physical conversion`() {
        assertEquals(1754.6f, LinenMotion.responseToStiffness(0.15f), 0.5f)
        assertEquals(815.9f, LinenMotion.responseToStiffness(0.22f), 0.5f)
        assertEquals(438.6f, LinenMotion.responseToStiffness(0.30f), 0.5f)

        val response = 0.42f
        val omega = (2.0 * PI / response).toFloat()
        assertEquals(omega * omega, LinenMotion.responseToStiffness(response), 0.0001f)
        // 最低 50ms 护栏
        assertEquals(LinenMotion.responseToStiffness(0.05f), LinenMotion.responseToStiffness(0.01f), 0.0001f)
    }

    @Test
    fun `speed tiers scale period and damping without linear stiffness multiplication`() {
        val snappy = LinenMotion.speedSpec(MotionSpeedPreset.SNAPPY)
        val elegant = LinenMotion.speedSpec(MotionSpeedPreset.ELEGANT)
        val smooth = LinenMotion.speedSpec(MotionSpeedPreset.SMOOTH)

        assertTrue(snappy.timeScale < smooth.timeScale)
        assertTrue(smooth.timeScale < elegant.timeScale)

        val snappySpring = LinenMotion.spatialSpring(LinenMotion.Spatial.Surface, MotionSpeedPreset.SNAPPY)
        val elegantSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.Surface, MotionSpeedPreset.ELEGANT)
        val smoothSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.Surface, MotionSpeedPreset.SMOOTH)
        assertTrue(snappySpring.stiffness > smoothSpring.stiffness)
        assertTrue(smoothSpring.stiffness > elegantSpring.stiffness)

        listOf(
            MotionSpeedPreset.ELEGANT,
            MotionSpeedPreset.SMOOTH,
            MotionSpeedPreset.SNAPPY,
        ).forEach { preset ->
            val damping = LinenMotion.effectiveDamping(
                LinenMotion.Spatial.ContainerEnter.baseDamping,
                preset,
            )
            assertTrue(damping in 0.68f..1f)
        }
    }

    @Test
    fun `pagerSnap scales across speed tiers`() {
        assertEquals(0.33f, LinenMotion.Spatial.PagerSnap.baseResponse, 0.0001f)
        assertEquals(0.98f, LinenMotion.Spatial.PagerSnap.baseDamping, 0.0001f)

        val snappy = LinenMotion.spatialSpec(LinenMotion.Spatial.PagerSnap, MotionSpeedPreset.SNAPPY)
        val smooth = LinenMotion.spatialSpec(LinenMotion.Spatial.PagerSnap, MotionSpeedPreset.SMOOTH)
        val elegant = LinenMotion.spatialSpec(LinenMotion.Spatial.PagerSnap, MotionSpeedPreset.ELEGANT)

        assertTrue(snappy is SpringSpec<Float>)
        assertTrue(smooth is SpringSpec<Float>)
        assertTrue(elegant is SpringSpec<Float>)

        assertTrue((snappy as SpringSpec<Float>).stiffness > (smooth as SpringSpec<Float>).stiffness)
        assertTrue(smooth.stiffness > (elegant as SpringSpec<Float>).stiffness)
    }

    @Test
    fun `asymmetric press down clamps slow tier to 1_06x while release follows full scale`() {
        val snappyPress = LinenMotion.effectivePressDownResponse(MotionSpeedPreset.SNAPPY)
        val smoothPress = LinenMotion.effectivePressDownResponse(MotionSpeedPreset.SMOOTH)
        val elegantPress = LinenMotion.effectivePressDownResponse(MotionSpeedPreset.ELEGANT)

        assertEquals(0.15f * 0.78f, snappyPress, 0.0001f)
        assertEquals(0.15f * 1.00f, smoothPress, 0.0001f)
        assertEquals(0.15f * 1.06f, elegantPress, 0.0001f)

        val smoothDown = LinenMotion.interactivePressDown(MotionSpeedPreset.SMOOTH)
        assertEquals(0.95f, smoothDown.dampingRatio, 0.0001f)

        val elegantDown = LinenMotion.interactivePressDown(MotionSpeedPreset.ELEGANT)
        val elegantRelease = LinenMotion.interactiveRelease(MotionSpeedPreset.ELEGANT)
        assertEquals(LinenMotion.responseToStiffness(0.15f * 1.06f), elegantDown.stiffness, 0.01f)
        assertEquals(
            LinenMotion.responseToStiffness(LinenMotion.Spatial.Interactive.baseResponse * 1.18f),
            elegantRelease.stiffness,
            0.01f,
        )
        assertTrue(elegantDown.stiffness > elegantRelease.stiffness)
    }

    @Test
    fun `effects coupled durations stay within 35 to 50 percent of spatial period`() {
        val enterMs = LinenMotion.Effects.coupledDurationMs(
            spatial = LinenMotion.Spatial.Surface,
            preset = MotionSpeedPreset.SMOOTH,
            ratio = 0.42f,
        )
        val lowClamped = LinenMotion.Effects.coupledDurationMs(
            spatial = LinenMotion.Spatial.Surface,
            preset = MotionSpeedPreset.SMOOTH,
            ratio = 0.10f,
        )
        val highClamped = LinenMotion.Effects.coupledDurationMs(
            spatial = LinenMotion.Spatial.Surface,
            preset = MotionSpeedPreset.SMOOTH,
            ratio = 0.90f,
        )
        val periodMs = LinenMotion.Spatial.Surface.baseResponse * 1000f
        assertTrue(enterMs in (periodMs * 0.35f).toInt()..(periodMs * 0.50f + 1f).toInt())
        assertEquals(periodMs * 0.35f, lowClamped.toFloat(), 1f)
        assertEquals(periodMs * 0.50f, highClamped.toFloat(), 1f)
    }

    @Test
    fun `speed presets expose exactly three user selectable tiers`() {
        assertEquals(
            listOf(MotionSpeedPreset.SNAPPY, MotionSpeedPreset.SMOOTH, MotionSpeedPreset.ELEGANT),
            MotionSpeedPreset.entries,
        )
        assertEquals(
            listOf("快", "标准", "慢"),
            MotionSpeedPreset.entries.map { it.label },
        )
    }

    @Test
    fun `visibility thresholds are 120hz tail friendly`() {
        assertEquals(0.0005f, LinenMotion.NORMALIZED_VISIBILITY, 0.000001f)
        assertEquals(0.5f, LinenMotion.PIXEL_VISIBILITY, 0.0001f)
        assertEquals(0.1f, LinenMotion.DEGREE_VISIBILITY, 0.0001f)
        assertEquals(0.25f, LinenMotion.DP_VISIBILITY.value, 0.0001f)

        val normalized = LinenMotion.spatialSpring(LinenMotion.Spatial.Micro, MotionSpeedPreset.ELEGANT)
        assertEquals(0.0005f, normalized.visibilityThreshold ?: 0f, 0.000001f)
        val pixels = LinenMotion.pixelSpring(LinenMotion.Spatial.Surface, MotionSpeedPreset.ELEGANT)
        assertEquals(0.5f, pixels.visibilityThreshold ?: 0f, 0.0001f)
    }
}
