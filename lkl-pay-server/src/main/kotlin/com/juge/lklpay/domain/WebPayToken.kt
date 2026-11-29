package com.juge.lklpay.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table

/**
 * 网页收银台的一次性结果令牌。
 *
 * ## 为什么不能把订单号放进回跳 URL
 *
 * `/api/alipay/query?outTradeNo=xxx` 是**无鉴权**接口：任何拿到订单号的人都能换到一份
 * 永久有效、不绑设备的 PRO 凭证。这个账在 nginx 片段里已经算过一次（`access_log off`
 * 的理由就是「订单号泄露 = 全部 PRO 泄露」）。浏览器回跳 URL 比 access.log 更暴露：
 * 它会进浏览器历史、进 Referer、进用户随手截的图。
 *
 * 所以回跳只带 [token]：
 *   - 由服务端在 create 时生成，与 outTradeNo 一对一
 *   - 一次性消费（CAS），重放只能得到「已兑换」而不是新凭证
 *   - 短有效期，过期即失效
 *
 * 与 `RedeemCode` 的区别：兑换码是给用户看、用户在 App 里手输的；
 * token 是给浏览器用、用户永远不该复制它。
 */
@Entity
@Table(
    name = "web_pay_token",
    indexes = [
        // 按订单号反查（create 后立刻要回填 token、对账时按单查）。
        //
        // **唯一**（2026-11-28 修）：原先只是普通索引，而 issue() 用
        // findByOutTradeNo() 返回单个实体 —— 用户并发点两次「支付」产生两行同订单
        // token 后，这条查询会抛 IncorrectResultSizeDataAccessException，
        // 结果页直接 500，用户付完钱看到白屏。唯一约束把「两行」从根上堵掉。
        //
        // 注意：历史库里可能已有重复行，升级前需先清理，否则建索引会失败：
        //   delete from web_pay_token where token not in
        //     (select min(token) from web_pay_token group by out_trade_no);
        Index(name = "idx_web_pay_token_order_unique", columnList = "out_trade_no", unique = true),
    ],
)
class WebPayToken(
    /** 随机串，本身就是凭据，故直接作为主键 */
    @Id
    @Column(name = "token", length = 64, nullable = false)
    var token: String = "",

    @Column(name = "out_trade_no", length = 64, nullable = false)
    var outTradeNo: String = "",

    /** 已兑换时间；null = 未使用。兑换走 CAS，只有从 null 变成时间的那一次成功 */
    @Column(name = "consumed_at")
    var consumedAt: Long? = null,

    /** 过期时间（毫秒）。订单本身 120 分钟有效，令牌略长一点，留出用户慢一步的空间 */
    @Column(name = "expires_at", nullable = false)
    var expiresAt: Long = 0,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = 0,
)
