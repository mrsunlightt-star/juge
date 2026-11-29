package com.juge.lklpay

import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.repository.EntitlementBindingRepository
import com.juge.lklpay.repository.PayOrderRepository
import com.juge.lklpay.service.DeviceBindingService
import com.juge.lklpay.service.OrderFulfillmentService
import com.juge.lklpay.service.PayOrderService
import com.juge.lklpay.service.RedeemCodeService
import com.juge.lklpay.service.WebPayTokenService
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.mockito.Mockito.doReturn
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 2026-11-28 这批修复的回归测试 —— **全部跑真实 H2 + 真实事务**，不 mock service。
 *
 * ## 为什么不用 mock
 *
 * 上一轮审查的四条 P1 里，有三条都是「测试全绿但缺陷存在」，根因一致：
 * `WebPayControllerTest` 把 `WebPayTokenService` 整个 mock 掉，于是
 * 「CAS 返回值没检查」「码已消费但签发失败」这类**只在真实事务边界上才出现**的问题
 * 一条都测不到。所以这一组刻意不 mock：
 *
 *   - 令牌并发消费 → 真实 `update ... where consumed_at is null`
 *   - 兑换码重复签发 → 真实唯一约束
 *   - 付款确认即发货 → 真实 notify 路径的调用效果
 *   - 设备绑定 → 真实 INSERT ... WHERE NOT EXISTS 与 CAS 改写
 */
@SpringBootTest(
    properties = [
        "spring.datasource.url=jdbc:h2:mem:hardening-20261128;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "alipay.require-pid=false",
        "webpay.enabled=true",
    ]
)
class DeviceBindingAndFulfillmentTest {

    @Autowired private lateinit var tokens: WebPayTokenService
    @Autowired private lateinit var redeemCodes: RedeemCodeService
    @Autowired private lateinit var bindings: DeviceBindingService
    @Autowired private lateinit var bindingRepo: EntitlementBindingRepository
    @Autowired private lateinit var fulfillment: OrderFulfillmentService
    @Autowired private lateinit var payService: PayOrderService
    @Autowired private lateinit var orders: PayOrderRepository

    /**
     * 令牌仓储的 Spy。
     *
     * 这里必须用 Spy 而不是 mock：绝大多数用例要的是真实 H2 行为
     * （唯一约束、CAS 更新都靠数据库裁决），只有「构造 CAS 落空现场」那一条
     * 需要临时改写两个方法的返回值。
     */
    @MockitoSpyBean private lateinit var tokenRepo: com.juge.lklpay.repository.WebPayTokenRepository

    // ── P1-1：令牌 CAS 必须被检查 ────────────────────────────

    @Test
    fun `CAS 落空时必须按已消费处理而不是直接放行`() {
        // ## 为什么这条不能靠「起 8 个线程抢」来测
        //
        // 试过，抓不住：并发窗口只有微秒级，绝大多数运行里第二个线程读到的是
        // 已经写好的 consumed_at，走的是「已消费」分支。也就是说，即使把修复
        // 回滚成「无视 CAS 返回值、直接返回订单号」，多线程版依然全绿 ——
        // 一个抓不住回归的回归测试等于没有。
        //
        // 所以这里用 Spy **确定性地**构造那个竞态现场：
        //   - findById 返回「未消费」的旧快照（请求 A 读到的就是这个）
        //   - consume 恒返回 0（说明请求 B 已经抢先消费掉了）
        // 这正是原缺陷的触发条件。修复前它返回订单号（一次性语义失效），
        // 修复后重读发现已被消费，按宽限期判定 → null。
        val orderNo = "T_TOKEN_CAS_LOST"
        val token = tokens.issue(orderNo)

        // 制造「A 的陈旧读」：直接构造一个 consumedAt 为 null 的实体交给 spy 返回
        val stale = com.juge.lklpay.domain.WebPayToken(
            token = token,
            outTradeNo = orderNo,
            consumedAt = null,
            expiresAt = System.currentTimeMillis() + 60_000,
            createdAt = System.currentTimeMillis(),
        )
        doReturn(java.util.Optional.of(stale)).`when`(tokenRepo).findById(token)
        doReturn(0).`when`(tokenRepo).consume(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyLong())

        assertNull(
            tokens.peekOrderNo(token),
            "CAS 返回 0 说明令牌已被别人消费，不能再当成「首次查看」放行 —— " +
                "否则同一个 token 能换出两份授权，一次性语义完全失效",
        )
    }

