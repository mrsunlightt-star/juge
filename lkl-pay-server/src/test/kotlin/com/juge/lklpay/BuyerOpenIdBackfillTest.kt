package com.juge.lklpay

import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.repository.PayOrderRepository
import com.juge.lklpay.service.BuyerOpenIdBackfill
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 历史订单 open_id 回填的测试。
 *
 * 背景见 [BuyerOpenIdBackfill]：支付宝停发 user_id 后，改成只发 open_id，
 * 而旧代码没存 open_id —— 已经卖出去的订单因此无法被「换机找回」命中。
 * 留档的异步通知里带着 open_id，回填就是从那里把它捞回来。
 */
@SpringBootTest(properties = [
    "spring.datasource.url=jdbc:h2:mem:openid-backfill;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "alipay.require-pid=false",
])
class BuyerOpenIdBackfillTest {

    @Autowired private lateinit var backfill: BuyerOpenIdBackfill
    @Autowired private lateinit var orders: PayOrderRepository

    @Test
    fun `从留档通知里提取 open_id`() {
        // 真实通知的形态：fund_bill_list 里含 & 和引号，不能靠简单 split 处理
        val raw = "gmt_create=2026-11-26 21:53:48&charset=UTF-8&buyer_open_id=066HZWkgaZk3oudGWDajfmX0kX94Q2DbeXvO8k4wRMXvBc7" +
            "&fund_bill_list=[{\"amount\":\"3.99\",\"fundChannel\":\"ALIPAYACCOUNT\"}]&trade_status=TRADE_SUCCESS"

        assertEquals("066HZWkgaZk3oudGWDajfmX0kX94Q2DbeXvO8k4wRMXvBc7", BuyerOpenIdBackfill.extractOpenId(raw))
    }

    @Test
    fun `没有 open_id 或留档为空时返回 null`() {
        assertNull(BuyerOpenIdBackfill.extractOpenId(null))
        assertNull(BuyerOpenIdBackfill.extractOpenId(""))
        assertNull(BuyerOpenIdBackfill.extractOpenId("a=1&buyer_logon_id=199***42&b=2"))
    }

    @Test
    fun `回填只补已付款且缺 open_id 的订单`() {
        // 已付款、缺 open_id、有留档 → 应被补上
        val target = save("T_BACKFILL_ME", PayOrder.STATUS_PAID, notifyRaw = "a=1&buyer_open_id=066AAA&b=2")
        // 已付款但已有 open_id → 不应被改动
        val already = save("T_ALREADY", PayOrder.STATUS_PAID, openId = "066EXISTING",
            notifyRaw = "buyer_open_id=066AAA")
        // 未付款 → 不补（没有买家）
        val unpaid = save("T_UNPAID", PayOrder.STATUS_CREATED, notifyRaw = "buyer_open_id=066BBB")
        // 已付款但无留档 → 无从提取
        val noRaw = save("T_NO_RAW", PayOrder.STATUS_PAID, notifyRaw = null)

        val filled = backfill.backfill()

        assertEquals("066AAA", orders.findById(target).get().buyerOpenId, "应回填出 open_id")
        assertEquals("066EXISTING", orders.findById(already).get().buyerOpenId, "已有值不能被覆盖")
        assertNull(orders.findById(unpaid).get().buyerOpenId, "未付款订单不该被补")
        assertNull(orders.findById(noRaw).get().buyerOpenId, "无留档无从提取")
        assertTrue(filled >= 1, "至少应回填 1 笔")
    }

    @Test
    fun `通过启动事件回填时数据必须真正落库`() {
        // 这条防的是「注解写了但代理没生效」——自调用（this.backfill()）会绕过
        // Spring 事务代理，实体改了但脏检查不 flush，事务提交后库里一个字都没变，
        // 而日志照样打「已回填 N 笔」。第一次上线正是这样：日志报成功，库里仍是 null。
        //
        // 所以这里走**真实的事件入口** onReady()，再用 EntityManager 清一级缓存后
        // 重新查库 —— 只看返回值或只读缓存中的实体都会漏掉这个 bug。
        val no = save("T_VIA_READY_EVENT", PayOrder.STATUS_PAID, notifyRaw = "buyer_open_id=066READY")

        backfill.onReady()

        // 用 repository 重新查：它会开新事务并读库，
        // 避免依赖测试线程里的一级缓存（那样即使没落库也可能"看起来"改成功了）。
        val reloaded = orders.findById(no).orElse(null)
        assertEquals("066READY", reloaded?.buyerOpenId, "经启动事件回填后，值必须真的写进库里")
    }

    @Test
    fun `重复回填是幂等的`() {
        save("T_IDEMPOTENT", PayOrder.STATUS_PAID, notifyRaw = "buyer_open_id=066IDEM")

        backfill.backfill()
        val second = backfill.backfill()

        assertEquals(0, second, "第二次不应再改动任何订单")
    }

    private fun save(
        no: String,
        status: String,
        openId: String? = null,
        notifyRaw: String?,
    ): String {
        orders.save(
            PayOrder(
                outTradeNo = no,
                productId = "pro_permanent",
                subject = "Test PRO",
                amountFen = 399,
                status = status,
                buyerOpenId = openId,
                createdAt = System.currentTimeMillis(),
                paidAt = if (status == PayOrder.STATUS_PAID) System.currentTimeMillis() else null,
                notifyRaw = notifyRaw,
            )
        )
        return no
    }
}
