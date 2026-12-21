package linen.ui.haptics

/**
 * 纯 JVM 可测的语义触感冷却防连震策略：
 * - 每一类 [LinenHapticType] 维护独立最小间隔（ms），避免快速拖动/滑动/扫选时马达糊震；
 * - 强反馈（`CONFIRM` / `REJECT` / `MENU_OPEN`）不受极轻刻度（`HOVER_TICK` / `TICK`）干扰；
 * - 允许单测注入单调时钟 [nowMs] 精确验证边界行为。
 */
internal class HapticCooldownPolicy {
    private val lastFiredMs = LongArray(LinenHapticType.entries.size) { Long.MIN_VALUE }

    @Synchronized
    fun shouldFire(type: LinenHapticType, nowMs: Long): Boolean {
        val idx = type.ordinal
        val prev = lastFiredMs[idx]
        val minInterval = minIntervalMsFor(type)
        if (prev != Long.MIN_VALUE && (nowMs - prev) in 0L until minInterval) {
            return false
        }
        lastFiredMs[idx] = nowMs
        return true
    }

    @Synchronized
    fun reset() {
        lastFiredMs.fill(Long.MIN_VALUE)
    }

    companion object {
        fun minIntervalMsFor(type: LinenHapticType): Long = when (type) {
            LinenHapticType.HOVER_TICK -> 22L
            LinenHapticType.TICK -> 28L
            LinenHapticType.SEGMENT -> 35L
            LinenHapticType.CLICK -> 40L
            LinenHapticType.MENU_OPEN -> 90L
            LinenHapticType.CONFIRM -> 90L
            LinenHapticType.REJECT -> 90L
        }

        /** 统一线性马达 primitive 振幅阶梯（单调递增，避免 HOVER_TICK 强过 TICK）。 */
        fun primitiveAmplitudeFor(type: LinenHapticType): Float = when (type) {
            LinenHapticType.HOVER_TICK -> 0.40f
            LinenHapticType.TICK -> 0.62f
            LinenHapticType.CLICK -> 0.78f
            LinenHapticType.SEGMENT -> 0.80f
            LinenHapticType.CONFIRM -> 0.85f
            LinenHapticType.REJECT -> 0.92f
            LinenHapticType.MENU_OPEN -> 0.95f
        }
    }
}
