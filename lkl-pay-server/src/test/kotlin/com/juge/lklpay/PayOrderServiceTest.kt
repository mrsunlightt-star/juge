package com.juge.lklpay

import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.service.EntitlementSigner
import com.juge.lklpay.service.PayOrderService
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 订单状态流转的幂等性与金额核对。
 *
 * 这两条是资金安全的关键：异步通知会重投多次，金额则决定「1 分钱能否买到 PRO」。
 */
@SpringBootTest(properties = [
    "spring.datasource.url=jdbc:h2:mem:payorder-test;DB_CLOSE_DELAY=-1",
    "spring.jpa.hibernate.ddl-auto=create-drop",
])
class PayOrderServiceTest {

    @Autowired
    private lateinit var service: PayOrderService

    @Test
    fun `重复通知只落一次已支付`() {
        val no = "T_IDEMPOTENT"
        service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)

        // 传网关返回的**原始值**给 markPaid，由它在入库前脱敏；
        // 早先这里直接传 "138****0000"（已是脱敏样式），等于绕过被测逻辑。
        val first = service.markPaid(no, "TRADE_1", "BUYER_1", "13800001234", "2.99")
        val second = service.markPaid(no, "TRADE_1", "BUYER_1", "13800001234", "2.99")

        assertEquals(PayOrderService.MarkPaidOutcome.Marked, first)
        assertEquals(PayOrderService.MarkPaidOutcome.AlreadyPaid, second)
        assertEquals(PayOrder.STATUS_PAID, service.find(no)!!.status)
    }

    @Test
    fun `金额不符时拒绝置为已支付`() {
        val no = "T_MISMATCH"
        service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)

        val outcome = service.markPaid(no, "TRADE_2", "BUYER_2", null, "0.01")

        assertEquals(PayOrderService.MarkPaidOutcome.AmountMismatch, outcome)
        val order = service.find(no)!!
        assertEquals(PayOrder.STATUS_CREATED, order.status)
        assertNull(order.paidAt)
    }

    @Test
    fun `完整凭证按 paidAt 与 buyerHash 反查订单`() {
        // `/api/webpay/redeem` 接受完整凭证后，必须能从凭证里的两个字段
        // （paidAt、buyerHash）找回订单；否则「凭证是真的但找不到订单」。
        val no = "T_CRED_MATCH"
        service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)
        service.markPaid(no, "TRADE_CRED", "BUYER_CRED", null, "2.99")

        val order = service.find(no)!!
        val paidAt = requireNotNull(order.paidAt)
        val hash = EntitlementSigner.sha256Hex("BUYER_CRED")

        assertEquals(listOf(no), service.findForCredential(paidAt, hash).map { it.outTradeNo })
        assertEquals(0, service.findForCredential(paidAt, "not-the-hash").size)
        assertEquals(0, service.findForCredential(paidAt + 1, hash).size)
    }

    @Test
    fun `金额缺失或不可解析时同样拒绝置为已支付`() {
        // 防改价是最后一道闸：拿不到金额时绝不能「跳过核对直接放行」
        val noNull = "T_AMOUNT_NULL"
        val noBad = "T_AMOUNT_BAD"
        service.recordCreated(noNull, "pro_permanent", "句阁 PRO 会员", 299)
        service.recordCreated(noBad, "pro_permanent", "句阁 PRO 会员", 299)

        assertEquals(
            PayOrderService.MarkPaidOutcome.AmountMissing,
            service.markPaid(noNull, "TRADE_5", "BUYER_5", null, null),
        )
        assertEquals(
            PayOrderService.MarkPaidOutcome.AmountMissing,
            service.markPaid(noBad, "TRADE_6", "BUYER_6", null, "not-a-number"),
        )
        assertEquals(PayOrder.STATUS_CREATED, service.find(noNull)!!.status)
        assertEquals(PayOrder.STATUS_CREATED, service.find(noBad)!!.status)
    }

    @Test
    fun `订单不存在时不抛异常`() {
        assertEquals(
            PayOrderService.MarkPaidOutcome.OrderMissing,
            service.markPaid("T_NOT_EXIST", "TRADE_3", null, null, "2.99"),
        )
    }

    @Test
    fun `并发重复通知也只有一次真正落单`() {
        // 支付宝会对同一笔订单并发重投；若状态变更仍是「先读后写」，
        // 多条线程都会读到 CREATED 并各自发货。这里检查 compare-and-set 真的只有一个赢家。
        val no = "T_CONCURRENT"
        service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)

        val threads = 4
        val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
        val startGate = java.util.concurrent.CountDownLatch(1)
        val futures = (1..threads).map {
            pool.submit<PayOrderService.MarkPaidOutcome> {
                startGate.await()
                service.markPaid(no, "TRADE_C", "BUYER_C", null, "2.99")
            }
        }
        startGate.countDown()
        val outcomes = futures.map { it.get(30, java.util.concurrent.TimeUnit.SECONDS) }
        pool.shutdown()

        assertEquals(1, outcomes.count { it == PayOrderService.MarkPaidOutcome.Marked }, "只能有一个线程真正落单")
        assertEquals(
            threads - 1,
            outcomes.count { it == PayOrderService.MarkPaidOutcome.AlreadyPaid },
            "其余线程必须被幂等短路",
        )
        assertEquals(PayOrder.STATUS_PAID, service.find(no)!!.status)
    }

    @Test
    fun `关闭未支付订单`() {
        val no = "T_CLOSED"
        service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)

        assertEquals(PayOrderService.MarkPaidOutcome.Marked, service.markClosed(no))
        assertEquals(PayOrder.STATUS_CLOSED, service.find(no)!!.status)
    }

    @Test
    fun `已支付订单不会被关闭覆盖`() {
        val no = "T_PAID_THEN_CLOSE"
        service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)
        service.markPaid(no, "TRADE_4", "BUYER_4", null, "2.99")

        service.markClosed(no)

        assertEquals(PayOrder.STATUS_PAID, service.find(no)!!.status)
    }

    @Test
    fun `已关闭订单收到有效付款时升级为已支付`() {
        // P1-11：这里原先断言的是 NotPaid（「关闭订单不能被当作幂等付款成功」）。
        // 那个断言把「超时关单」与「付款通知」的竞态**固化成了期望行为**，是有害的：
        //   用户在第 119 分钟付款，支付宝的 TRADE_CLOSED 与 TRADE_SUCCESS 几乎同时到达。
        //   若关闭先提交，旧实现让 markPaid 返回 NotPaid，而 notify 分支仍回 "success",
        //   支付宝于是不再重投 —— 这笔真实付款永久停在 CLOSED，PRO 永远开不了。
        // 现在的语义：金额核对通过的前提下，CLOSED → PAID 是允许的上行。
        val no = "T_CLOSED_THEN_PAY"
        service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)
        service.markClosed(no)

        assertEquals(PayOrderService.MarkPaidOutcome.Marked, service.markPaid(no, "TRADE_X", null, null, "2.99"))

        val order = service.find(no)!!
        assertEquals(PayOrder.STATUS_PAID, order.status)
        assertNotNull(order.paidAt)
        assertEquals("TRADE_X", order.tradeNo)
        // 再次关闭不能把已付款的订单改回去。
        // 返回 AlreadyPaid 而不是 NotPaid：unchangedOutcome 看到状态是 PAID 就报幂等。
        assertEquals(PayOrderService.MarkPaidOutcome.AlreadyPaid, service.markClosed(no))
        assertEquals(PayOrder.STATUS_PAID, service.find(no)!!.status)
    }

    @Test
    fun `已关闭订单的金额不符时仍拒绝升级`() {
        // 上行通道不能绕过金额核对：这是它安全的前提
        val no = "T_CLOSED_AMOUNT_MISMATCH"
        service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)
        service.markClosed(no)

        assertEquals(
            PayOrderService.MarkPaidOutcome.AmountMismatch,
            service.markPaid(no, "TRADE_Y", null, null, "1.99"),
        )
        assertEquals(PayOrder.STATUS_CLOSED, service.find(no)!!.status)
    }

    @Test
    fun `已支付订单的重复结果仍需核对金额`() {
        val no = "T_PAID_AMOUNT_CHECK"
        service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)
        service.markPaid(no, "TRADE_VALID", null, null, "2.99")
        val paidAt = service.find(no)!!.paidAt

        assertEquals(PayOrderService.MarkPaidOutcome.AmountMissing, service.markPaid(no, "OTHER", null, null, null))
        assertEquals(PayOrderService.MarkPaidOutcome.AmountMismatch, service.markPaid(no, "OTHER", null, null, "0.01"))
        // "2.990" 与 "2.99" 是同一个金额（BigDecimal 判等不看末尾零），
        // 属于幂等重投，应走 AlreadyPaid 而不是 AmountMismatch。
        assertEquals(PayOrderService.MarkPaidOutcome.AlreadyPaid, service.markPaid(no, "TRADE_VALID", null, null, "2.990"))
        val order = service.find(no)!!
        assertEquals(PayOrder.STATUS_PAID, order.status)
        assertEquals(paidAt, order.paidAt)
        assertEquals("TRADE_VALID", order.tradeNo)
    }

    @Test
    fun `金额不能截断小数或溢出后恰好匹配订单`() {
        // 18446744073709551815 分截断到 Long 后恰好是 199，必须精确转换。
        listOf("1.999", "184467440737095518.15", "", "NaN").forEachIndexed { index, amount ->
            val no = "T_INEXACT_AMOUNT_$index"
            service.recordCreated(no, "pro_permanent", "句阁 PRO 会员", 299)
            assertEquals(PayOrderService.MarkPaidOutcome.AmountMissing, service.markPaid(no, null, null, null, amount))
            assertEquals(PayOrder.STATUS_CREATED, service.find(no)!!.status)
            assertNull(service.find(no)!!.paidAt)
        }
    }

    @Test
    fun `关闭不存在的订单不会报告已付款`() {
        assertEquals(PayOrderService.MarkPaidOutcome.OrderMissing, service.markClosed("T_CLOSE_MISSING"))
    }
}
