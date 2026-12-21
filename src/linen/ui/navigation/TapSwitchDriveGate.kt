package linen.ui.navigation

/**
 * 点击切页底栏驱动标志的单调序号闸门（纯状态机，可单测）：
 * - [beginTapDriven] 为每次点击切页生成新序号并开启底栏跟随 Pager 进度；
 * - [beginNonTapDriven] / [invalidateForInterception] 立即关闭跟随并令旧序号失效；
 * - [release] 只在结束协程仍持有当前序号时才允许清零，杜绝取消旧协程在下一帧 `finally`
 *   中误清掉新任务刚置位的 `isTapPagerDriven`。
 */
internal class TapSwitchDriveGate {
    var token: Long = 0L
        private set
    var isDriven: Boolean = false
        private set

    fun beginTapDriven(): Long {
        token += 1L
        isDriven = true
        return token
    }

    fun beginNonTapDriven(): Long {
        token += 1L
        isDriven = false
        return token
    }

    /** 底栏拖拽松手后的 Pager 弹性吸附：与点击共用跟手驰动态，但语义独立便于后续区分。 */
    fun beginPagerSyncedSettlement(): Long {
        token += 1L
        isDriven = true
        return token
    }

    fun invalidateForInterception(): Long {
        token += 1L
        isDriven = false
        return token
    }

    fun isCurrent(candidate: Long): Boolean = candidate == token

    fun release(candidate: Long) {
        if (candidate == token) {
            isDriven = false
        }
    }
}