    @Test
    fun `令牌首次查看会落 consumedAt 且重复查看不会重置它`() {
        val orderNo = "T_TOKEN_CONSUMED_ONCE"
        val token = tokens.issue(orderNo)

        assertEquals(orderNo, tokens.peekOrderNo(token))
        val firstConsumedAt = readConsumedAt(token)
        assertNotNull(firstConsumedAt, "首次查看必须写入 consumed_at")

        // 再查一次：走宽限期分支，**不能**覆盖已有的 consumedAt
        // （原缺陷正是「无条件写回」，会让宽限期从错误的时刻起算）
        assertEquals(orderNo, tokens.peekOrderNo(token))
        assertEquals(firstConsumedAt, readConsumedAt(token), "第二次查看不得改写 consumed_at")
    }

    private fun readConsumedAt(token: String): Long? =
        tokenRepo.findById(token).orElse(null)?.consumedAt

    // ── P2：兑换码并发签发 ───────────────────────────────────

    @Test
    fun `并发为同一订单签发兑换码只产生一个码`() {
        val orderNo = "T_REDEEM_CONCURRENT"
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(6)
        val codes = try {
            val futures = (1..6).map {
                pool.submit<String> {
                    start.await(30, TimeUnit.SECONDS)
                    redeemCodes.issueFor(orderNo)
                }
            }
            start.countDown()
            futures.mapNotNull { runCatching { it.get(30, TimeUnit.SECONDS) }.getOrNull() }
        } finally {
            pool.shutdownNow()
        }

        assertTrue(codes.isNotEmpty(), "至少应有一个成功")
        // 唯一约束 + 冲突重查：所有成功返回的必须是同一个码
        assertEquals(1, codes.distinct().size, "一笔付款只能有一个码，实际：${codes.distinct()}")
        assertEquals(codes.first(), redeemCodes.findFor(orderNo))
    }

    // ── P1-2 / P1-5：付款确认即发货 ──────────────────────────

    @Test
    fun `付款确认后即使没人打开结果页也有兑换码`() {
        val orderNo = createOrder("T_FULFILL_ON_PAY")
        markPaid(orderNo)

        // 关键点：这里**没有**调用 /api/webpay/result（也就是「用户没回页面」）。
        // 旧实现下码永远不会存在，用户付了钱却拿不到任何东西。
        val code = fulfillment.fulfill(orderNo)
        assertNotNull(code, "付款确认后必须能拿到兑换码，与用户是否打开结果页无关")

        // 幂等：重复调用（通知重投、结果页刷新）返回同一个码
        assertEquals(code, fulfillment.fulfill(orderNo))
        assertEquals(code, redeemCodes.findFor(orderNo))
    }

    @Test
    fun `未支付的订单不发货`() {
        val orderNo = createOrder("T_FULFILL_UNPAID")
        assertNull(fulfillment.fulfill(orderNo), "CREATED 状态不该有兑换码")
        assertNull(redeemCodes.findFor(orderNo))
    }

    // ── P1-3：已消费但签发失败可重试 ────────────────────────

    @Test
    fun `码已兑换后仍能查到订单号以便补发凭证`() {
        val orderNo = createOrder("T_REDEEM_RETRY")
        markPaid(orderNo)
        val code = redeemCodes.issueFor(orderNo)

        assertEquals(orderNo, redeemCodes.redeem(code), "首次兑换应成功")
        // 首次兑换后码已被消费，正常路径再兑换返回 null
        assertNull(redeemCodes.redeem(code), "第二次兑换必须失败（一次性）")
        // 但「查它是否已被兑换过」必须还能拿到订单号 —— 这是补发凭证的入口
        assertEquals(
            orderNo,
            redeemCodes.orderNoIfRedeemed(code),
            "已消费的码必须能查回订单号，否则签发失败后用户永久卡死",
        )
    }

    // ── 单一设备授权 ────────────────────────────────────────

    @Test
    fun `同一台设备重复占位是允许的`() {
        val orderNo = createOrder("T_BIND_SAME_DEVICE")
        val device = deviceKey("same")

        assertTrue(bindings.claim(orderNo, device) is DeviceBindingService.BindResult.Allowed)
        // 重装 App（数据还在）、重复点激活：必须仍然放行，否则用户会用不了
        assertTrue(bindings.claim(orderNo, device) is DeviceBindingService.BindResult.Allowed)
    }

    @Test
    fun `第二台设备不能占用同一份授权`() {
        val orderNo = createOrder("T_BIND_OTHER_DEVICE")
        val first = deviceKey("first")
        val second = deviceKey("second")

        assertTrue(bindings.claim(orderNo, first) is DeviceBindingService.BindResult.Allowed)

        val result = bindings.claim(orderNo, second)
        assertTrue(
            result is DeviceBindingService.BindResult.OccupiedByOther,
            "第二台设备必须被拒绝，实际：$result",
        )
        // 记录不能被悄悄改写
        assertEquals(first, bindingRepo.findById(orderNo).orElse(null)?.deviceKeyHash)
    }

