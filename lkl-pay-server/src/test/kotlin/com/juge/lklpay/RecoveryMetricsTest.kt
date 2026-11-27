package com.juge.lklpay

import com.juge.lklpay.service.RecoveryMetrics
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 找回运行时观测的测试。
 *
 * 存在理由见 [RecoveryMetrics]：`recoveryReady` 只回答「pid 配了没有」，
 * 而 2026-11-26 的故障是「pid 配了、但归属标识对不上，找回 0 命中」，
 * 这种状态下健康检查全绿。本类验证新指标能把那种形态**判成可疑**。
 */
class RecoveryMetricsTest {

    @Test
    fun `没有任何调用时不出告警`() {
        val m = RecoveryMetrics()
        val snap = m.snapshot()

        assertEquals(0L, snap.attempts)
        assertEquals(0L, snap.hits)
        assertNull(snap.lastHitAt)
        // 无人使用 ≠ 可用，但也还不构成「可疑」，不该报警把人叫起来
        assertNull(snap.warning)
    }

    @Test
    fun `有人用但从未命中时必须告警`() {
        // 完全复刻 2026-11-26 的故障形态：请求进来了，但一笔都查不到
        val m = RecoveryMetrics()
        repeat(5) { m.recordAttempt(matched = false) }

        val snap = m.snapshot()
        assertEquals(5L, snap.attempts)
        assertEquals(0L, snap.hits)

        val warning = snap.warning
        assertNotNull(warning, "「用过但从不命中」必须给出告警，否则又是一次绿灯假象")
        assertTrue(warning.contains("buyer_open_id"), "告警应点名最可能的原因，实际：$warning")
    }

    @Test
    fun `命中过就不告警`() {
        val m = RecoveryMetrics()
        m.recordAttempt(matched = false)
        m.recordAttempt(matched = true)

        val snap = m.snapshot()
        assertEquals(2L, snap.attempts)
        assertEquals(1L, snap.hits)
        assertNotNull(snap.lastHitAt, "命中过就应记录时间")
        assertNull(snap.warning, "有命中说明链路通，不该告警")
    }

    @Test
    fun `授权兑换全失败时告警指向授权配置`() {
        val m = RecoveryMetrics()
        repeat(3) { m.recordFailure() }

        val snap = m.snapshot()
        assertEquals(3L, snap.failures)
        val warning = snap.warning
        assertNotNull(warning)
        assertTrue(warning.contains("授权"), "应指向授权兑换阶段，实际：$warning")
    }

    @Test
    fun `最后一次命中时间随命中更新`() {
        val m = RecoveryMetrics()
        m.recordAttempt(matched = true)
        val first = m.snapshot().lastHitAt
        Thread.sleep(5)
        m.recordAttempt(matched = true)
        val second = m.snapshot().lastHitAt

        assertNotNull(first)
        assertNotNull(second)
        assertTrue(second!! >= first!!, "后一次命中时间不应早于前一次")
    }
}
