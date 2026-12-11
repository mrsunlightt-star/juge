package com.juge.lklpay.service

import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.domain.WebPayToken
import com.juge.lklpay.repository.WebPayTokenRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.SecureRandom
import java.util.Base64

/**
 * 网页收银台的一次性令牌管理。
 *
 * 职责很窄：**把「订单号」换成一段可以安全放进 URL 的随机串，并且只能换一次。**
 *
 * ## 为什么要有这一层
 *
 * `/pay-result.html?token=xxx` 是用户浏览器地址栏里的东西。如果把订单号直接放进去，
 * 那么任何拿到该 URL 的人都能调 `/api/alipay/query`（无鉴权）换出一份永久 PRO 凭证。
 * URL 会进浏览器历史、进 Referer 头、进用户发来的截图，比 access.log 更不可控。
 *
 * 所以 URL 里只放 token：
 *   - 32 字节 CSPRNG（[SecureRandom]），base64url 无填充，不是可枚举的序号
 *   - 一次性：结果页第一次查询时消费掉，之后再访问只得到「已使用」
 *   - 短有效期：默认 45 分钟，略长于支付宝订单自身的 120 分钟的一半，
 *    留给「用户付完先没回页面、过一会儿再刷新」这种正常情形
 *
 * 与「兑换码」的区别：token 是给浏览器的，用户不该复制；兑换码是给用户看的，
 * 要在 App 里手输。两者都不绑设备，靠一次性消费防重放。
 */