    @Test
    fun `没有设备标识时拒绝占位`() {
        val orderNo = createOrder("T_BIND_NO_KEY")
        assertTrue(bindings.claim(orderNo, null) is DeviceBindingService.BindResult.DeviceKeyMissing)
        assertTrue(bindings.claim(orderNo, "") is DeviceBindingService.BindResult.DeviceKeyMissing)
        // 形状不合法（太短）同样拒绝：否则所有人传 "1" 就都算同一台设备
        assertTrue(bindings.claim(orderNo, "1") is DeviceBindingService.BindResult.DeviceKeyMissing)
    }

    @Test
    fun `找回可以把授权迁移到新设备`() {
        val orderNo = createOrder("T_REBIND")
        val oldDevice = deviceKey("old")
        val newDevice = deviceKey("new")

        assertTrue(bindings.claim(orderNo, oldDevice) is DeviceBindingService.BindResult.Allowed)

        // 买主已用支付宝证明身份 → 迁移合法
        assertTrue(bindings.rebindAfterIdentityVerified(orderNo, newDevice))
        assertEquals(newDevice, bindingRepo.findById(orderNo).orElse(null)?.deviceKeyHash)

        // 迁移后老设备不再被允许
        assertTrue(bindings.claim(orderNo, oldDevice) is DeviceBindingService.BindResult.OccupiedByOther)
        // 新设备可以正常用
        assertTrue(bindings.claim(orderNo, newDevice) is DeviceBindingService.BindResult.Allowed)
    }

    @Test
    fun `同一台设备重复找回不累加换机次数`() {
        val orderNo = createOrder("T_REBIND_IDEMPOTENT")
        val device = deviceKey("idem")

        bindings.claim(orderNo, device)
        assertTrue(bindings.rebindAfterIdentityVerified(orderNo, device))
        assertTrue(bindings.rebindAfterIdentityVerified(orderNo, device))
        assertTrue(bindings.rebindAfterIdentityVerified(orderNo, device))

        // 换机次数是客服判断「凭证是否被倒卖」的依据，重复找回不能把它刷大
        assertEquals(0, bindingRepo.findById(orderNo).orElse(null)?.rebindCount)
    }

    @Test
    fun `老订单在找回时首次补绑`() {
        val orderNo = createOrder("T_BIND_LEGACY")
        val device = deviceKey("legacy")

        // 政策上线前卖出的订单没有任何绑定记录
        assertNull(bindingRepo.findById(orderNo).orElse(null))
        assertTrue(bindings.rebindAfterIdentityVerified(orderNo, device), "老订单必须能补绑")
        assertEquals(device, bindingRepo.findById(orderNo).orElse(null)?.deviceKeyHash)
    }

    @Test
    fun `换机后累计次数增加且保留上一台设备`() {
        val orderNo = createOrder("T_REBIND_COUNT")
        val a = deviceKey("a")
        val b = deviceKey("b")

        bindings.claim(orderNo, a)
        assertTrue(bindings.rebindAfterIdentityVerified(orderNo, b))

        val record = bindingRepo.findById(orderNo).orElse(null)
        assertEquals(1, record?.rebindCount)
        assertEquals(a, record?.prevDeviceKeyHash, "上一台设备要留痕，便于客服核查")
        assertNotNull(record?.reboundAt)
    }

    // ── 工具方法 ────────────────────────────────────────────

    /** 造一个形状合法（43 字符 base64url）且互不相同的设备标识 */
    private fun deviceKey(seed: String): String =
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
            java.security.MessageDigest.getInstance("SHA-256").digest(seed.toByteArray()),
        )

    private fun createOrder(no: String): String {
        payService.recordCreated(no, PayOrderService.PRODUCT_ID, "句阁 PRO 会员", PRICE_FEN)
        return no
    }

    private fun markPaid(no: String) {
        val outcome = payService.markPaid(
            outTradeNo = no,
            tradeNo = "TRADE_$no",
            buyerUserId = null,
            buyerOpenId = "OPEN_$no",
            buyerLogonId = null,
            paidAmountYuan = "2.99",
        )
        assertEquals(PayOrderService.MarkPaidOutcome.Marked, outcome)
        assertEquals(PayOrder.STATUS_PAID, orders.findById(no).orElse(null)?.status)
    }

    private companion object {
        /** 与 application.yml 的 pay.products.pro_permanent.amount-fen 保持一致（￥2.99） */
        const val PRICE_FEN = 299L
    }
}
