package com.juge.lklpay.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table

/**
 * 支付订单。
 *
 * 权益**不绑账号**：PRO 绑的是付款人的支付宝用户号 [buyerUserId]。
 * 用户重装 App 或换机后本地激活标记会丢失，届时可在 App 内发起支付宝授权，
 * 服务端凭同一个 user_id 反查这里的订单来核验「他确实买过」，无需账号体系。
 *
 * [buyerLogonId] 入库前由 [com.juge.lklpay.service.Sensitive.maskLogonId] 脱敏，
 * 只保留前 3 后 4，用于人工客服核对「这笔是不是你说的那个账号」，不可还原。
 */
@Entity
@Table(
    name = "pay_order",
    indexes = [
        // 「找回已购」按买家 user_id 反查，是唯一的等值查询入口，且会随订单量线性变慢。
        // 不建索引时这把查询是全表扫。
        Index(name = "idx_pay_order_buyer_user_id", columnList = "buyer_user_id"),
        // 找回现在按 open_id 查（user_id 已不再下发），这条索引是当前唯一的等值入口
        Index(name = "idx_pay_order_buyer_open_id", columnList = "buyer_open_id"),
        // 定时清理与运营查「哪些单还没付」都按状态 + 创建时间过滤
        Index(name = "idx_pay_order_status_created_at", columnList = "status,created_at"),
        // 完整凭证兑换：凭证里只有 paidAt，没有订单号，先按付款时间收窄候选
        Index(name = "idx_pay_order_paid_at", columnList = "paid_at"),
    ],
)
class PayOrder(
    @Id
    @Column(name = "out_trade_no", length = 64, nullable = false)
    var outTradeNo: String = "",

    @Column(name = "product_id", length = 64, nullable = false)
    var productId: String = "",

    @Column(name = "subject", length = 256, nullable = false)
    var subject: String = "",

    /** 金额，单位「分」。取自服务端商品目录，不接受客户端传入 */
    @Column(name = "amount_fen", nullable = false)
    var amountFen: Long = 0,

    /**
     * CREATED / PAID / CLOSED / REFUNDED。
     *
     * REFUNDED 是 2026-12-11 新增的终态：退款在支付宝后台人工发起后，由本机管理端点
     * 落库并作废兑换码。它不再满足 `isProEntitling`，防止「退款后凭码激活」。
     * 已激活用户本地凭证是离线的，无法远程撤回（协议也规定激活后不退）。
     */
    @Column(name = "status", length = 16, nullable = false)
    var status: String = STATUS_CREATED,

    /** 支付宝交易号 */
    @Column(name = "trade_no", length = 64)
    var tradeNo: String? = null,

    /**
     * 支付宝用户号（2088 开头的 user_id）：找回激活的旧主键。
     *
     * **2026-11-26 起支付宝在异步通知里不再下发这个字段**（隐私合规调整），
     * 改为只给 [buyerOpenId]。真实首单实测：notify 参数里只有 buyer_open_id，
     * 于是这一列恒为 null，「换机找回」按 user_id 反查永远查不到东西 ——
     * 而找回功能的自检只看 pid 配没配，配了照样报 recoveryReady=true。
     * 保留此列是为了兼容调整之前的历史订单。
     */
    @Column(name = "buyer_user_id", length = 64)
    var buyerUserId: String? = null,

    /**
     * 支付宝给本应用的买家标识（buyer_open_id）：**当前唯一可用的权益归属依据**。
     *
     * open_id 是「应用维度」的用户标识：同一个支付宝账号在不同 app_id 下
     * 拿到不同的 open_id，但同一个 app_id 下恒定。用它反查订单既够用
     * （我们只服务自己这一个应用），又比 user_id 更符合支付宝的隐私口径。
     *
     * 为什么不用 buyer_logon_id 代替：那一列入库前已脱敏（只留前 3 后 4），
     * 不可还原、也不可作为等值查询的键。
     */
    @Column(name = "buyer_open_id", length = 128)
    var buyerOpenId: String? = null,

    /** **已脱敏**的买家账号（手机号/邮箱），仅用于人工核对，不可还原 */
    @Column(name = "buyer_logon_id", length = 128)
    var buyerLogonId: String? = null,

    @Column(name = "created_at", nullable = false)
    var createdAt: Long = 0,

    @Column(name = "paid_at")
    var paidAt: Long? = null,

    /** 原始异步通知留档（其中 buyer_logon_id 已脱敏），用于对账与争议处理 */
    @Column(name = "notify_raw", length = 4000)
    var notifyRaw: String? = null,

    /**
     * App 内下单时随购买页带来的设备标识哈希（`buy.html?from=app&dk=…`）。
     *
     * 结果页在浏览器里拿不到设备标识；有了这一列，`/result` 在请求体没带
     * `deviceKey` 时可以用它签发绑定该设备的完整凭证。
     * 纯网页流程为 null，结果页仍只展示 16 位兑换码。
     *
     * 它只是随机数的 SHA-256，不含 IMEI / MAC / ANDROID_ID；服务端不拿它做身份认证，
     * 只用来约束「这份授权落在哪台设备」。
     */
    @Column(name = "checkout_device_key_hash", length = 128)
    var checkoutDeviceKeyHash: String? = null,
) {
    companion object {
        const val STATUS_CREATED = "CREATED"
        const val STATUS_PAID = "PAID"
        const val STATUS_CLOSED = "CLOSED"
        const val STATUS_REFUNDED = "REFUNDED"
    }
}
