package linen.ui.haptics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticCooldownPolicyTest {

    @Test
    fun `cooldown suppresses rapid duplicate triggers per type independently`() {
        val policy = HapticCooldownPolicy()

        assertTrue(policy.shouldFire(LinenHapticType.TICK, nowMs = 1_000L))
        assertFalse(policy.shouldFire(LinenHapticType.TICK, nowMs = 1_010L))
        assertFalse(policy.shouldFire(LinenHapticType.TICK, nowMs = 1_027L))
        // Different semantic type is unaffected by TICK cooldown
        assertTrue(policy.shouldFire(LinenHapticType.CONFIRM, nowMs = 1_010L))
        assertFalse(policy.shouldFire(LinenHapticType.CONFIRM, nowMs = 1_050L))

        assertTrue(policy.shouldFire(LinenHapticType.TICK, nowMs = 1_028L))
        assertTrue(policy.shouldFire(LinenHapticType.CONFIRM, nowMs = 1_100L))
    }

    @Test
    fun `hover tick amplitude is strictly lighter than regular tick`() {
        val hoverAmp = HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.HOVER_TICK)
        val tickAmp = HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.TICK)
        val clickAmp = HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.CLICK)
        val confirmAmp = HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.CONFIRM)
        val rejectAmp = HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.REJECT)

        assertTrue("Expected hover ($hoverAmp) < tick ($tickAmp)", hoverAmp < tickAmp)
        assertTrue("Expected tick ($tickAmp) < click ($clickAmp)", tickAmp < clickAmp)
        assertTrue("Expected click ($clickAmp) < confirm ($confirmAmp)", clickAmp < confirmAmp)
        assertTrue("Expected confirm ($confirmAmp) < reject ($rejectAmp)", confirmAmp < rejectAmp)
    }

    @Test
    fun `reset clears cooldown history`() {
        val policy = HapticCooldownPolicy()
        assertTrue(policy.shouldFire(LinenHapticType.REJECT, nowMs = 5_000L))
        assertFalse(policy.shouldFire(LinenHapticType.REJECT, nowMs = 5_010L))
        policy.reset()
        assertTrue(policy.shouldFire(LinenHapticType.REJECT, nowMs = 5_010L))
    }
}
