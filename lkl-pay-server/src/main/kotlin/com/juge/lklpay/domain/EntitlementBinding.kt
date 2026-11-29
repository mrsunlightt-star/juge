package com.juge.lklpay.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table

/**
 * 「一份付费订单已激活在哪台设备上」—— 单一设备授权模型的落库形态。
 *
 * ## 为什么需要这张表
 *
 * 2026-11-28 之前，凭证（[com.juge.lklpay.service.EntitlementSigner]）只带
 * productId / buyerHash / paidAt / issuedAt / nonce，**没有任何设备约束**：
 * 任何人拿到一份有效的 PRO 凭证字符串，复制到第二台设备的 prefs 里就能用。
 * 这不是「RSA 被破解」，而是授权模型本身没写「一台」两个字 ——
 * 而 UI 上写的却是「激活后与本机绑定」。代码与承诺不一致。
 *
 * 现在产品定位明确为**一台设备**，于是把「哪台设备占用了这份授权」变成一条
 * 服务端记录：签发前先占位，占位失败（已被别的设备占用）就拒绝签发。
 *
 * ## 为什么绑定在「订单」而不是「买家」
 *
 * 订单是这份权益的唯一凭据（一次付款 = 一份授权）。绑定在买家上会让
 * 「同一人买两次」共用一个设备位，也会让「一次购买、两笔订单」的异常数据互相干扰。
 * 绑定在订单上，语义最窄、最好对账：一行 = 一份授权 = 一台设备。
 *
 * ## 换机怎么办
 *
 * 走 `/api/alipay/recover`：用户用当初付款的支付宝账号授权，服务端确认
 * 「他确实是这份订单的买主」之后，把 [deviceKeyHash] **改写**成新设备并留痕
 * （[prevDeviceKeyHash]），这就是迁移。除此之外没有任何路径能改动这一列 ——
 * 兑换码和网页 token 都只尝试「首次占位」，不做改写。
 *
 * ## 设备标识本身不是密钥
 *
 * [deviceKeyHash] 是客户端设备公钥的 SHA-256，公开也不影响安全：
 * 伪造它只能骗到「同一个订单的占用位」，而拿到凭证的前提仍然是服务端用私钥签名。
 * 它的作用是**授权约束**（一台设备），不是**身份认证**。
 */
@Entity
@Table(
    name = "entitlement_binding",
    indexes = [
        // 「这台设备占了哪些授权」—— 排查「换机后老设备还在用」时要按它反查
        Index(name = "idx_entitlement_binding_device", columnList = "device_key_hash"),
    ],
)
class EntitlementBinding(
    /** 订单号。一份订单只能被一台设备占用，故直接作主键 */
    @Id
    @Column(name = "out_trade_no", length = 64, nullable = false)
    var outTradeNo: String = "",

    /** 当前占用该授权的设备标识：设备公钥的 SHA-256（base64url） */
    @Column(name = "device_key_hash", length = 128, nullable = false)
    var deviceKeyHash: String = "",

    /** 首次绑定时间（毫秒） */
    @Column(name = "bound_at", nullable = false)
    var boundAt: Long = 0,

    /**
     * 换机前的设备标识。
     *
     * 只在 [com.juge.lklpay.service.DeviceBindingService.rebind] 里被写入：
     * 每一次授权迁移都把上一台设备记在这里，客服据此回答「这个订单换过几次机」。
     * 只留最近一次 —— 完整历史在日志里，不值得为它再开一张表。
     */
    @Column(name = "prev_device_key_hash", length = 128)
    var prevDeviceKeyHash: String? = null,

    /** 最近一次换机时间（毫秒）；从未换机为 null */
    @Column(name = "rebound_at")
    var reboundAt: Long? = null,

    /** 累计换机次数。异常高的值往往意味着凭证在多个设备间来回搬 */
    @Column(name = "rebind_count", nullable = false)
    var rebindCount: Int = 0,
)
