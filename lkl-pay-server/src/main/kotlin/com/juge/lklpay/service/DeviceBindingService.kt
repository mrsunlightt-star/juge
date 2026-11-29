package com.juge.lklpay.service

import com.juge.lklpay.domain.EntitlementBinding
import com.juge.lklpay.repository.EntitlementBindingRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 单一设备授权：把「一份付费订单」钉在「一台设备」上。
 *
 * ## 它解决的具体问题
 *
 * 2026-11-28 之前凭证不含任何设备字段，权限判定只有一句
 * `productId == pro_permanent`。于是一份凭证字符串复制到第二台设备的 prefs 就能用，
 * 而 App 界面上写的是「激活后与本机绑定」——**承诺了代码没做的事**。
 *
 * 现在政策是「一台设备」，因此把绑定关系落库，并在签发前校验。
 *
 * ## 三条签发路径各自的语义（重要）
 *
 * | 路径 | 设备已被别人占用时 |
 * |---|---|
 * | 网页结果页 `/api/webpay/result` | **拒绝签发**，提示去 App 找回（换机） |
 * | 兑换码 `/api/webpay/redeem` | **拒绝签发**，同上 |
 * | 换机找回 `/api/alipay/recover` | **允许改写**，这是唯一合法的迁移通道 |
 *
 * 前两条是「新设备想抢已经属于别人的授权」，第三条是「买主本人带着支付宝身份来迁移」。
 * 区分点不是设备，而是**能不能证明自己是买主** —— 所以只有 recover 能 rebind。
 *
 * ## 设备标识从哪来
 *
 * 客户端首次启动生成一对 RSA 密钥（私钥进 Android Keystore，不可导出），
 * 把公钥的 SHA-256（base64url）当设备标识传给服务端。服务端只存这个哈希。
 *
 * 为什么是「公钥哈希」而不是 Android ID / ANDROID_ID：
 *   - ANDROID_ID 自 Android 8 起按签名+用户隔离，重装即变，且用户可重置；
 *   - 设备指纹类方案在这个产品上属于过度收集，与「不设账号、不收集用户信息」的对外承诺冲突；
 *   - 公钥哈希天然稳定（随 App 数据存续）、不可反推、与硬件标识无关。
 * 它不是密钥、公开也无害（见 [com.juge.lklpay.domain.EntitlementBinding] 的说明）。
 */
