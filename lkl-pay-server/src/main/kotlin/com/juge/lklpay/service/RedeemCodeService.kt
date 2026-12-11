package com.juge.lklpay.service

import com.juge.lklpay.domain.RedeemCode
import com.juge.lklpay.repository.RedeemCodeRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.SecureRandom

/**
 * 兑换码的生成与兑换。
 *
 * ## 码的字符集
 *
 * 去掉 `0O1Il` 与 `O/0`、`I/l/1` 这些易混字符后剩 32 个：
 * `23456789ABCDEFGHJKLMNPQRSTUVWXYZ`… 实际用的是下面的 [ALPHABET]。
 *
 * 这不是洁癖：用户是**手抄**这串码的。一个含 `0/O` 的码会让「抄错了」与
 * 「码用过了」在客服侧无法区分，多出来的沟通成本远高于字符集设计的成本。
 *
 * ## 熵
 *
 * 16 位 × log2(31) ≈ 79 bit ≈ 6.0e23 组合（原注释写「8 位 × 32 = 1.1e12」，
 * 与实际 [CODE_BODY_LEN] 和 [ALPHABET] 都不符，2026-11-28 校正）。
 * 单看数字不算大，但兑换必须满足三个前提才可能猜中：
 *   1. 码**存在**（只有已付款订单才有码）
 *   2. 码**未过期未兑换**
 *   3. 还要绕过 `/api/webpay/redeem` 的 10 次/分钟/IP 限流
 * 在一个订单量以千计的产品上，枚举在经济上完全不成立。
 *
 * ## 一次性
 *
 * 兑换走 repository 的 CAS（`where redeemedAt is null and expiresAt > now`），
 * 并发下只有一个请求能命中。兑换成功后**同一张码再兑换只能得到「已被使用」**，
 * 不会签出第二份凭证——凭证本身是幂等内容（同 buyerHash / 同 paidAt），
 * 但状态机必须严格，否则对账时会出现「一码多单」。
 */
