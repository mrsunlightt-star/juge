package com.juge.lklpay.service

import com.alipay.api.AlipayClient
import com.alipay.api.DefaultAlipayClient
import com.alipay.api.domain.AlipayTradeWapPayModel
import com.alipay.api.internal.util.AlipaySignature
import com.alipay.api.domain.AlipayTradeQueryModel
import com.alipay.api.request.AlipayTradeQueryRequest
import com.alipay.api.request.AlipayTradeWapPayRequest
import com.juge.lklpay.config.AlipayProperties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * 手机网站支付（`alipay.trade.wap.pay`）。
 *
 * ## 为什么需要它
 *
 * App 支付（[AlipayPayService]）在支付宝侧要求「**App 已上架**」作为补全材料，
 * 而上架又要求软著证书 —— 软著审查期 60 日，整条链路在国内会卡死两个月。
 *
 * 手机网站支付的材料清单里没有「App 上架」，也没有「软著」：它只认
 * 营业执照、ICP 备案号与一个能访问的 H5 站点（见支付宝商家平台「手机网站支付」
 * 申请条件页）。所以它是这段时间里唯一能合规收到钱的通道。
 *
 * ## 与 App 支付的关系
 *
 * 同一套密钥、同一个 APPID、同一个 notify_url，ProductCode 是唯一的实质差别：
 *
 * | | App 支付 | 手机网站支付 |
 * |---|---|---|
 * | 接口 | `alipay.trade.app.pay` | `alipay.trade.wap.pay` |
 * | product_code | `QUICK_MSECURITY_PAY` | `QUICK_WAP_WAY` |
 * | 调用 | `sdkExecute` → orderStr（交给 SDK） | `pageExecute` → 整段 HTML 表单（浏览器自动提交） |
 * | 收银台 | App 内的支付宝 SDK | 浏览器跳到支付宝 H5 收银台 |
 *
 * 两条路可以并存：软著下来、App 上架后 App 支付恢复，网页这条路留着当备用通道
 * （用户从微信里点进来、或者朋友代付时用得上）。
 *
 * ## 关键约束（与 App 支付一致，不能因为换了通道就放松）
 *
 * - **金额只从服务端商品目录取**，绝不接受前端传值
 * - 付款结论**必须以异步通知或主动查单为准**，`return_url` 只是页面跳转，
 *   用户可以手动改 URL、可以不回来，它不是凭据
 * - 订单号一律服务端生成
 */
@Service
class AlipayWapPayService(private val props: AlipayProperties) {

    private val log = LoggerFactory.getLogger(AlipayWapPayService::class.java)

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

    /**
     * 下单并取得收银台 HTML。
     *
     * @param amountFen 金额（分），取自服务端商品目录
     * @param subject   订单标题
     * @param returnUrlFor **根据订单号生成回跳地址**的回调。
     *
     *   为什么是回调而不是直接传 URL：支付宝的 `return_url` 在 `pageExecute` 时就被
     *   签进表单，事后无法更改。而结果页需要的令牌是 outTradeNo 的外键 ——
     *   没有订单号就签不出令牌。所以调用方必须在拿到订单号之后才拼 URL，
     *   这个顺序只能由本类主动把订单号交出去。
     *
     *   回跳地址**只作展示**，付款结论另走通知/查单。
     * @param quitUrl   用户在收银台点「放弃支付」时的回跳地址
     * @return orderNo + 可直接写进页面的自动提交表单 HTML + 本单的回跳地址
     */
    fun createWapOrder(
        amountFen: Long,
        subject: String,
        returnUrlFor: (orderNo: String) -> String,
        quitUrl: String,
    ): WapOrder {
        require(amountFen in 1..MAX_AMOUNT_FEN) {
            "订单金额必须在 0.01 ~ 100000000.00 元之间（当前 $amountFen 分）"
        }
        require(quitUrl.startsWith("https://")) { "quit_url 必须是 https 地址" }

        val orderNo = genOutTradeNo()
        val returnUrl = returnUrlFor(orderNo)
        require(returnUrl.startsWith("https://")) { "return_url 必须是 https 地址" }

        val model = AlipayTradeWapPayModel().apply {
            this.outTradeNo = orderNo
            this.totalAmount = fenToYuan(amountFen)
            this.subject = sanitizeSubject(subject)
            // 手机网站支付的固定销售产品码，与 App 支付的 QUICK_MSECURITY_PAY 不同
            this.productCode = PRODUCT_CODE
            this.timeExpire = LocalDateTime.now(ALIPAY_ZONE).plusMinutes(props.orderExpireMinutes).format(DT)
            this.quitUrl = quitUrl
        }

        val request = AlipayTradeWapPayRequest().apply {
            bizModel = model
            notifyUrl = props.notifyUrl
            // 回跳只带一次性 token（由调用方拼好），绝不带订单号 —— 见 WebPayToken 注释
            this.returnUrl = returnUrl
        }

        val response = client.pageExecute(request)
        val formHtml = response.body
        if (formHtml.isNullOrBlank()) {
            log.error(
                "支付宝手机网站支付下单失败 code={} subCode={} msg={} subMsg={}",
                response.code, response.subCode, response.msg, response.subMsg,
            )
            throw IllegalStateException(
                "手机网站支付下单失败：${response.subMsg ?: response.msg ?: "未返回表单"}"
            )
        }

        log.info("手机网站支付下单成功 outTradeNo={} amountFen={} subject={}", orderNo, amountFen, model.subject)
        return WapOrder(orderNo = orderNo, formHtml = formHtml)
    }

