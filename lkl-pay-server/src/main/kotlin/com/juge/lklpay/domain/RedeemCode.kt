package com.juge.lklpay.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table

/**
 * 网页购买后交给用户的兑换凭证。
 *
 * ## 为什么需要「码」而不是直接把订单号给用户
 *
 * 用户在网页付完款，需要把「我买过」这件事带回 App。最直觉的做法是让他输入订单号，
 * 但订单号能直接调 `/api/alipay/query` 换出凭证 —— 而订单号会出现在浏览器 URL、
 * 支付宝账单、用户随手发的截图里。给一个**只能换一次、且与订单号无关**的码，
 * 泄露面小得多。
 *
 * ## 码的形态
 *
 * `XXXX-XXXX-XXXX-XXXX`：4 组 × 4 位 = 16 个字符，取自去掉了 `0O1Il` 的 31 字母表。
 * 纯手输场景下这是硬要求 —— 用户抄错一位就要联系客服。
 * 31^16 ≈ 6.0e23（约 79 bit）的空间，配合「一次性 + 限流 + 必须已支付才存在」，枚举不成立。
 * （原注释写的是「`JG-XXXX-XXXX`、32^8 ≈ 1.1e12」，与实际长度和字母表都不符，2026-11-28 校正。）
 *
 * ## 与 WebPayToken 的区别
 *
 * | | WebPayToken | RedeemCode |
 * |---|---|---|
 * | 给谁 | 浏览器 | 用户（手抄/复制） |
 * | 形态 | 43 字符 base64url | `JG-XXXX-XXXX` |
 * | 生命周期 | 45 分钟 | 7 天 |
 * | 用途 | 结果页展示 | App 内兑换 |
 *
 * 一张订单两者都会发：浏览器用 token 看结果页，用户用码回 App 激活。
 */
@Entity
@Table(
    name = "redeem_code",
    indexes = [
        // 按订单查（同一笔订单重复发货时去重、客服按单核对）。
        //
        // **唯一**（2026-11-28 修）：`issueFor` 是「先 find 再 save」，
        // 两个并发请求（结果页重复查询 + 客服后台补发）都会读到「没有」，
        // 于是各插一行 —— 一笔付款产出两个可用码，等于把一份权益卖成两份。
        // 唯一约束把并发交给数据库裁决，冲突方重查既有码。
        //
        // 历史库升级前同样要先清理重复行：
        //   delete from redeem_code where code not in
        //     (select min(code) from redeem_code group by out_trade_no);
        Index(name = "idx_redeem_code_order_unique", columnList = "out_trade_no", unique = true),
    ],
)
class RedeemCode(
    /** 主键就是码本身，形如 JG-ABCD-EFGH */
    @Id
    @Column(name = "code", length = 32, nullable = false)
    var code: String = "",

    @Column(name = "out_trade_no", length = 64, nullable = false)
    var outTradeNo: String = "",

    /**
     * 已兑换时间；null = 未使用。
     * 兑换走 CAS（`where status = UNUSED`），只有从 null 变成时间的那一次成功。
     */
    @Column(name = "redeemed_at")
    var redeemedAt: Long? = null,

    /** 过期时间（毫秒）。过期后连查询都不受理 */
    @Column(name = "expires_at", nullable = false)
    var expiresAt: Long = 0,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = 0,
)
