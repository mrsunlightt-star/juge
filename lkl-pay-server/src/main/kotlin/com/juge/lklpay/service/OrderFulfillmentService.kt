package com.juge.lklpay.service

import com.juge.lklpay.domain.PayOrder
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * 「付款确认之后该发的东西」——兑换码的**唯一**签发点。
 *
 * ## 为什么单独抽出来（2026-11-28 的核心修复）
 *
 * 原先兑换码只在 `/api/webpay/result` 里签发，也就是**只有用户回来看结果页时才发**。
 * 而结果页的 token 是短命的（首次访问后只留 10 分钟重试窗口）。
 * 两者一叠加就是一条必然踩中的死路：
 *
 * ```
 * 用户付款成功（支付宝已收款）
 *   → 但页面在 PENDING 时被打开过，token 已消费、宽限期已过
 *   → 回跳时 token 失效，410
 *   → 而兑换码因为「没人来看结果页」，从来没被创建
 *   → 用户付了钱，页面上什么都没有，App 里也无码可输
 * ```
 *
 * 根因不是 token 太短，而是**发货动作挂在了「用户来查看」这个事件上**。
 * 现在改挂到「付款被确认」这个事件上：异步通知、主动查单、找回命中，任何一条
 * 确认了付款都会走到这里。用户看不看结果页，与他能不能拿到货无关。
 *
 * ## 幂等
 *
 * [RedeemCodeService.issueFor] 本身幂等（先查后插 + 唯一约束），
 * 所以这里可以被放心地重复调用：通知重投、结果页反复刷新、运维手动补发都安全。
 *
 * ## 它不签发凭证
 *
 * 凭证是**设备绑定**的（[DeviceBindingService]），只有知道「哪台设备」时才能签，
 * 而付款确认发生在服务端、没有任何设备信息。所以这里只发兑换码 ——
 * 兑换码是跨设备的中介物：用户在任意设备上输入它，那一刻才完成设备绑定。
 */
@Service
class OrderFulfillmentService(
    private val payOrderService: PayOrderService,
    private val redeemCodeService: RedeemCodeService,
    private val payProperties: com.juge.lklpay.config.PayProperties,
) {

    private val log = LoggerFactory.getLogger(OrderFulfillmentService::class.java)

    /**
     * 付款确认后补发兑换码。
     *
     * 只在订单确实满足发货条件时发（PAID + 商品 + 金额），
     * 判据复用 [PayOrderService.isProEntitling]，与凭证签发保持同一套。
     *
     * 失败不抛：调用方是异步通知/查单路径，那里抛异常会污染「已经付款成功」
     * 这个事实的回报。发码失败只记 ERROR，结果页和找回路径都还能补发。
     *
     * @return 兑换码；不满足发货条件或签发失败时 null
     */
    fun fulfill(outTradeNo: String): String? {
        val order = payOrderService.find(outTradeNo) ?: return null
        val expectedFen = payProperties.products[PayOrderService.PRODUCT_ID]?.amountFen
        if (!PayOrderService.isProEntitling(order, expectedFen)) {
            if (order.status == PayOrder.STATUS_PAID) {
                log.error(
                    "已支付订单不满足发货条件，未签发兑换码 outTradeNo={} productId={} amountFen={}",
                    Sensitive.safeLog(outTradeNo),
                    Sensitive.safeLog(order.productId),
                    order.amountFen,
                )
            }
            return null
        }

        return runCatching { redeemCodeService.issueFor(outTradeNo) }
            .onFailure { log.error("兑换码签发失败 outTradeNo={}", Sensitive.safeLog(outTradeNo), it) }
            .getOrNull()
    }

    /**
     * 只读查询：这笔订单的兑换码。
     *
     * 与 [fulfill] 分开是为了让结果页保持「展示」语义 —— 展示路径顺手写库
     * 会让「谁在什么时候触发了发货」变得不可追溯。结果页发现没有码时，
     * 由它显式决定是否补发（见 WebPayController）。
     */
    fun findCode(outTradeNo: String): String? = redeemCodeService.findFor(outTradeNo)
}
