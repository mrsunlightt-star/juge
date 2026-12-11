package com.juge.app.pay

import android.content.Context
import com.juge.app.data.DeviceIdentity
import com.juge.app.data.TrialManager
import com.juge.app.net.ServerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber

/**
 * 网页购买后的凭证兑换。
 *
 * ## 为什么需要它
 *
 * App 内支付（`alipay.trade.app.pay`）在支付宝侧要求「App 已上架」作为商户资质材料，
 * 而上架要求软著证书，审查期 60 日。2026-11-27 起 App 内支付整体下线，
 * 购买只有一条路：**从官网买** `https://puretxt.cn/buy.html` 走手机网站支付，
 * 付完拿到 16 位激活码或完整凭证，回到 App 用本类兑换。
 *
 * 这条手输路径与自动回跳（[WebCheckout.redeemByToken]）互为兜底：
 * 主路径是付款后浏览器自动唤回本 App，无需任何输入；但只要那一次唤回失败
 * （浏览器拦自定义 scheme、用户在弹窗上点了取消、付款后手滑关掉了页面），
 * 用户手上就只剩这张码。两条路的判据完全一致 —— 服务端签发凭证 + 客户端验签落盘。
 *
 * ## 与「找回」的关系
 *
 * 两者最终都落到同一个动作：服务端签一段凭证 → 客户端 [com.juge.app.data.EntitlementVerifier]
 * 验签 → [TrialManager.activateWithEntitlement] 写盘。区别只在**凭据来源**：
 *
 * | | 找回（[AlipayRecovery]） | 兑换（本类） |
 * |---|---|---|
 * | 凭据 | 支付宝授权拿 auth_code → 服务端反查订单 | 用户手输的凭证字符串 |
 * | 场景 | 换手机 / 重装 | 网页付款后首次激活 |
 * | 服务端接口 | `/api/alipay/recover` | `/api/webpay/redeem` |
 *
 * ## 兑换码的形态与校验
 *
 * 服务端把两种东西交给用户：16 位兑换码，或一段 `v1.<payload>.<sig>` 的完整凭证。
 * 客户端**先做本地验签与设备比对**（完整凭证），再提交服务端——
 * 本地验签只能回答「凭证是不是服务端签的、是不是本机的」，回答不了
 * 「这笔订单后来有没有退款」。退款状态在服务端，所以最终仍要由服务端确认一次；
 * 服务端确认后补发一份新凭证，客户端再次验签落盘。
 *
 * 兑换码走同一条服务端接口，但不在本地验签：它是服务端的短期凭据，不是签名凭证。
 * 本类只负责：格式粗筛（挡住明显的手误）→ 凭证本地预检 → 提交服务端 → 拿回凭证 → 验签落盘。
 *
 * 粗筛存在的意义是省一次网络往返，**不是安全边界**：真正的判断在
 * [TrialManager.activateWithEntitlement] 里的 RSA 验签。
 */
object WebPurchaseRedeem {

    sealed interface Outcome {
        /** 服务端确认有效且本地验签落盘成功 */
        data object Activated : Outcome

        /** 凭证格式明显不对（长度、字符集、段数），未发出网络请求 */
        data class Malformed(val message: String) : Outcome

        /** 服务端明确拒绝：码不存在、已被使用、已过期 */
        data class Rejected(val message: String) : Outcome

        /** 流程性失败（网络、服务端异常、本地落盘失败） */
        data class Failed(val message: String) : Outcome
    }

    /** 服务端兑换接口返回的结论 */
    internal data class RedeemResult(
        val credential: String,
        val paidAt: Long?,
    )

    /**
     * 可替换的协作方。
     *
     * [activate] 的 context 声明为可空：测试里用不到真实 Context（验签与写盘都在
     * TrialManager 内部，单测替换掉这一步即可），而让测试去造一个 Context 只会
     * 把纯逻辑测试拖进 Robolectric。生产路径下 [redeem] 传进来的 context 恒非空。
     */
    internal data class Dependencies(
        val redeem: suspend (String, String) -> Result<RedeemResult> = ::redeemRemote,
        /** 本机设备标识，可注入以免测试依赖 Context / SharedPreferences */
        val deviceKey: (Context?) -> String? = { context ->
            context?.let { DeviceIdentity.deviceKeyHash(it) }
        },
        /**
         * 完整凭证的本地预检：验签 + 设备归属。
         *
         * 只回答「凭证真不真、是不是本机的」，不回答「订单有没有退款」——
         * 后者必须由服务端确认。测试注入纯函数，避免把 Android 验签拖进 JVM 单测。
         */
        val verifyLocal: (String, String) -> Boolean = { credential, deviceKey ->
            com.juge.app.data.EntitlementVerifier.verifyForThisDevice(credential, deviceKey) != null
        },
        val activate: (Context?, String, Long?) -> Boolean = { context, credential, paidAt ->
            requireNotNull(context) { "生产路径必须传入 Context" }
            TrialManager.getInstance(context).activateWithEntitlement(
                credential = credential,
                payMethod = TrialManager.PAY_METHOD_WEB,
                activatedAt = paidAt ?: 0L,
            )
        },
    )