@Service
class DeviceBindingService(
    private val bindings: EntitlementBindingRepository,
) {

    private val log = LoggerFactory.getLogger(DeviceBindingService::class.java)

    /** 绑定结论 */
    sealed interface BindResult {
        /** 可以签发凭证 */
        data class Allowed(val deviceKeyHash: String) : BindResult

        /**
         * 这份授权已经绑在另一台设备上，且本次调用方无权迁移。
         *
         * @param deviceKeyHash 本次请求的设备（用于日志），不是已占用者
         */
        data class OccupiedByOther(val deviceKeyHash: String) : BindResult

        /** 调用方没带设备标识。**不接受空值放行** —— 那等于把设备绑定做成可选项 */
        data object DeviceKeyMissing : BindResult
    }

    /**
     * 校验（并在首次时占用）设备位。
     *
     * @param outTradeNo 订单号
     * @param deviceKeyHash 客户端设备标识；null/空白 = 未提供
     * @return 是否允许签发凭证
     */
    @Transactional
    fun claim(outTradeNo: String, deviceKeyHash: String?): BindResult {
        val key = deviceKeyHash?.takeIf { it.isValidDeviceKey() } ?: return BindResult.DeviceKeyMissing

        // 先尝试占位：这一步在「首次激活」时成功，是绝大多数情况
        val bound = bindings.bindIfAbsent(outTradeNo, key, System.currentTimeMillis())
        if (bound > 0) return BindResult.Allowed(key)

        // 占位失败：要么已被自己占用（重复激活/重试），要么被别人占用。
        // 必须重新读一次再判断 —— 不能把「失败」直接当成「被别人占了」，
        // 否则用户重装 App 后的正常重试会被误判成换机。
        val existing = bindings.findById(outTradeNo).orElse(null)
            ?: return run {
                // 极端罕见：占位没成功、行又不存在（并发删除？）。按拒绝处理，
                // 宁可让用户重试一次，也不要在不确定的状态下签发。
                log.error("设备绑定状态不一致 outTradeNo={} 占位失败且无记录", Sensitive.safeLog(outTradeNo))
                BindResult.OccupiedByOther(key)
            }

        return if (existing.deviceKeyHash == key) {
            BindResult.Allowed(key)
        } else {
            log.warn(
                "拒绝在第二台设备上签发同一份权益 outTradeNo={} 已绑定设备={} 请求设备={} 已换机次数={}",
                Sensitive.safeLog(outTradeNo),
                Sensitive.shortHash(existing.deviceKeyHash),
                Sensitive.shortHash(key),
                existing.rebindCount,
            )
            BindResult.OccupiedByOther(key)
        }
    }

    /**
     * 换机迁移：把授权从旧设备改写到新设备。
     *
     * **只允许在买主已完成支付宝身份核验之后调用**（即 `/api/alipay/recover` 里
     * `paid` 非空那一支）。这是整条链路上唯一能改写 [EntitlementBinding.deviceKeyHash]
     * 的入口，因此这里的调用点必须保持只有一处 —— 多一个调用点就等于多一个绕过设备绑定的后门。
     *
     * 幂等：同一台设备重复找回时不会累加 rebindCount（那会让「换机次数」失真，
     * 而这个数字是客服判断「凭证被多人倒卖」的依据）。
     *
     * @return true = 迁移完成（或本来就绑在这台设备上）
     */
    @Transactional
    fun rebindAfterIdentityVerified(outTradeNo: String, deviceKeyHash: String?): Boolean {
        val key = deviceKeyHash?.takeIf { it.isValidDeviceKey() } ?: return false

        val existing = bindings.findById(outTradeNo).orElse(null)
        if (existing == null) {
            // 老订单：政策上线前就卖出去、从未绑定过。首次在找回流程里补绑。
            val inserted = bindings.bindIfAbsent(outTradeNo, key, System.currentTimeMillis())
            if (inserted > 0) {
                log.info("老订单首次补绑设备 outTradeNo={} device={}", Sensitive.safeLog(outTradeNo), Sensitive.shortHash(key))
                return true
            }
            // 并发：别人刚插进去，再读一次按下面的常规路径处理
            return rebindAfterIdentityVerified(outTradeNo, key)
        }

        if (existing.deviceKeyHash == key) {
            // 同一台设备重复找回（重装、清数据）：不是换机，不该计数
            return true
        }

        val affected = bindings.rebindIfCurrent(
            outTradeNo = outTradeNo,
            expectedCurrent = existing.deviceKeyHash,
            newDeviceKeyHash = key,
            now = System.currentTimeMillis(),
        )
        if (affected > 0) {
            log.info(
                "换机迁移完成 outTradeNo={} 旧设备={} 新设备={} 累计换机={}",
                Sensitive.safeLog(outTradeNo),
                Sensitive.shortHash(existing.deviceKeyHash),
                Sensitive.shortHash(key),
                existing.rebindCount + 1,
            )
            return true
        }
        // CAS 落空：并发的另一次换机抢先改了。重读后再判一次，
        // 若已落在我们要的那台设备上就仍算成功。
        return bindings.findById(outTradeNo).orElse(null)?.deviceKeyHash == key
    }

    /** 供运维/客服查询：这份订单当前绑在哪台设备、换过几次 */
    fun describe(outTradeNo: String): String? = bindings.findById(outTradeNo).orElse(null)?.let {
        "device=${Sensitive.shortHash(it.deviceKeyHash)} boundAt=${it.boundAt} " +
            "rebindCount=${it.rebindCount} reboundAt=${it.reboundAt}"
    }

    /**
     * 设备标识的格式校验。
     *
     * 客户端传的是 SHA-256 的 base64url（无填充，43 字符）。这里只做**形状**校验：
     * 它不承担安全职责（凭证仍由服务端私钥签名），但必须挡住空串、
     * 超长串（直接打库）和明显伪造的短串（那会让「一台设备」形同虚设，
     * 例如所有人传 "1" 就都算同一台设备）。
     */
    private fun String.isValidDeviceKey(): Boolean =
        length in MIN_DEVICE_KEY_LEN..MAX_DEVICE_KEY_LEN &&
            all { it.isLetterOrDigit() || it == '-' || it == '_' }

    companion object {
        /** SHA-256 base64url 无填充 = 43 字符。留一点余量以容纳将来的编码变更 */
        const val MIN_DEVICE_KEY_LEN = 32
        const val MAX_DEVICE_KEY_LEN = 88
    }
}
