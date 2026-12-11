package com.juge.lklpay.service

import com.juge.lklpay.config.EntitlementProperties
import com.juge.lklpay.config.PayProperties
import com.juge.lklpay.domain.PayOrder
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * 「给一笔已确认付款的订单签发 PRO 凭证」——三条发放路径的唯一实现。
 *
 * ## 为什么抽出来
 *
 * 凭证签发原先散在两处：`AlipayController.confirmedPaidFields()`（查单路径）与
 * `recover()`（找回路径）。两条路径各自判一遍「这笔订单够不够格」，判据还是
 * `PayOrderService.isProEntitling` 抽出来之后才统一。现在网页收银台是第三条路径，
 * 再复制一遍就等于把「加 SKU 时的资损口子」乘以三。
 *
 * 三条路径的共同前提：
 *   - 订单必须是 PAID（不是「网关说是」，是本地落库的结论）
 *   - 商品与金额必须满足 [PayOrderService.isProEntitling]
 *   - 只有满足这两条才签发；任一不满足都返回 null，而不是签一份「空权益」
 *
 * ## 与付款判定的边界
 *
 * 本类**不做任何付款判定**。调用方必须先自己确认付款（查单 / 验签通知 / 找回授权），
 * 再把订单号交进来。把「判断是否付款」和「签发权益」混在一个方法里，
 * 是这类系统最常见的一处越权：某条路径忘了先判，就直接拿到凭证。
 *
 * ## 与设备绑定的边界（2026-11-28 新增）
 *
 * 同理，本类也**不做**设备放行判定 —— 那是 [DeviceBindingService] 的事。
 * 调用方先问绑定服务拿到结论，再把 deviceKeyHash 传进来。
 * 这样「谁是买主」「哪台设备」「够不够格」三件事各有唯一归属，
 * 不会出现「某条路径顺手跳过了绑定检查」。
 */
@Service
class EntitlementIssuanceService(
    private val payProperties: PayProperties,
    private val payOrderService: PayOrderService,
    private val entitlementSigner: EntitlementSigner,
    private val props: EntitlementProperties,
) {

    private val log = LoggerFactory.getLogger(EntitlementIssuanceService::class.java)

    /** 凭证签发是否可用（私钥读得出来） */
    val ready: Boolean get() = entitlementSigner.ready

    /**
     * 复核一段完整凭证（验签 + 解析）。
     *
     * 只回答「这段凭证是不是本服务端签的、里面写了什么」；
     * 订单状态、商品/金额、设备归属由 Controller 逐项再判。
     */
    fun verifyCredential(credential: String): EntitlementSigner.VerifiedEntitlement? =
        entitlementSigner.verify(credential)

    /**
     * 按订单号签发凭证。
     *
     * @param deviceKeyHash 已通过 [DeviceBindingService] 校验的设备标识。
     *   调用方必须保证它来自 `BindResult.Allowed` 或 `rebindAfterIdentityVerified == true`，
     *   不能直接把用户请求里的原始值传进来 —— 那等于跳过绑定检查。
     * @return 凭证字符串；订单不存在、未支付、商品/金额不符、未带设备标识、签发失败时返回 null
     */
    fun issueForOrder(outTradeNo: String, deviceKeyHash: String?): String? {
        if (!ready) {
            log.warn("权益凭证私钥不可用，跳过签发 outTradeNo={}", Sensitive.safeLog(outTradeNo))
            return null
        }
        val device = deviceKeyHash?.takeIf { it.isNotBlank() }
        if (device == null) {
            log.error("拒绝签发：未提供设备标识 outTradeNo={}", Sensitive.safeLog(outTradeNo))
            return null
        }

        val order = payOrderService.find(outTradeNo)
        val expectedFen = payProperties.products[PayOrderService.PRODUCT_ID]?.amountFen
        if (!PayOrderService.isProEntitling(order, expectedFen)) {
            if (order != null && order.status == PayOrder.STATUS_PAID) {
                // 已支付但商品/金额不合规：这是需要人工看的信号，不是正常分支
                log.error(
                    "已支付订单不满足权益条件，拒绝签发 outTradeNo={} productId={} amountFen={}",
                    Sensitive.safeLog(outTradeNo),
                    Sensitive.safeLog(order.productId),
                    order.amountFen,
                )
            }
            return null
        }

        // isProEntitling 已保证 order 非空；Kotlin 无法跨函数收窄，这里显式断言。
        // 用 checkNotNull 而不是 !!：万一将来判据被改动，宁可抛一个带消息的异常，
        // 也不要留一个 NPE 在没有栈上下文的地方。
        val paidOrder = checkNotNull(order) { "isProEntitling 与 order 非空性不一致" }
        val paidAt = paidOrder.paidAt ?: System.currentTimeMillis()
        // 买家标识缺失（历史数据 / 通知未到）时用订单号占位：
        // buyerHash 在客户端只用于日志与客服对账、不参与放行，所以不会削弱授权。
        val buyerIdentity = paidOrder.buyerUserId?.takeIf { it.isNotBlank() } ?: outTradeNo

        return runCatching {
            entitlementSigner.issue(
                buyerUserId = buyerIdentity,
                productId = PayOrderService.PRODUCT_ID,
                paidAt = paidAt,
                deviceKeyHash = device,
            )
        }.onFailure {
            log.error("凭证签发失败 outTradeNo={}", Sensitive.safeLog(outTradeNo), it)
        }.getOrNull()
    }
}