    /**
     * 兑换。
     *
     * @param rawCode 用户输入/粘贴的凭证
     */
    suspend fun redeem(context: Context, rawCode: String): Outcome =
        redeem(context, rawCode, Dependencies())

    internal suspend fun redeem(context: Context?, rawCode: String, dependencies: Dependencies): Outcome {
        val code = normalize(rawCode)

        // 粗筛：只挡明显的手误（少粘一段、粘了错的东西），省一次往返。
        // 不在这里判断「码对不对」—— 那是验签的事。
        validateShape(code)?.let { return Outcome.Malformed(it) }

        // 设备标识：产品定位是「一台设备」，服务端要求兑换必须带它。
        // 取不到就直接失败，不要退化成「不带标识继续」——那会被服务端拒，
        // 而且用户会收到一句看不懂的错误。
        val deviceKey = withContext(Dispatchers.IO) { dependencies.deviceKey(context) }
        if (deviceKey.isNullOrBlank()) {
            return Outcome.Failed("无法读取本机设备信息，请更新到最新版本后重试")
        }

        // 完整凭证先在本机验签 + 比对设备：伪造的、从别人那里复制的凭证
        // 不必发一次网络请求。注意本地通过**不等于**可以离线激活——
        // 退款状态只有服务端知道，下一跳仍要服务端确认。
        if (looksLikeCredential(code) && !dependencies.verifyLocal(code, deviceKey)) {
            return Outcome.Rejected("这份凭证不属于当前设备或已失效。换机请在 App 内用「支付宝找回」迁移授权")
        }

        val result = dependencies.redeem(code, deviceKey).getOrElse { e ->
            Timber.e(e, "WebPurchaseRedeem: 兑换请求失败")
            val api = e as? PayApi.ApiException
            val message = api?.message?.takeIf { it.isNotBlank() }
            // 服务端明确说「无效/已用/过期」时，把它归到 Rejected，
            // 让界面能给出「这张码用过了」这种准确提示，而不是笼统的「失败」。
            return if (api != null && !api.isRateLimited && !api.isConfigUnavailable) {
                Outcome.Rejected(message ?: "凭证无效或已被使用")
            } else {
                Outcome.Failed(message ?: "网络异常，请稍后重试")
            }
        }

        return withContext(Dispatchers.IO) {
            if (dependencies.activate(context, result.credential, result.paidAt)) {
                Outcome.Activated
            } else {
                // 服务端说有效、但本地验签不过：只可能是两端密钥不一致（换过密钥对）。
                // 这种情况给用户看「联系客服」比「重试」有用。
                Timber.e("WebPurchaseRedeem: 服务端返回的凭证本地验签失败")
                Outcome.Failed("凭证校验失败，请更新到最新版本或联系客服")
            }
        }
    }

    /** 去掉空白与零宽字符：从聊天窗口粘过来时常带上这些 */
    internal fun normalize(raw: String): String =
        raw.replace(Regex("[\\s\\u200B-\\u200D\\uFEFF]"), "")

    /**
     * 形状校验。
     *
     * 用户手上可能是**两种形态**里的任意一种（结果页把两种都给出来）：
     *
     * | 形态 | 样子 | 用途 |
     * |---|---|---|
     * | 兑换码 | `WCHX-CWTY-3CN4-HK6Y`（16 位，4 组） | 手抄 / 手输，服务端换凭证 |
     * | 完整凭证 | `v1.<base64url payload>.<base64url sig>` | 复制粘贴，直接验签落盘 |
     *
     * 曾经这里只放行三段式凭证 —— 结果是：弹窗的占位提示写着 `JG-XXXX-XXXX-XXXX-XXXX`
     * （兑换码的样子），用户照着输进去，却在**本地**就被一句「应为 v1.xxxx.yyyy 三段」
     * 挡回来，连一次网络请求都没发出。占位文案与实际判据互相矛盾，
     * 服务端 `/api/webpay/redeem` 明明接受兑换码，客户端却先把门关了。
     * 2026-11-26 真机首单付款后卡在这里，用户已付钱却拿不到会员。
     *
     * 所以判据改成「看起来像兑换码」或「看起来像凭证」任一即放行，
     * 真正的有效性判断仍然只由验签（凭证）与服务端（兑换码）回答。
     *
     * @return 错误提示；形状合法时返回 null
     */
    internal fun validateShape(code: String): String? {
        if (code.isBlank()) return "请输入购买后拿到的激活码"

        // 兑换码优先：16 位、仅去分隔符后可判，误判成本最低（猜错的码服务端会拒）
        if (looksLikeRedeemCode(code)) return null

        if (code.length > MAX_LENGTH) return "凭证过长，请确认是否粘贴了多余内容"

        val parts = code.split('.')
        if (parts.size != 3) {
            // 走到这里说明两种形态都不像。提示里把两种都写出来，
            // 用户才知道「我手上那张短码是合法的」，而不是怀疑自己买错了东西。
            return "激活码应为 16 位（如 3CN4-HK6Y-…) 或完整凭证（v1.xxxx.yyyy）"
        }
        if (parts[0] != PREFIX) return "凭证版本无法识别，请更新到最新版本"

        val allowed = Regex("^[A-Za-z0-9_-]+$")
        if (!allowed.matches(parts[1]) || !allowed.matches(parts[2])) {
            return "凭证含有非法字符，请重新复制完整凭证"
        }
        if (parts[1].length < MIN_PART_LENGTH || parts[2].length < MIN_PART_LENGTH) {
            return "凭证不完整，请重新复制"
        }
        return null
    }

