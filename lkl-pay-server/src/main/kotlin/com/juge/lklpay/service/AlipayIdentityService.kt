package com.juge.lklpay.service

import com.alipay.api.AlipayClient
import com.alipay.api.DefaultAlipayClient
import com.alipay.api.internal.util.AlipaySignature
import com.alipay.api.request.AlipaySystemOauthTokenRequest
import com.juge.lklpay.config.AlipayProperties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.net.URLEncoder
import java.util.UUID

/**
 * 支付宝身份核验：把「一次授权」翻译成「一个支付宝用户号」。
 *
 * 存在的意义：PRO 权益不绑账号，绑的是**付款人的支付宝用户号**。
 * 用户换设备后，只要能证明「我就是当初付款的那个支付宝账号」，
 * 就能凭 [com.juge.lklpay.domain.PayOrder.buyerUserId] 反查出订单、恢复权益。
 *
 * 两步：
 *   1. [buildAuthInfo] 产出给 App SDK 的签名串（`alipay.open.auth.sdk.code.get`）
 *   2. [exchangeUserId] 拿 App 回传的 auth_code 换 user_id（`alipay.system.oauth.token`）
 *
 * 签名必须在这里做——应用私钥只在服务端，App 端永远不接触。
 */
@Service
class AlipayIdentityService(private val props: AlipayProperties) {

    private val log = LoggerFactory.getLogger(AlipayIdentityService::class.java)

    /** 已签发但尚未兑换的 target_id → 签发时间（毫秒）。见 consumeTargetId */
    private val issuedTargetIds = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val appPrivateKey: String by lazy { AlipayKeyLoader.load(props.privateKeyPath) }
    private val alipayPublicKey: String by lazy { AlipayKeyLoader.load(props.alipayPublicKeyPath) }

    private val client: AlipayClient by lazy {
        DefaultAlipayClient(
            props.gatewayUrl,
            props.appId,
            appPrivateKey,
            props.format,
            props.charset,
            alipayPublicKey,
            props.signType,
        )
    }

    companion object {
        /** target_id 有效期：用户从点「找回」到支付宝授权返回，正常几十秒，10 分钟足够 */
        private const val TARGET_ID_TTL_MS = 10 * 60 * 1000L

        /** 待兑换 target_id 的上界，防止被刷时内存无限增长 */
        private const val MAX_PENDING_TARGET_IDS = 10_000
    }

    /** 找回功能是否具备运行条件（缺 PID 时不放行，避免给 App 一个必然失败的授权串） */
    fun isConfigured(): Boolean = props.appId.isNotBlank() && props.pid.isNotBlank()

    /**
     * 生成 App 内授权所需的 authInfo。
     *
     * 参数集合固定（支付宝「获取会员信息」授权码模式的约定），
     * `target_id` 每次随机，避免同一串被重放。
     *
     * 签名规则沿用官方 demo：按 key 升序拼 `k=v&k=v`，排除 `sign` 参与签名，
     * 签完再把 sign 追加回去并对所有值做 URL 编码。
     */
    fun buildAuthInfo(): AuthInfoTicket {
        check(isConfigured()) { "找回功能未配置：请在 application.yml 填好 alipay.pid" }

        val targetId = UUID.randomUUID().toString().replace("-", "").take(16)
        val params = sortedMapOf(
            "apiname" to "com.alipay.account.auth",
            "app_id" to props.appId,
            "app_name" to "mc",
            "auth_type" to "AUTHACCOUNT",
            "biz_type" to "openservice",
            "methodname" to "alipay.open.auth.sdk.code.get",
            "pid" to props.pid,
            "product_id" to "APP_FAST_LOGIN",
            "scope" to "kuaijie",
            "sign_type" to props.signType,
            "target_id" to targetId,
        )

        val signContent = params.entries.joinToString("&") { "${it.key}=${it.value}" }
        val sign = AlipaySignature.rsaSign(signContent, appPrivateKey, props.charset, props.signType)
        params["sign"] = sign

        val authInfo = params.entries.joinToString("&") { (key, value) ->
            "$key=${URLEncoder.encode(value, "UTF-8")}"
        }

        // 记下本次签发的 target_id：/recover 必须带上它才受理。
        // 早先 target_id 每次随机生成却**从不保存、也从不校验**，等于没有作用——
        // 任何人都能无限次调用 /auth-info 拿到合法签名的授权串，批量搭建
        // 「句阁 PRO 找回」钓鱼页，诱导用户授权后把 auth_code 交回我们的 /recover
        // 换取该用户的凭证。存下来之后，只有「我们真的发起过的那一次」能兑换。
        issuedTargetIds[targetId] = System.currentTimeMillis()
        pruneIssuedTargets()

        return AuthInfoTicket(authInfo = authInfo, targetId = targetId)
    }