@Service
class WebPayTokenService(
    private val tokens: WebPayTokenRepository,
    private val alipayProperties: com.juge.lklpay.config.AlipayProperties,
) {

    private val log = LoggerFactory.getLogger(WebPayTokenService::class.java)

    private val random = SecureRandom()

    /**
     * 签发一枚令牌。
     *
     * 同一订单重复签发时复用未过期的旧令牌：用户点两次「支付」可能产生两个浏览器流程，
     * 但没必要为此留两行记录，旧的还能用就继续用。
     *
     * 有效期默认跟随订单有效期（[ttlMinutesFor]），不再写死一个比订单短的常量 ——
     * 详见 [DEFAULT_TTL_MINUTES] 的说明。
     */
    @Transactional
    fun issue(outTradeNo: String, ttlMinutes: Long = ttlMinutesFor()): String {
        val now = System.currentTimeMillis()
        tokens.findByOutTradeNo(outTradeNo)
            ?.takeIf { it.consumedAt == null && it.expiresAt > now }
            ?.let { return it.token }

        val token = newToken()
        // 唯一约束兜底：同一订单的并发签发会撞 idx_web_pay_token_order_unique。
        // 撞了说明另一个请求刚插进去，重查一次用它的令牌 —— 否则结果页会拿到 500。
        runCatching {
            tokens.save(
                WebPayToken(
                    token = token,
                    outTradeNo = outTradeNo,
                    expiresAt = now + ttlMinutes * 60_000L,
                    createdAt = now,
                )
            )
        }.onFailure {
            tokens.findByOutTradeNo(outTradeNo)
                ?.takeIf { it.expiresAt > now }
                ?.let { existing -> return existing.token }
            throw it
        }
        return token
    }

    /**
     * 令牌有效期（分钟）= 订单有效期 + 余量。
     *
     * 必须 ≥ 订单有效期：订单在 120 分钟内都可能被支付成功，令牌若更早就过期，
     * 就会出现「钱收了、页面说凭据失效」。多给一点余量覆盖「付完刚好超时边缘、
     * 支付宝通知稍有延迟」的情形。
     */
    fun ttlMinutesFor(): Long =
        maxOf(DEFAULT_TTL_MINUTES, alipayProperties.orderExpireMinutes + TTL_MARGIN_MINUTES)

    /**
     * 查看令牌对应的订单号。
     *
     * ## 为什么不是「纯一次性」
     *
     * 结果页前端会**自动重试**若干次（付款回调通常延迟 1~3 秒）。如果令牌严格一次性，
     * 用户付完款、页面重试第二下就变成「订单凭据已失效」—— 这是把防重放设计
     * 错误地用成了防重试。
     *
     * ## 为什么也不是「一直有效」
     *
     * 令牌在 URL 里，会进浏览器历史、进 Referer、进用户随手发的截图。
     * 如果首屏看过之后仍然永久可用，那么「用户截图发给朋友」等于把凭证一起发出去。
     *
     * ## 取中间：首次查看之后只留一个重试窗口
     *
     * - 未查看过（consumedAt == null）：放行，并记下首次查看时间
     * - 已查看过：只放行 [RETRY_GRACE_MS] 之内的后续请求（覆盖前端自动重试）
     * - 超过宽限期 或 超过 [WebPayToken.expiresAt]：一律 null
     *
     * 这样「用户看过一眼之后，这条 URL 才真正失效」——截图外泄的常见时序
     * （先自己看，再分享）正好落在失效之后。
     *
     * @return 订单号；令牌不存在、已过期或已超出重试窗口时返回 null
     */
    // 必须开事务：下面会走 tokens.consume(...)，那是个 @Modifying 更新查询。
    // 没有事务时 Hibernate 会抛 TransactionRequiredException ——
    // 而且它发生在「用户刚付完钱、正要拿凭证」的那一刻，整条链路唯一一次
    // 的失败点就落在这里：异步通知已把订单置 PAID，结果页却 500，
    // 用户看到白屏，还以为钱白付了。cleanupExpired 一开始就写了 @Transactional，
    // 唯独这个最要紧的方法漏了 —— 单元测试把 service 整个 mock 掉，
    // 所以 111 个用例全绿也没发现。
    @Transactional
    fun peekOrderNo(token: String): String? {
        if (token.isBlank() || token.length > MAX_TOKEN_LEN) return null

        val record = tokens.findById(token).orElse(null) ?: return null
        val now = System.currentTimeMillis()

        if (record.expiresAt <= now) return null

        val consumedAt = record.consumedAt
        if (consumedAt == null) {
            // 首次查看：打上时间戳，之后的可用性由宽限期决定。
            //
            // **必须看返回值**（2026-11-28 修）。consume 是 CAS：
            //   条件里带 consumed_at is null，只有真正把 NULL 改成时间的那个请求返回 1。
            // 原先这里丢弃了返回值，于是两个并发请求都能读到 consumedAt == null，
            // 都能走到「首次授权」分支并返回订单号 —— 一次性语义静默失效，
            // 而且后写的那个会把先写的时间戳覆盖掉，宽限期从错误的时刻起算。
            // 这与 PayOrderRepository.markPaidIfCreated、RedeemCodeRepository.redeemIfUnused
            // 是同一类错误的同一个修法，只是这一处漏了收尾那一步。
            val won = tokens.consume(token, now)
            if (won == 1) return record.outTradeNo

            // 输了竞态：另一个请求刚刚消费掉。按「已消费」处理 —— 重读一次拿到
            // 真实的 consumedAt，再走宽限期判断。绝不能在这里直接 return 订单号。
            val fresh = tokens.findById(token).orElse(null) ?: return null
            val takenAt = fresh.consumedAt ?: return null
            return if (now - takenAt > RETRY_GRACE_MS) null else fresh.outTradeNo
        }

        if (now - consumedAt > RETRY_GRACE_MS) {
            log.info("结果页重试窗口已过，拒绝继续查看 outTradeNo={}", record.outTradeNo)
            return null
        }
        return record.outTradeNo
    }

    /** 定时清理过期令牌，避免这张表单调增长（每笔网页订单都会写一行） */
    @Transactional
    fun cleanupExpired(): Int {
        val removed = tokens.deleteExpired(System.currentTimeMillis())
        if (removed > 0) log.info("已清理 {} 条过期结果页令牌", removed)
        return removed
    }

    private fun newToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    companion object {
        /** 32 字节 = 256 位熵，base64url 后 43 个字符 */
        private const val TOKEN_BYTES = 32

        /** 43 字符正常；放宽到 64 以容纳将来换编码，同时挡住超长输入打库 */
        private const val MAX_TOKEN_LEN = 64

        /**
         * 令牌有效期的**下限**。真正的值由 [ttlMinutesFor] 按订单有效期算出来。
         *
         * 2026-11-28 之前这里硬编码 45 分钟，而支付宝订单 120 分钟 —— 中间有
         * 75 分钟的缝：用户在第 46~120 分钟之间付款，支付宝照样收款、异步通知照样
         * 把订单置 PAID，但结果页的 token 早已过期，用户付了钱却看不到任何凭证。
         *
         * 现在改为「不短于订单有效期」，并把兑换码签发挪到付款确认时（见
         * WebPayController 的说明），双保险：即使 token 这条路径彻底失效，
         * 用户仍能凭 App 内的找回/兑换拿到权益。
         */
        const val DEFAULT_TTL_MINUTES = 45L

        /** 令牌比订单多活的余量：覆盖「付完刚好卡在订单过期边缘」的通知延迟 */
        private const val TTL_MARGIN_MINUTES = 15L

        /**
         * 首次查看后的重试宽限期。
         *
         * 结果页的自动重试是 2.5 秒一次、最多 16 次 ≈ 40 秒。给 10 分钟留足余量
         * （用户可能中途切走再回来刷新），同时保证「看完截图分享」这种时序下
         * 令牌已经失效。
         */
        const val RETRY_GRACE_MS = 10 * 60_000L

        /** 订单状态对外文案（结果页直接展示，不暴露内部状态机常量名） */
        fun statusText(status: String): String = when (status) {
            PayOrder.STATUS_PAID -> "已支付"
            PayOrder.STATUS_CLOSED -> "已关闭"
            PayOrder.STATUS_REFUNDED -> "已退款"
            else -> "待支付"
        }
    }
}