    /**
     * 是否像一个兑换码：去掉连字符后 16 位、且全部落在服务端的字符集里。
     *
     * 字符集与服务端 `RedeemCodeService.ALPHABET` 同源（去掉了 0/O、1/I/L 这些
     * 手抄易错的字形）。客户端只做形状比对，**不**在本地判定码是否存在 ——
     * 那必须问服务端，否则等于把「猜码」的答案写在客户端里。
     */
    private fun looksLikeRedeemCode(code: String): Boolean {
        // 与服务端 RedeemCodeService.normalize 保持同一套分隔符口径：
        // 用户手抄/从聊天窗口粘过来时，全角连字符、破折号、下划线都当真连字符。
        // 早先这里只认 ASCII '-'，合法码会在客户端被“格式不对”挡下，一次请求都不发。
        val bare = code.replace(Regex("[-－—_]"), "").uppercase()
        if (bare.length != REDEEM_CODE_LENGTH) return false
        return bare.all { it in REDEEM_CODE_ALPHABET }
    }

    /**
     * 是否是完整凭证的形态：`v1.<payload>.<sig>` 三段。
     *
     * 只做形状判断；真假、设备归属由 [Dependencies.verifyLocal] 回答，
     * 退款状态由服务端回答。16 位兑换码不会被误判成凭证（段数不同）。
     */
    private fun looksLikeCredential(code: String): Boolean {
        val parts = code.split('.')
        return parts.size == 3 && parts[0] == PREFIX
    }

    // ==================== 服务端接口 ====================

    private suspend fun redeemRemote(code: String, deviceKey: String): Result<RedeemResult> = withContext(Dispatchers.IO) {
        runCatching {
            // 兑换码是「首次绑定设备」的入口（2026-11-28 起产品定位为「一台设备」），
            // 所以必须带上本机标识；服务端拿不到会回 DEVICE_KEY_REQUIRED。
            val body = JSONObject().apply {
                put("code", code)
                put("deviceKey", deviceKey)
            }
            val resp = ServerClient.post("/api/webpay/redeem", body)
            if (!resp.isOk) throw PayApi.failure(resp, "兑换失败，请稍后重试")

            val data = resp.body.getJSONObject("data")
            val credential = data.optString("credential")
            if (credential.isBlank()) {
                // 服务端成功但没给凭证：凭证私钥没配好。这里不能放行，
                // 否则会出现「提示成功但会员没生效」。
                throw PayApi.ApiException("服务端暂时无法签发凭证，请稍后重试或联系客服")
            }
            RedeemResult(
                credential = credential,
                paidAt = if (data.isNull("paid_at")) null
                else data.optLong("paid_at", 0L).takeIf { it > 0L },
            )
        }
    }

    private const val PREFIX = "v1"

    /** 兑换码去掉分隔符后的长度：4 组 × 4 位 */
    private const val REDEEM_CODE_LENGTH = 16

    /**
     * 兑换码允许的字符集，与服务端 `RedeemCodeService.ALPHABET` 保持一致。
     *
     * 去掉了 0/O/o、1/I/l/L —— 手抄时必然出错的字形。两边一旦漂移，
     * 合法的新码会被客户端这里判成「格式不对」，所以改任何一个都必须同步另一个。
     */
    private const val REDEEM_CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"

    /** 凭证里每段 base64url 的最小长度：真正的 payload / 签名都远长于此，这里只挡「粘了一半」 */
    private const val MIN_PART_LENGTH = 16

    /** 上限给到 4 KB：正常凭证 < 1 KB，留足余量但挡住误粘的大段文本 */
    private const val MAX_LENGTH = 4096
}
