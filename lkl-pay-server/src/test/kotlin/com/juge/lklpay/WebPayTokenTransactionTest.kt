package com.juge.lklpay

import com.juge.lklpay.domain.WebPayToken
import com.juge.lklpay.repository.WebPayTokenRepository
import com.juge.lklpay.service.WebPayTokenService
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 结果页令牌的**真实事务**回归测试（不 mock service）。
 *
 * ## 为什么必须有这一条
 *
 * 2026-11-26 真机首单实测：用户付完 ¥3.99，支付宝异步通知已把订单置 PAID，
 * 浏览器回跳 `pay-result.html?token=...` 后请求 `/api/webpay/result`，
 * 服务端抛：
 *
 * ```
 * jakarta.persistence.TransactionRequiredException:
 *   No EntityManager with actual transaction available for current thread
 *       at WebPayTokenService.peekOrderNo(WebPayTokenService.kt:102)
 * ```
 *
 * 根因是 `peekOrderNo` 内调用了 `@Modifying` 的 `tokens.consume(...)`，
 * 而方法自身没标 `@Transactional`。同期 `cleanupExpired` 反而标了 ——
 * 漏的正好是「用户刚付完钱、正要拿凭证」这条必经之路。
 *
 * 当时的 `WebPayControllerTest` 把 `WebPayTokenService` 整个 mock 掉，
 * 所以 111 个用例全绿也发现不了：mock 掉的正是出故障的那一层。
 *
 * 本测试因此**不 mock**，直接跑真实 H2 + 真实事务边界，
 * 覆盖「首次查看要落 consume」这条会写库的路径。
 */
@SpringBootTest(properties = [
    "spring.datasource.url=jdbc:h2:mem:webpay-token-tx;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "alipay.require-pid=false",
    "webpay.enabled=true",
])
class WebPayTokenTransactionTest {

    @Autowired private lateinit var service: WebPayTokenService
    @Autowired private lateinit var tokens: WebPayTokenRepository

    @Test
    fun `首次查看令牌会写 consumedAt 且不抛事务异常`() {
        val orderNo = "T_TOKEN_FIRST_VIEW"
        val token = service.issue(orderNo)

        // 未查看过时应放行，并在同一事务里把 consumedAt 落库。
        // 修复前这里抛 TransactionRequiredException，事务根本没开。
        val peeked = service.peekOrderNo(token)

        assertEquals(orderNo, peeked, "首次查看必须能拿到订单号")
        val record = tokens.findById(token).orElse(null)
        assertNotNull(record, "令牌记录应仍在（consume 只改时间戳，不删行）")
        assertNotNull(record.consumedAt, "首次查看必须写入 consumedAt，否则一次性语义失效")
    }

    @Test
    fun `重试窗口内可重复查看`() {
        val orderNo = "T_TOKEN_RETRY"
        val token = service.issue(orderNo)

        assertEquals(orderNo, service.peekOrderNo(token), "第一次应放行")
        assertEquals(orderNo, service.peekOrderNo(token), "结果页自动重试应放行（宽限期内）")
        assertEquals(orderNo, service.peekOrderNo(token), "连续重试仍应在宽限期内")
    }

    @Test
    fun `超出重试窗口后拒绝`() {
        val orderNo = "T_TOKEN_EXPIRED_GRACE"
        val token = service.issue(orderNo)

        // 手工把 consumedAt 推到宽限期之外，模拟「用户看过一眼、隔了很久再刷新」
        val stale = System.currentTimeMillis() - WebPayTokenService.RETRY_GRACE_MS - 60_000
        tokens.save(
            WebPayToken(
                token = token,
                outTradeNo = orderNo,
                expiresAt = System.currentTimeMillis() + 60_000,
                consumedAt = stale,
                createdAt = System.currentTimeMillis(),
            )
        )

        assertNull(service.peekOrderNo(token), "超出宽限期必须返回 null，防止截图外泄换出凭证")
    }

    @Test
    fun `不存在的令牌返回 null 而不是抛异常`() {
        assertNull(service.peekOrderNo("not-a-real-token"))
        assertNull(service.peekOrderNo(""))
    }
}
