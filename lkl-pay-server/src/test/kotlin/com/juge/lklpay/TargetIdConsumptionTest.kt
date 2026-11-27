package com.juge.lklpay

import com.juge.lklpay.service.AlipayIdentityService
import com.juge.lklpay.config.AlipayProperties
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * `target_id` 的一次性语义（P1-9）。
 *
 * ## 背景
 *
 * 收口前 `buildAuthInfo()` 每次都生成一个随机 `target_id` 放进签名串，
 * 但**从不保存、`/recover` 也从不校验**。后果：任何人无限次调 `/auth-info`
 * 都能拿到合法签名的授权串，可以批量搭建「句阁 PRO 找回」钓鱼页，
 * 诱导用户授权后把 auth_code 交回我们的 `/recover` 换取该用户的凭证。
 *
 * 现在：签发的 target_id 入内存表，`/recover` 必须带回且只能消费一次。
 *
 * ## 测试边界
 *
 * 这里只测 `consumeTargetId` 的语义（一次性、拒绝未知值、拒绝空值、并发安全）。
 * 不测 `buildAuthInfo()` 的签名正确性——那需要真实私钥，由 EntitlementSignerTest
 * 与部署自检覆盖；构造真实签名串需要支付宝私钥，不适合放进单测。
 */
class TargetIdConsumptionTest {

    private fun service() = AlipayIdentityService(
        AlipayProperties(appId = "2021007103686388", pid = "2088000000000000"),
    )

    @Test
    fun `未签发过的 targetId 被拒绝`() {
        val svc = service()
        assertFalse(svc.consumeTargetId("not-issued-at-all"), "未签发过的 targetId 不能通过")
    }

    @Test
    fun `空值与 null 被拒绝`() {
        val svc = service()
        assertFalse(svc.consumeTargetId(""))
        assertFalse(svc.consumeTargetId("   "))
        assertFalse(svc.consumeTargetId(null))
    }

    @Test
    fun `签发过的 targetId 只能用一次`() {
        val svc = service()
        // 通过反射注入一条已签发记录，避免真的走 RSA 签名（需要真实密钥）
        val map = issuedTargetIds(svc)
        map["tid-abc"] = System.currentTimeMillis()

        assertTrue(svc.consumeTargetId("tid-abc"), "第一次兑换应通过")
        assertFalse(svc.consumeTargetId("tid-abc"), "第二次兑换必须失败（一次性语义）")
        assertFalse("tid-abc" in map, "消费后必须从表中移除")
    }

    @Test
    fun `超时的 targetId 被拒绝`() {
        val svc = service()
        val map = issuedTargetIds(svc)
        // 注入一条 11 分钟前的记录（TTL 是 10 分钟）
        map["tid-old"] = System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(11)

        assertFalse(svc.consumeTargetId("tid-old"), "超过 TTL 的 targetId 不能通过")
    }

    @Test
    fun `并发兑换同一个 targetId 只有一个成功`() {
        val svc = service()
        issuedTargetIds(svc)["tid-race"] = System.currentTimeMillis()

        val threads = 16
        val ready = CountDownLatch(threads)
        val go = CountDownLatch(1)
        val success = java.util.concurrent.atomic.AtomicInteger(0)
        val pool = Executors.newFixedThreadPool(threads)
        try {
            repeat(threads) {
                pool.submit {
                    ready.countDown()
                    go.await()
                    if (svc.consumeTargetId("tid-race")) success.incrementAndGet()
                }
            }
            ready.await()
            go.countDown()
            pool.shutdown()
            assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }

        assertEquals(1, success.get(), "并发下只能有一个线程兑换成功")
    }

    @Suppress("UNCHECKED_CAST")
    private fun issuedTargetIds(svc: AlipayIdentityService): MutableMap<String, Long> =
        AlipayIdentityService::class.java
            .getDeclaredField("issuedTargetIds")
            .apply { isAccessible = true }
            .get(svc) as MutableMap<String, Long>
}
