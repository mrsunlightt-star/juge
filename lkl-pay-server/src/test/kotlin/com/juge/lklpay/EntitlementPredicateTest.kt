package com.juge.lklpay

import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.service.PayOrderService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 权益判据的纯函数单测（P1-10）。
 *
 * `PayOrderService.isProEntitling` 是 `/query` 与 `/recover` 两条签发路径共用的唯一判据。
 * 抽成 companion 纯函数的直接原因就是「能被这样单测」——不需要起 Spring、不需要 mock。
 *
 * ## 为什么这条值得单独测
 *
 * 收口前：`/recover` 有三重过滤（PAID + 商品 + 金额），`/query` 只判了 `status == PAID`。
 * 只有一个 SKU 时两者恰好等价，所以缺口不会暴露；一旦上第二个商品（哪怕 1 元小商品），
 * 买它就能在 `/query` 换到 PRO 凭证 —— 典型的「加商品时才炸」的资损口子。
 */
class EntitlementPredicateTest {

    private fun order(
        status: String = PayOrder.STATUS_PAID,
        productId: String = PayOrderService.PRODUCT_ID,
        amountFen: Long = 299,
    ) = PayOrder(
        outTradeNo = "T_PREDICATE",
        productId = productId,
        amountFen = amountFen,
        status = status,
    )

    @Test
    fun `已支付的 PRO 订单按目录价成交才算数`() {
        assertTrue(PayOrderService.isProEntitling(order(), expectedFen = 299))
    }

    @Test
    fun `未支付订单不算数`() {
        assertFalse(PayOrderService.isProEntitling(order(status = PayOrder.STATUS_CREATED), 299))
        assertFalse(PayOrderService.isProEntitling(order(status = PayOrder.STATUS_CLOSED), 299))
    }

    @Test
    fun `买了别的商品不算数`() {
        assertFalse(PayOrderService.isProEntitling(order(productId = "cheap_1yuan"), 299))
    }

    @Test
    fun `金额与目录价不符不算数`() {
        // 历史错价单（曾按 1.99 售出）不能顺手当 PRO 凭证的依据
        assertFalse(PayOrderService.isProEntitling(order(amountFen = 199), 399))
        assertFalse(PayOrderService.isProEntitling(order(amountFen = 1), 299))
    }

    @Test
    fun `目录里没有该商品时不校验金额（与既有行为一致）`() {
        // expectedFen 为空表示 pay.products 里还没有这个 SKU，
        // 此时只校验「已支付 + 商品 ID」，与收口前的 findPaidByBuyer 一致。
        assertTrue(PayOrderService.isProEntitling(order(amountFen = 1), expectedFen = null))
    }

    @Test
    fun `订单不存在时不算数`() {
        assertFalse(PayOrderService.isProEntitling(null, 299))
    }

    @Test
    fun `目录价变化后旧订单不再满足条件`() {
        // 改价是运维会做的事：调价后老订单的 amountFen 与新目录价不一致，
        // 按当前判据不再放行。这条把「改价会影响找回」这个后果固定下来，
        // 避免将来有人改价时以为「只影响新下单」。
        //
        // ## 2026-11-28 定价 ￥3.99 → ￥2.99 时确认过这个行为，有意保留
        //
        // 生产库里按旧价成交的订单只有 1 笔（开发者自己的联调首单），
        // 加「历史价豁免」分支保护的是 1 个不需要保护的对象，收益为负。
        // 真要支持多价并存，应当引入历史价表，而不是在这里加时间窗判据。
        // 详见 deploy/MIGRATION-2026-11-28.md 第 5 节。
        val oldOrder = order(amountFen = 199)
        assertTrue(PayOrderService.isProEntitling(oldOrder, expectedFen = 199))
        assertFalse(PayOrderService.isProEntitling(oldOrder, expectedFen = 299))
        assertEquals(199, oldOrder.amountFen)
    }
}