    /**
     * 主动查单（结果页在本地订单仍是 CREATED 时用来自我纠正）。
     *
     * 与 App 内支付的 [AlipayPayService.queryOrder] 是同一个网关接口
     * （`alipay.trade.query`），这里独立实现是为了让网页通道不依赖 App 通道的类 ——
     * 两条通道将来各自演进时不会互相牵扯。字段口径保持一致。
     */
    fun queryOrder(outTradeNo: String): Map<String, Any?> {
        val request = AlipayTradeQueryRequest().apply {
            bizModel = AlipayTradeQueryModel().apply { this.outTradeNo = outTradeNo }
        }
        val response = client.execute(request)
        log.info(
            "网页通道查单 outTradeNo={} code={} subCode={} tradeStatus={}",
            outTradeNo, response.code, response.subCode, response.tradeStatus,
        )
        return mapOf(
            "out_trade_no" to response.outTradeNo,
            "trade_no" to response.tradeNo,
            "trade_status" to response.tradeStatus,
            "total_amount" to response.totalAmount,
            "buyer_pay_amount" to response.buyerPayAmount,
            "buyer_user_id" to response.buyerUserId,
            // 支付宝 2026-11 起不下发 buyer_user_id，只有 open_id
            "buyer_open_id" to response.buyerOpenId,
            "buyer_logon_id" to response.buyerLogonId,
            "code" to response.code,
            "sub_code" to response.subCode,
            "sub_msg" to response.subMsg,
        )
    }

    /**
     * 校验 `return_url` 上带回的签名。
     *
     * 支付宝回跳时会带 `sign` / `sign_type`。验签通过只证明「这个 URL 确实是支付宝生成的」，
     * **不证明已付款** —— 未付款/关闭的交易也会回跳。付款结论仍以通知/查单为准。
     * 这里做验签的价值在于：可以据此拒绝「随手拼一个 token 试探」的请求，
     * 让结果页在没有合法回跳时走「请查交易记录联系客服」而不是猜。
     */
    fun verifyReturn(rawParams: Map<String, String>): Boolean {
        if (rawParams["sign"].isNullOrBlank()) return false
        return try {
            AlipaySignature.rsaCheckV1(
                LinkedHashMap(rawParams),
                alipayPublicKey,
                props.charset,
                props.signType,
            )
        } catch (e: Exception) {
            log.error("支付宝回跳验签异常", e)
            false
        }
    }

    /**
     * 异步通知验签（`/api/alipay/notify`）。
     *
     * 2026-11-27 从这里的前身 `AlipayPayService` 搬过来：App 支付下线后，异步通知
     * 唯一服务的通道就是网页收银台，两条通道原本也共用同一个 notify_url 与同一套密钥。
     * 留在两个类里各写一份，等于给「验签」这种安全边界留两条会漂移的实现。
     *
     * 先验签、再信任参数——未验签的参数可被任意伪造，绝不能用于变更订单状态。
     * 验签通过后还要校验 app_id：防止「签名有效但不属于本应用」的通知被重放。
     *
     * @param rawParams 支付宝 POST 过来的原始表单参数（含 sign / sign_type）
     */
    fun verifyNotify(rawParams: Map<String, String>): Boolean {
        // SDK 的 rsaCheckV1 会 remove 掉 sign / sign_type，必须传入可变 Map
        val params = LinkedHashMap(rawParams)
        val verified = try {
            AlipaySignature.rsaCheckV1(params, alipayPublicKey, props.charset, props.signType)
        } catch (e: Exception) {
            log.error("支付宝通知验签异常", e)
            false
        }
        if (!verified) return false

        val notifyAppId = rawParams["app_id"]
        if (notifyAppId != props.appId) {
            log.warn("支付宝通知 app_id 不匹配：收到 {}，期望 {}", notifyAppId, props.appId)
            return false
        }
        return true
    }

    private fun fenToYuan(amountFen: Long): String =
        BigDecimal(amountFen).movePointLeft(2).setScale(2).toPlainString()

    /** 官方约束：标题 ≤256 字符，且不可含 / = & 等特殊字符 */
    private fun sanitizeSubject(subject: String): String {
        val cleaned = subject.replace(Regex("[/=&]"), "-").trim().take(256)
        return cleaned.ifBlank { DEFAULT_SUBJECT }
    }

    private fun genOutTradeNo(): String {
        val ts = LocalDateTime.now(ALIPAY_ZONE).format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
        return (ts + UUID.randomUUID().toString().replace("-", "").take(12)).uppercase()
    }

    /** 下单结果。[formHtml] 是支付宝返回的自动提交表单，直接写进页面即可。 */
    data class WapOrder(
        val orderNo: String,
        val formHtml: String,
    )

    companion object {
        /** 手机网站支付的销售产品码 */
        private const val PRODUCT_CODE = "QUICK_WAP_WAY"
        private const val DEFAULT_SUBJECT = "句阁订单"
        private const val MAX_AMOUNT_FEN = 10_000_000_000L
        private val DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        /** 与 App 支付同理：支付宝时间字段一律北京时间，与 JVM 时区无关 */
        private val ALIPAY_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    }
}
