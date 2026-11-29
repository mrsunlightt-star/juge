package com.juge.lklpay

import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.service.PayOrderService
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 「换机找回」的归属标识回归测试。
 *
 * ## 为什么要有这一条
 *
 * 2026-11-26 首次真实付款（¥3.99，真机、真支付宝）之后，从生产库导出订单看：
 *
 * ```
 * OUT_TRADE_NO               | STATUS | BUYER_USER_ID | BUYER_LOGON_ID
 * 2026112621532855C3ACC9CC46 | PAID   | null          | 199***42
 * ```
 *
 * `buyer_user_id` 是 null。翻出库里留档的原始异步通知，参数里**根本没有**
 * `buyer_user_id`，只有 `buyer_open_id=066HZWkgaZk3…`：
 * 支付宝自 2026-11 起在交易类接口里停发 user_id，改发 open_id。
 *
 * 后果是整条「换机找回」在最关键的一环断掉 —— 找回是按「下单时存下的买家标识」
 * 反查订单的，而下单时什么都没存下，所以无论用户怎么授权都查不到自己的订单。
 *
 * 而它**不会自己暴露**：`/api/admin/health` 里 `recoveryReady` 只看 pid 配没配，
 * 配了就是 true；下单、付款、拿凭证全部正常。只有真有人换机时才会发现。
 *
 * 本测试因此覆盖两条：
 *   1. 只带 open_id 的通知必须把 open_id 落库（否则找回无据可查）
 *   2. 找回必须能按 open_id 命中，且老订单仍可按 user_id 命中（两种口径并存）
 */
@SpringBootTest(properties = [
    "spring.datasource.url=jdbc:h2:mem:recovery-identity;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "alipay.require-pid=false",
])
class RecoveryIdentityTest {

    @Autowired private lateinit var payService: PayOrderService

    private val amountYuan = "2.99"

    @Test
    fun `只有 buyer_open_id 的异步通知也必须落库`() {
        val no = createOrder("T_OPEN_ID_ONLY")

        // 完全复刻真实通知的形态：buyer_user_id 缺失，只有 open_id
        val outcome = payService.markPaid(
            outTradeNo = no,
            tradeNo = "TRADE_OPEN_ID",
            buyerUserId = null,
            buyerLogonId = "199***42",
            paidAmountYuan = amountYuan,
            buyerOpenId = OPEN_ID,
        )

        assertEquals(PayOrderService.MarkPaidOutcome.Marked, outcome)

        val order = payService.find(no)
        assertNotNull(order)
        assertEquals(PayOrder.STATUS_PAID, order.status)
        assertEquals(OPEN_ID, order.buyerOpenId, "open_id 必须落库，否则找回无据可查")
        assertNull(order.buyerUserId, "支付宝已停发 user_id，这一列本就该是 null")
    }

    @Test
    fun `找回能按 open_id 命中新订单`() {
        val no = createOrder("T_FIND_BY_OPEN_ID")
        payService.markPaid(
            outTradeNo = no,
            tradeNo = "TRADE_FIND",
            buyerUserId = null,
            buyerLogonId = null,
            paidAmountYuan = amountYuan,
            buyerOpenId = OPEN_ID,
        )

        val found = payService.findPaidByBuyerOpenId(OPEN_ID)
        assertTrue(
            found.map { it.outTradeNo }.contains(no),
            "按 open_id 必须能查回这笔订单，实际命中：${found.map { it.outTradeNo }}",
        )

        // 换个 open_id 不能命中（不同支付宝账号在有不同 open_id）
        assertTrue(payService.findPaidByBuyerOpenId("066OTHEROPENIDxxxxxxxxxxxxxxxxxxxxxxxxx").isEmpty())
    }

    @Test
    fun `老订单按 user_id 仍然能命中`() {
        // 兼容路径：2026-11 之前买过的用户，订单里存的是 user_id，没有 open_id。
        val no = createOrder("T_LEGACY_USER_ID")
        payService.markPaid(
            outTradeNo = no,
            tradeNo = "TRADE_LEGACY",
            buyerUserId = LEGACY_USER_ID,
            buyerLogonId = null,
            paidAmountYuan = amountYuan,
        )

        val found = payService.findPaidByBuyer(LEGACY_USER_ID)
        assertTrue(
            found.map { it.outTradeNo }.contains(no),
            "老订单必须仍能按 user_id 找回，否则调整前的用户全部掉权益",
        )
        // 老订单没有 open_id，按 open_id 查不到它是正常的
        assertTrue(payService.findPaidByBuyerOpenId(OPEN_ID).none { it.outTradeNo == no })
    }

    @Test
    fun `两个标识都传时都落库`() {
        val no = createOrder("T_BOTH_IDS")
        payService.markPaid(
            outTradeNo = no,
            tradeNo = "TRADE_BOTH",
            buyerUserId = LEGACY_USER_ID,
            buyerLogonId = null,
            paidAmountYuan = amountYuan,
            buyerOpenId = OPEN_ID,
        )

        val order = payService.find(no)
        assertEquals(OPEN_ID, order?.buyerOpenId)
        assertEquals(LEGACY_USER_ID, order?.buyerUserId)
    }

    private fun createOrder(no: String): String {
        payService.recordCreated(no, "pro_permanent", "Test PRO", 299)
        return no
    }

    companion object {
        /** 真实首单通知里的 open_id 形态（已截断，不是真实用户的完整值） */
        private const val OPEN_ID = "066HZWkgaZk3oudGWDajfmX0kX94Q2DbeXvO8k4wRMXvBc7"

        /** 2026-11 之前的 user_id 形态 */
        private const val LEGACY_USER_ID = "2088123456789012"
    }
}
