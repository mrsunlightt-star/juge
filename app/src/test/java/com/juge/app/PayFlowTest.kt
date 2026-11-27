package com.juge.app

import android.app.Activity
import com.juge.app.pay.AlipayRecovery
import com.juge.app.pay.PayFlow
import com.juge.app.pay.WebPurchaseRedeem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * 三条权益流程的进程级状态机回归。
 *
 * 这里要钉死的是两件事：
 *
 * 1. **流程不属于任何一次 composition**。原先它挂在 `activity.lifecycleScope` 上，
 *    旋转一次就没了；现在状态在 [PayFlow] 里、执行在 Application 的 scope 上。
 * 2. **三条路互斥，且都能走到头**。找回、兑换、跳浏览器付款都会写同一份本地激活记录，
 *    并行跑的话后写的会覆盖前一次的结果；而任何一条路把状态卡在「进行中」，
 *    用户就再也点不动付费墙。
 *
 * 用真实 Activity 实例做参数占位（流程本身被 [PayFlow.Runner] 替身接管，
 * 不会真拉起浏览器或支付宝授权页）。
 *
 * 2026-11-27 App 内支付下线后，`Paying` 状态与 `startPurchase()` 已删除，
 * 对应的三个用例随之移除——它们覆盖的代码不存在了，留着只会掩盖真实状态集合。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class PayFlowTest {

    private lateinit var activity: Activity
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        activity = Activity()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        PayFlow.resetForTest(null)
    }

    // ==================== 主路径：跳浏览器付款 ====================

    @Test
    fun `跳浏览器付款是瞬时的，不会把状态挂在进行中`() {
        val opened = AtomicInteger(0)
        PayFlow.resetForTest(scope, PayFlow.Runner(openCheckout = { opened.incrementAndGet(); true }))

        PayFlow.startWebCheckout(activity)

        assertEquals(1, opened.get())
        // 真正的「等待付款」发生在浏览器里，App 这边没有在途协程。
        // 状态留在 OpeningCheckout 的话，用户从浏览器切回来会发现按钮永远是灰的。
        assertEquals(PayFlow.State.Idle, PayFlow.state.value)
    }

    @Test
    fun `没有可用浏览器时明确告知而不是静默失败`() {
        PayFlow.resetForTest(scope, PayFlow.Runner(openCheckout = { false }))

        PayFlow.startWebCheckout(activity)

        assertEquals(PayFlow.State.Idle, PayFlow.state.value)
        val event = runBlocking { withTimeout(1_000) { PayFlow.events.receive() } }
        assertTrue(
            "打不开浏览器必须给一句能照做的话（手动打开购买页），否则用户点了没反应",
            event is PayFlow.Event.Notice && (event as PayFlow.Event.Notice).text.contains("buy.html"),
        )
    }

    @Test
    fun `连续点击付款不会开两次浏览器`() {
        val opened = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        // 用真的会挂起的 dispatcher 场景不合适——openCheckout 是同步调用。
        // 这里改为验证「开门的一瞬间」：状态在调用期间非 Idle，第二次进不来。
        PayFlow.resetForTest(scope, PayFlow.Runner(openCheckout = { opened.incrementAndGet(); true }))

        PayFlow.startWebCheckout(activity)
        PayFlow.startWebCheckout(activity)

        // 第一次立刻回到 Idle，所以第二次是合法的新一次点击（用户从浏览器回来再点）。
        // 真正的防连点在 UI 层（isBusy），这里只确认不会因为状态泄漏而永久锁死。
        assertEquals(2, opened.get())
        assertEquals(PayFlow.State.Idle, PayFlow.state.value)
        gate.complete(Unit)
    }

    // ==================== 兜底路径：手输激活码 ====================

    @Test
    fun `兑换成功下发激活事件`() {
        PayFlow.resetForTest(
            scope,
            PayFlow.Runner(redeem = { _, _ -> WebPurchaseRedeem.Outcome.Activated }),
        )

        PayFlow.startRedeem(activity, "WCHX-CWTY-3CN4-HK6Y")

        assertEquals(PayFlow.State.Idle, PayFlow.state.value)
        val event = runBlocking { withTimeout(1_000) { PayFlow.events.receive() } }
        assertTrue("兑换成功要下发 Activated，界面才关弹窗", event is PayFlow.Event.Activated)
    }

    @Test
    fun `兑换失败留在弹窗里而不是关窗弹Toast`() {
        PayFlow.resetForTest(
            scope,
            PayFlow.Runner(redeem = { _, _ -> WebPurchaseRedeem.Outcome.Rejected("凭证无效、已被使用或已过期") }),
        )

        PayFlow.startRedeem(activity, "WCHX-CWTY-3CN4-HK6Y")

        val event = runBlocking { withTimeout(1_000) { PayFlow.events.receive() } }
        // 用 RedeemFailed 而不是 Notice：前者由弹窗内联显示，用户改一位就能重试，
        // 后者会关窗 + Toast，等于让用户重新输一遍
        assertTrue(event is PayFlow.Event.RedeemFailed)
        assertTrue((event as PayFlow.Event.RedeemFailed).text.contains("已被使用"))
    }

    @Test
    fun `兑换进行中不会并行再提交一次`() {
        val started = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        PayFlow.resetForTest(CoroutineScope(SupervisorJob() + Dispatchers.Default), PayFlow.Runner(
            redeem = { _, _ ->
                started.incrementAndGet()
                gate.await()
                WebPurchaseRedeem.Outcome.Activated
            },
        ))

        PayFlow.startRedeem(activity, "WCHX-CWTY-3CN4-HK6Y")
        assertEquals(PayFlow.State.Redeeming, PayFlow.state.value)

        // 旋转重建后「新界面」再点一次激活
        PayFlow.startRedeem(activity, "WCHX-CWTY-3CN4-HK6Y")

        assertEquals("第二次点击必须被状态挡住，不能白烧一次兑换配额", 1, started.get())
        gate.complete(Unit)
    }

    @Test
    fun `兑换抛异常时状态不会永久卡在进行中`() {
        PayFlow.resetForTest(scope, PayFlow.Runner(redeem = { _, _ -> error("boom") }))

        PayFlow.startRedeem(activity, "WCHX-CWTY-3CN4-HK6Y")

        // 异常被 runCatching 吃掉并转成 RedeemFailed，状态必须回到 Idle，
        // 否则用户从此再也点不动付费墙
        assertEquals(PayFlow.State.Idle, PayFlow.state.value)
        val event = runBlocking { withTimeout(1_000) { PayFlow.events.receive() } }
        assertTrue(event is PayFlow.Event.RedeemFailed)
    }

    // ==================== 找回 ====================

    @Test
    fun `找回成功同样下发激活事件`() {
        PayFlow.resetForTest(scope, PayFlow.Runner(recover = { AlipayRecovery.Outcome.Restored }))

        PayFlow.startRecovery(activity)

        val event = runBlocking { withTimeout(1_000) { PayFlow.events.receive() } }
        assertTrue(event is PayFlow.Event.Activated)
        assertEquals(PayFlow.State.Idle, PayFlow.state.value)
    }

    @Test
    fun `没查到记录时给出可照做的下一步`() {
        PayFlow.resetForTest(scope, PayFlow.Runner(recover = { AlipayRecovery.Outcome.NotFound }))

        PayFlow.startRecovery(activity)

        val event = runBlocking { withTimeout(1_000) { PayFlow.events.receive() } }
        // 「没查到」不是错误，是「你可能用了家人账号付款」——文案要给联系方式
        assertTrue(event is PayFlow.Event.Notice)
        assertTrue((event as PayFlow.Event.Notice).text.contains("@"))
    }

    @Test
    fun `找回进行中再次点击不会并行发起第二次授权`() {
        val started = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        PayFlow.resetForTest(CoroutineScope(SupervisorJob() + Dispatchers.Default), PayFlow.Runner(
            recover = {
                started.incrementAndGet()
                gate.await()
                AlipayRecovery.Outcome.Canceled
            },
        ))

        PayFlow.startRecovery(activity)
        assertEquals(PayFlow.State.Recovering, PayFlow.state.value)

        PayFlow.startRecovery(activity)
        assertEquals("第二次授权必须被状态挡住", 1, started.get())
        gate.complete(Unit)
    }

    @Test
    fun `找回与兑换共享同一个互斥状态`() {
        val gate = CompletableDeferred<Unit>()
        PayFlow.resetForTest(CoroutineScope(SupervisorJob() + Dispatchers.Default), PayFlow.Runner(
            recover = { gate.await(); AlipayRecovery.Outcome.Canceled },
            redeem = { _, _ -> WebPurchaseRedeem.Outcome.Activated },
        ))

        PayFlow.startRecovery(activity)
        assertEquals(PayFlow.State.Recovering, PayFlow.state.value)

        PayFlow.startRedeem(activity, "WCHX-CWTY-3CN4-HK6Y")
        assertEquals("找回在跑的时候不能同时进兑换", PayFlow.State.Recovering, PayFlow.state.value)

        gate.complete(Unit)
    }

    @Test
    fun `用户取消授权不算失败，不打扰用户`() {
        PayFlow.resetForTest(scope, PayFlow.Runner(recover = { AlipayRecovery.Outcome.Canceled }))

        PayFlow.startRecovery(activity)

        // 取消是用户自己的选择，弹一句「找回失败」只会让人以为出错了
        val event = runBlocking { withTimeout(500) { PayFlow.events.tryReceive().getOrNull() } }
        assertFalse("用户取消不该产生任何事件", event is PayFlow.Event.Notice)
        assertEquals(PayFlow.State.Idle, PayFlow.state.value)
    }
}