@Service
class RedeemCodeService(
    private val codes: RedeemCodeRepository,
) {

    private val log = LoggerFactory.getLogger(RedeemCodeService::class.java)

    private val random = SecureRandom()

    /**
     * 为一张已支付的订单签发兑换码。
     *
     * 幂等：同一订单重复调用返回同一个码（异步通知重投、结果页重复查询都会走到这里）。
     * 不幂等的话，一笔付款会产出多个可用码，等于把一份权益卖成多份。
     *
     * ## 并发安全的实现方式（2026-11-28 修）
     *
     * 光靠「先 find 再 save」不够：两个并发请求都会读到「没有」，各自插一行。
     * 现在 `out_trade_no` 上有唯一约束，于是：
     *   - 正常路径：先查，有就返回（省一次 INSERT）
     *   - 并发路径：两个都 INSERT，数据库只放行一个；输的那个撞约束异常，
     *     捕获后重查，返回赢家写进去的码
     * 这样「一单一码」由数据库保证，而不是靠应用层的时序假设。
     */
    @Transactional
    fun issueFor(outTradeNo: String, ttlDays: Long = DEFAULT_TTL_DAYS): String {
        codes.findByOutTradeNo(outTradeNo)?.let { return it.code }

        val now = System.currentTimeMillis()
        // 极小概率撞码：重试若干次后放弃并记录 ERROR，由人工介入。
        // 不加唯一约束重试的话，第二个 save 会抛约束冲突，错误信息里带不出「撞码」这个语义。
        repeat(MAX_GENERATE_ATTEMPTS) {
            val code = generateCode()
            if (codes.findById(code).isPresent) return@repeat

            val saved = runCatching { codes.save(newCode(code, outTradeNo, now, ttlDays)) }
            if (saved.isSuccess) {
                // 日志不写明文码：它是持有者凭证，写进日志等于把「谁能激活」广播给
                // 日志文件、备份、采集系统和运维终端。订单号 + 记录主键足够定位。
                log.info(
                    "已为订单签发兑换码 outTradeNo={} codeId={} expiresAt={}",
                    Sensitive.safeLog(outTradeNo),
                    Sensitive.shortHash(code),
                    now + ttlDays * 24 * 60 * 60 * 1000L,
                )
                return code
            }

            // 保存失败：要么撞了 out_trade_no 唯一键（并发签发同单），
            // 要么极罕见地撞了 code 主键。前者直接返回既有码，后者重试。
            codes.findByOutTradeNo(outTradeNo)?.let { return it.code }
        }
        log.error("兑换码生成连续撞码 {} 次，需人工处理 outTradeNo={}", MAX_GENERATE_ATTEMPTS, Sensitive.safeLog(outTradeNo))
        throw IllegalStateException("兑换码生成失败，请重试")
    }

    private fun newCode(code: String, outTradeNo: String, now: Long, ttlDays: Long) = RedeemCode(
        code = code,
        outTradeNo = outTradeNo,
        expiresAt = now + ttlDays * 24 * 60 * 60 * 1000L,
        createdAt = now,
    )

    /** 该订单已有的码（结果页/客服查用），没有则 null */
    fun findFor(outTradeNo: String): String? = codes.findByOutTradeNo(outTradeNo)?.code

    /**
     * 兑换。
     *
     * @return 码对应的订单号；码不存在、已被兑换、已过期时返回 null
     */
    @Transactional
    fun redeem(code: String): String? {
        val normalized = normalize(code)
        if (normalized.isEmpty()) return null

        val record = codes.findById(normalized).orElse(null)
        if (record == null) {
            // 不区分「格式对但不存在」与「格式不对」：都是猜的，没必要给信号
            log.info("兑换请求的码不存在")
            return null
        }

        val affected = codes.redeemIfUnused(normalized, System.currentTimeMillis())
        if (affected == 0) {
            log.info("兑换码已被使用或已过期 outTradeNo={}", Sensitive.safeLog(record.outTradeNo))
            return null
        }

        log.info("兑换码兑换成功 outTradeNo={}", Sensitive.safeLog(record.outTradeNo))
        return record.outTradeNo
    }

    /**
     * 查这张码**是否已被自己兑换过**，并返回其订单号。
     *
     * 存在的理由：兑换是「消费码」与「签发凭证」两步，中间可能失败
     * （凭证私钥读不出、签发抛异常）。原先这种情形下码已经被标记为已兑换，
     * 用户再次提交只会得到「已被使用」—— 钱付了、码废了、凭证没有。
     *
     * 现在 `WebPayController.redeem` 在 `redeem()` 返回 null 之后调本方法：
     * 若码确实已兑换、且订单本身够格签发，就允许**重新签发凭证**（签发是幂等的），
     * 让用户重试一次即可自愈，而不是永久卡死。
     *
     * 安全性：本方法不改任何状态，只读；且只对「已兑换的码」返回订单号，
     * 猜码者拿不到任何新信息（他猜中的码本来就是无效的）。
     *
     * @return 码已兑换时的订单号；码不存在、未兑换、已过期时返回 null
     */
    @Transactional(readOnly = true)
    fun orderNoIfRedeemed(code: String): String? {
        val normalized = normalize(code)
        if (normalized.isEmpty()) return null
        val record = codes.findById(normalized).orElse(null) ?: return null
        return record.outTradeNo.takeIf { record.redeemedAt != null && record.expiresAt > System.currentTimeMillis() }
    }

    /**
     * 退款后作废该订单的兑换码。
     *
     * 退款流程里的关键一步：兑换码在付款确认时就已签发，退款后若仍然有效，
     * 用户可以先申请“未激活退款”、到账后再用码激活，等于白拿一份 PRO。
     * 这里只把 expiresAt 置为当前时间，保留记录供对账。
     */
    @Transactional
    fun expireForRefund(outTradeNo: String): Int {
        val affected = codes.expireForOrder(outTradeNo, System.currentTimeMillis())
        if (affected > 0) {
            log.warn(
                "退款已作废 {} 个兑换码 outTradeNo={}",
                affected,
                Sensitive.safeLog(outTradeNo),
            )
        }
        return affected
    }

    @Transactional
    fun cleanupExpired(): Int {
        val removed = codes.deleteExpired(System.currentTimeMillis())
        if (removed > 0) log.info("已清理 {} 个过期兑换码", removed)
        return removed
    }

    /**
     * 归一化用户输入。
     *
     * 用户会带上来各种东西：空格、全角连字符、小写、从聊天窗口粘来的零宽字符。
     * 全部吃掉再比对——这是「手抄一串码」这个交互必须做的容错，
     * 不是放宽校验：字符集仍然是那 32 个。
     */
    internal fun normalize(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\s\\u200B-\\u200D\\uFEFF]"), "")
            .replace('－', '-')     // 全角连字符
            .replace('—', '-')      // 破折号
            .replace('_', '-')      // 下划线当下划线用的人不少
            .uppercase()
        if (cleaned.isEmpty()) return ""
        // 去掉分隔符后按 4 位一组重排，让「没打连字符」与「打了」等价
        val bare = cleaned.replace("-", "")
        if (bare.length != CODE_BODY_LEN) return cleaned
        if (bare.any { it !in ALPHABET }) return cleaned
        return bare.chunked(4).joinToString("-")
    }

    private fun generateCode(): String {
        val body = buildString(CODE_BODY_LEN) {
            repeat(CODE_BODY_LEN) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
        }
        return body.chunked(4).joinToString("-")
    }

    companion object {
        /**
         * 31 个字符：去掉了 0/O/o、1/I/l/L 这些手抄时必然出错的组合。
         * 改这个集合会让**已发出的码**仍可兑换（比对时会先 uppercase + 校验字符集），
         * 但新码的字符范围会变——所以只在明确要换代时才动。
         *
         * 注意客户端 `WebPurchaseRedeem.REDEEM_CODE_ALPHABET` 抄的是同一份集合，
         * 改这里必须同步改那里，否则合法新码会在客户端被判成「格式不对」。
         */
        private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"

        /** 去掉分隔符后的字符数；4 组 × 4 位 = 16 个字符 */
        private const val CODE_BODY_LEN = 16

        private const val MAX_GENERATE_ATTEMPTS = 10

        /**
         * 兑换码有效期。
         *
         * 比令牌长得多：用户可能今天买、下周才想起来去 App 里激活。
         * 7 天足够覆盖「付款后放着」的正常情形，又不至于让一张码长期有效。
         */
        const val DEFAULT_TTL_DAYS = 7L
    }
}
