package linen.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapSwitchDriveGateTest {

    @Test
    fun `cancelled old tap job cannot clear newly started tap driven flag`() {
        val gate = TapSwitchDriveGate()
        val firstToken = gate.beginTapDriven()
        assertTrue(gate.isDriven)
        assertTrue(gate.isCurrent(firstToken))

        // 连续快点：新点击同步自增序号并保持跟随态
        val secondToken = gate.beginTapDriven()
        assertTrue(gate.isDriven)
        assertEquals(firstToken + 1L, secondToken)

        // 被取消的旧协程在下一帧执行 finally：序号已过期，绝不能误清新标志
        gate.release(firstToken)
        assertTrue("old cancelled job must not clear new tap drive", gate.isDriven)
        assertFalse(gate.isCurrent(firstToken))
        assertTrue(gate.isCurrent(secondToken))

        // 当前任务正常结束才允许释放
        gate.release(secondToken)
        assertFalse(gate.isDriven)
    }

    @Test
    fun `rapid triple tap keeps only latest token current`() {
        val gate = TapSwitchDriveGate()
        val t1 = gate.beginTapDriven()
        val t2 = gate.beginTapDriven()
        val t3 = gate.beginTapDriven()
        gate.release(t1)
        gate.release(t2)
        assertTrue(gate.isDriven)
        assertTrue(gate.isCurrent(t3))
        assertFalse(gate.isCurrent(t1))
        assertFalse(gate.isCurrent(t2))
        gate.release(t3)
        assertFalse(gate.isDriven)
    }

    @Test
    fun `drag release settlement stays driven and is invalidated by tap or second drag`() {
        val gate = TapSwitchDriveGate()
        // 底栏拖拽中断点击切页
        val oldTap = gate.beginTapDriven()
        gate.invalidateForInterception()
        assertFalse(gate.isDriven)

        // 松手后进入 Pager 同步吸附
        val settlement = gate.beginPagerSyncedSettlement()
        assertTrue(gate.isDriven)
        assertTrue(gate.isCurrent(settlement))
        gate.release(oldTap)
        assertTrue("cancelled old tap must not clear settlement", gate.isDriven)

        // 吸附途中新点击：新令牌生效，旧 settlement 结束时不能误清
        val newTap = gate.beginTapDriven()
        assertTrue(gate.isDriven)
        assertFalse(gate.isCurrent(settlement))
        gate.release(settlement)
        assertTrue("old settlement finally must not clear new tap", gate.isDriven)
        assertTrue(gate.isCurrent(newTap))

        // 吸附途中再次拖拽介入
        val secondInterception = gate.invalidateForInterception()
        assertFalse(gate.isDriven)
        assertFalse(gate.isCurrent(newTap))
        gate.release(newTap)
        assertFalse(gate.isDriven)
        assertEquals(secondInterception, gate.token)
    }

    @Test
    fun `page swipe intervention invalidates in-flight settlement token`() {
        val gate = TapSwitchDriveGate()
        val settlement = gate.beginPagerSyncedSettlement()
        val intercepted = gate.invalidateForInterception()
        assertFalse(gate.isDriven)
        assertFalse(gate.isCurrent(settlement))
        gate.release(settlement)
        assertFalse(gate.isDriven)
        assertEquals(intercepted, gate.token)
    }

    @Test
    fun `user interception or drag release invalidates in-flight tap token`() {
        val gate = TapSwitchDriveGate()
        val tapToken = gate.beginTapDriven()

        val interceptToken = gate.invalidateForInterception()
        assertFalse(gate.isDriven)
        assertFalse(gate.isCurrent(tapToken))
        // 被取消的点击任务 finally 不能影响后续状态
        gate.release(tapToken)
        assertFalse(gate.isDriven)

        // 新的非点击（拖拽松手）任务同样使旧拦截令牌失效
        val dragToken = gate.beginNonTapDriven()
        assertFalse(gate.isDriven)
        assertFalse(gate.isCurrent(interceptToken))
        gate.release(dragToken)
        assertFalse(gate.isDriven)
    }
}