    /**
     * 校验并消费一个 target_id。
     *
     * 一次性语义：校验通过即移除，重放第二次会失败。
     * 这样即使 target_id 被截获，也只能用一次。
     */
    fun consumeTargetId(targetId: String?): Boolean {
        if (targetId.isNullOrBlank()) return false
        val issuedAt = issuedTargetIds.remove(targetId) ?: return false
        // 超时的也拒绝（prune 可能还没轮到它）
        return System.currentTimeMillis() - issuedAt <= TARGET_ID_TTL_MS
    }

    private fun pruneIssuedTargets() {
        val cutoff = System.currentTimeMillis() - TARGET_ID_TTL_MS
        issuedTargetIds.entries.removeIf { it.value < cutoff }
        // 第二道保险：即使 TTL 内有巨量签发（被刷），也不让 Map 无限增长
        if (issuedTargetIds.size > MAX_PENDING_TARGET_IDS) {
            val sorted = issuedTargetIds.entries.sortedBy { it.value }
            sorted.take(issuedTargetIds.size - MAX_PENDING_TARGET_IDS).forEach {
                issuedTargetIds.remove(it.key)
            }
        }
    }

    /** /auth-info 的产物：给 App 的授权串 + 本次的 target_id */
    data class AuthInfoTicket(val authInfo: String, val targetId: String)

    /**
     * auth_code → 支付宝用户号。
     *
     * 失败返回 null 而不是抛异常：找回是可选能力，调用方只需区分
     * 「查证失败」与「查证成功但没有订单」两种情况。
     */
    fun exchangeUserId(authCode: String): String? = exchangeIdentity(authCode)?.userId

    /**
     * 一次授权能拿到的两种标识。
     *
     * 为什么要两个都要：支付宝自 2026-11 起在交易类接口里**不再下发 user_id**，
     * 只给 open_id（同一个 app_id 下恒定）。而找回是按「下单时存下的买家标识」
     * 反查订单的 —— 下单时只有 open_id，找回时也必须拿 open_id 去比，
     * 否则两边永远对不上，找回对**所有新订单**都是失效的
     * （2026-11-26 真实首单实测：订单里 buyer_user_id 为 null，找回必然查不到）。
     *
     * 老订单（2026-11 之前）存的是 user_id，所以两个标识都要返回、都要查。
     */
    data class Identity(val userId: String?, val openId: String?)

    /**
     * auth_code → 支付宝标识（user_id 与 open_id 尽力而为）。
     *
     * 失败返回 null 而不是抛异常：找回是可选能力，调用方只需区分
     * 「查证失败」与「查证成功但没有订单」两种情况。
     */
    fun exchangeIdentity(authCode: String): Identity? {
        val request = AlipaySystemOauthTokenRequest().apply {
            grantType = "authorization_code"
            code = authCode
        }
        return try {
            val response = client.execute(request)
            val userId = response.userId?.takeIf { it.isNotBlank() }
            // 字段名以 SDK 为准：AlipaySystemOauthTokenResponse.getOpenId()
            val openId = runCatching { response.openId }.getOrNull()?.takeIf { it.isNotBlank() }
            if (!response.isSuccess || (userId == null && openId == null)) {
                log.warn(
                    "支付宝授权换标识失败 code={} subCode={} msg={}",
                    response.code, response.subCode, response.subMsg ?: response.msg,
                )
                null
            } else {
                Identity(userId = userId, openId = openId)
            }
        } catch (e: Exception) {
            // 不记录 authCode 本身：它是可换取用户身份的一次性凭据
            log.error("支付宝授权换标识异常", e)
            null
        }
    }
}
