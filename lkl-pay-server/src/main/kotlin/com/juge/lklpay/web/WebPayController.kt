package com.juge.lklpay.web

import com.juge.lklpay.config.AlipayConfigStatus
import com.juge.lklpay.config.PayProperties
import com.juge.lklpay.config.WebPayProperties
import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.service.AlipayWapPayService
import com.juge.lklpay.service.ClientIpResolver
import com.juge.lklpay.service.EntitlementIssuanceService
import com.juge.lklpay.service.PayApiThrottle
import com.juge.lklpay.service.PayOrderService
import com.juge.lklpay.service.RedeemCodeService
import com.juge.lklpay.service.Sensitive
import com.juge.lklpay.service.WebPayTokenService
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 网页收银台（手机网站支付）接口。
 *
 * ```
 * POST /api/webpay/create  { productId }  → { formHtml }   浏览器提交这段表单即进收银台
 * POST /api/webpay/result  { token }      → { status, credential? }
 * ```
 *
 * ## 与 `/api/alipay/` 前缀的分工
 *
 * `/api/alipay/` 下那几个接口服务的是 **App 内**支付（`PayTask.payV2` 拉收银台）；
 * 本控制器服务的是**网页**支付（浏览器跳转到支付宝 H5 收银台）。
 * 两者共用同一个商户号、同一个 `notify_url`、同一套验签与订单表，
 * 差别只在「怎么把用户送到收银台」这一步。
 *
 * ## 为什么结果页要单独一个接口
 *
 * 支付宝 `return_url` 回跳只证明「这个 URL 是支付宝生成的」，**不证明已付款**：
 * 用户点「放弃支付」也会回跳，未付款的交易也会回跳。所以结果页不能凭 URL 上的参数
 * 展示凭证，必须回服务端问一次——而这次询问本身要有鉴权，用的是 [WebPayTokenService]
 * 签发的一次性 token，不是订单号（订单号能直接换凭证，不能放 URL 里，见 WebPayToken 注释）。
 *
 * 结果接口返回的结论来自两处：本地订单表（由异步通知或主动查单落库）+ 必要时主动查单。
 * 与 App 内支付的判据完全一致。
 */
@RestController
@RequestMapping("/api/webpay")
class WebPayController(
    private val webPayProperties: WebPayProperties,
    private val payProperties: PayProperties,
    private val configStatus: AlipayConfigStatus,
    private val wapPayService: AlipayWapPayService,
    private val payOrderService: PayOrderService,
    private val tokenService: WebPayTokenService,
    private val issuanceService: EntitlementIssuanceService,
    private val redeemCodeService: RedeemCodeService,
    private val payApiThrottle: PayApiThrottle,
    private val clientIpResolver: ClientIpResolver,
) {

    private val log = LoggerFactory.getLogger(WebPayController::class.java)

    /**
     * @param fromApp 是否从 App 内跳到网页付款。**只影响回跳目标**，不参与金额与权限判断：
     *   为 true 时 return_url 会带上 `fromApp=1`，结果页据此自动唤起 App 激活，
     *   用户全程不需要看到激活码；为 false（或未传）时结果页展示激活码供手抄。
     *   伪造它有收益吗？没有 —— 最多让结果页显示一个「打开句阁」的按钮。
     */
    data class CreateRequest(
        val productId: String = "",
        val fromApp: Boolean = false,
    )

    /**
     * 下单：返回支付宝收银台 HTML。
     *
     * **只接收商品 ID，不接收金额**——理由与 App 内支付一致：允许客户端传金额，
     * 任何人都能以 1 分钱下单并取得一笔真实「已支付」的订单。
     */
    @PostMapping("/create")
    fun create(@RequestBody req: CreateRequest, request: HttpServletRequest): ResponseEntity<*> {
        if (!webPayProperties.enabled) {
            // 未签约时 alipay.trade.wap.pay 会返回「未签约」，那句报错用户看不懂。
            // 这里如实说明状态，让前端能显示准确提示。
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                mapOf(
                    "success" to false,
                    "code" to "CHANNEL_DISABLED",
                    // 文案要说「用户现在能做什么」，而不是提一条走不通的路。
                    // 原先写的是「请使用 App 内支付宝支付」—— 但 App 内支付正是被
                    // 商户资质卡住的那条，等于把用户从一堵墙引到另一堵墙。
                    "message" to "在线支付通道正在开通中，请稍后再试，或发送邮件到 787415091@qq.com 联系购买",
                ),
            )
        }
        if (!configStatus.keyReady) return unavailable("下单")

        if (!payApiThrottle.tryConsume("web-create", clientIpResolver.resolve(request), PayApiThrottle.CREATE_LIMIT_PER_MINUTE)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(mapOf("success" to false, "code" to "RATE_LIMITED", "message" to "操作过于频繁，请稍后再试"))
        }

        val product = payProperties.products[req.productId]
            ?: return ResponseEntity.badRequest()
                .body(mapOf("success" to false, "message" to "未知商品：${safe(req.productId)}"))

        return try {
            val base = webPayProperties.siteBaseUrl.trimEnd('/')

            // 回跳地址必须带上一次性令牌，而令牌是订单号的外键 —— 所以由本方法
            // 在拿到订单号之后回调拼装。支付宝的 return_url 一旦 pageExecute 就签死不可改，
            // 顺序只能这样安排。
            val wapOrder = wapPayService.createWapOrder(
                amountFen = product.amountFen,
                subject = product.subject,
                returnUrlFor = { orderNo ->
                    val token = tokenService.issue(orderNo)
                    // fromApp 必须透传到结果页：App 内进来的用户不该被要求手抄激活码。
                    // 用 1/0 而不是 true/false，短一点（return_url 有长度限制）。
                    val appFlag = if (req.fromApp) "&fromApp=1" else ""
                    "$base${webPayProperties.returnPath}?token=$token$appFlag"
                },
                quitUrl = "$base${webPayProperties.quitPath}",
            )

            payOrderService.recordCreated(
                outTradeNo = wapOrder.orderNo,
                productId = req.productId,
                subject = product.subject,
                amountFen = product.amountFen,
            )

            ResponseEntity.ok(
                mapOf(
                    "success" to true,
                    "data" to mapOf(
                        "out_trade_no" to wapOrder.orderNo,
                        // 自动提交表单：前端用 DOMParser 取 form 节点后 submit，
                        // 而不是 document.write —— 避免把响应里的任意脚本当页面内容执行。
                        "form_html" to wapOrder.formHtml,
                    ),
                ),
            )
        } catch (e: IllegalArgumentException) {
            log.warn("网页下单参数非法：{}", e.message)
            ResponseEntity.badRequest().body(mapOf("success" to false, "message" to e.message))
        } catch (e: Exception) {
            log.error("网页下单异常", e)
            ResponseEntity.internalServerError()
                .body(mapOf("success" to false, "message" to "服务暂时不可用，请稍后重试"))
        }
    }

    data class ResultRequest(val token: String = "")

    /**
     * 结果页查询：用一次性 token 换「这笔订单现在是什么状态」。
     *
     * 返回的 `status` 只有三种取值，前端据此切页面：
     *   - `PAID`    已支付，附带 `credential`
     *   - `PENDING` 支付宝侧尚未确认，前端应自动重试若干次
     *   - `CLOSED`  已关闭 / 未支付
     *
     * token 在**首次**调用时被消费。这意味着前端那次自动重试会拿不到 token——
     * 所以重试必须复用同一个 token，且服务端对「已消费但订单已支付」的重复询问
     * 要放行（见下方 `alreadyConsumed` 分支）。这是「一次性」与「可重试」的调和点：
     * 一次性防的是**换出新凭证**，不是防同一浏览器多次查询自己的订单状态。
     */
    @PostMapping("/result")
    fun result(@RequestBody req: ResultRequest, request: HttpServletRequest): ResponseEntity<*> {
        if (!configStatus.keyReady) return unavailable("查询结果")

        if (!payApiThrottle.tryConsume("web-result", clientIpResolver.resolve(request), PayApiThrottle.QUERY_LIMIT_PER_MINUTE)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(mapOf("success" to false, "code" to "RATE_LIMITED", "message" to "操作过于频繁，请稍后再试"))
        }

        if (req.token.isBlank()) {
            return ResponseEntity.badRequest()
                .body(mapOf("success" to false, "code" to "TOKEN_REQUIRED", "message" to "缺少订单凭据，请从购买流程进入"))
        }

        // 令牌的可用性规则全部收在 peekOrderNo 里（首次查看 + 10 分钟重试宽限），
        // 这里不做二次判断 —— 两处判据必然会漂移。
        val outTradeNo = tokenService.peekOrderNo(req.token)

        if (outTradeNo == null) {
            return ResponseEntity.status(HttpStatus.GONE).body(
                mapOf(
                    "success" to false,
                    "code" to "TOKEN_INVALID",
                    "message" to "订单凭据已失效，请联系客服核对（附支付宝交易记录）",
                ),
            )
        }

        return try {
            val order = payOrderService.find(outTradeNo)
                ?: return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(mapOf("success" to false, "code" to "ORDER_MISSING", "message" to "订单不存在"))

            // 本地还是 CREATED 时主动向支付宝问一次：异步通知可能延迟甚至丢失，
            // 而结果页是用户唯一会盯着看的界面，让它多一次「自我纠正」的机会。
            // 判据与 App 内支付一致：以查单结论为准，并顺带补齐本地订单状态。
            val effective = if (order.status == PayOrder.STATUS_CREATED) {
                reconcileFromGateway(outTradeNo) ?: order
            } else {
                order
            }

            val paid = effective.status == PayOrder.STATUS_PAID
            val credential = if (paid) issuanceService.issueForOrder(outTradeNo) else null

            // 已支付时顺带签发兑换码：用户手抄这串码回 App 激活。
            // 与 credential 同时给出，两种激活方式（复制长凭证 / 手抄短码）都能用 ——
            // 短码的存在理由是「用户要在另一台设备上输入」，长凭证贴起来太痛苦。
            val redeemCode = if (paid) {
                runCatching { redeemCodeService.issueFor(outTradeNo) }
                    .onFailure { log.error("兑换码签发失败 outTradeNo={}", safe(outTradeNo), it) }
                    .getOrNull()
            } else {
                null
            }

            ResponseEntity.ok(
                mapOf(
                    "success" to true,
                    "data" to mapOf(
                        "status" to effective.status,
                        "statusText" to WebPayTokenService.statusText(effective.status),
                        "outTradeNo" to outTradeNo,
                        "amountYuan" to fenToYuan(effective.amountFen),
                        "credential" to credential,
                        "redeemCode" to redeemCode,
                    ),
                ),
            )
        } catch (e: Exception) {
            log.error("结果页查询异常 outTradeNo={}", safe(outTradeNo), e)
            ResponseEntity.internalServerError()
                .body(mapOf("success" to false, "message" to "服务暂时不可用，请稍后重试"))
        }
    }

    data class RedeemRequest(val code: String = "")

    /**
     * App 内兑换：用户把网页付款后拿到的码提交上来，换一份权益凭证。
     *
     * ## 为什么不直接返回订单号让客户端自己激活
     *
     * 激活的唯一依据是**服务端签名的凭证**（客户端内置公钥验签）。
     * 让客户端凭「码有效」自己写本地激活状态，就等于把判断放到攻击者进程里 ——
     * 改 prefs 即可永久激活。所以这条路必须由服务端签发、客户端验签。
     *
     * ## 限流
     *
     * 与 auth-info 同档（10 次/分钟/IP）：兑换是纯 CPU 活（一次 RSA 签名），
     * 且是「猜码」的入口，成本必须比正常用户的使用频率高一档。
     */
    @PostMapping("/redeem")
    fun redeem(@RequestBody req: RedeemRequest, request: HttpServletRequest): ResponseEntity<*> {
        if (!configStatus.keyReady) return unavailable("兑换")

        if (!payApiThrottle.tryConsume("web-redeem", clientIpResolver.resolve(request), PayApiThrottle.RECOVER_LIMIT_PER_MINUTE)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(mapOf("success" to false, "code" to "RATE_LIMITED", "message" to "操作过于频繁，请稍后再试"))
        }

        val outTradeNo = redeemCodeService.redeem(req.code)
            ?: return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                mapOf(
                    "success" to false,
                    "code" to "CODE_INVALID",
                    // 三种情况（不存在 / 已用 / 过期）对外同一句：区分开是给枚举者的信号
                    "message" to "凭证无效、已被使用或已过期，请核对后重试",
                ),
            )

        val order = payOrderService.find(outTradeNo)
        val credential = issuanceService.issueForOrder(outTradeNo)
            ?: return ResponseEntity.status(HttpStatus.CONFLICT).body(
                mapOf(
                    "success" to false,
                    "code" to "ISSUE_FAILED",
                    "message" to "凭证签发暂时不可用，请稍后重试或联系客服",
                ),
            )

        log.info(
            "兑换成功 outTradeNo={} buyerHash={}",
            safe(outTradeNo),
            Sensitive.buyerHash(order?.buyerUserId),
        )

        return ResponseEntity.ok(
            mapOf(
                "success" to true,
                "data" to mapOf(
                    "credential" to credential,
                    "paid_at" to order?.paidAt,
                ),
            ),
        )
    }

    /**
     * 主动查单并落库，返回更新后的订单；查单失败返回 null（调用方沿用本地状态）。
     *
     * 不把异常抛给用户：结果页在支付宝网关抖动时应当显示「确认中」而不是「出错」，
     * 前端本来就会重试。
     */
    private fun reconcileFromGateway(outTradeNo: String): PayOrder? = runCatching {
        val result = wapPayService.queryOrder(outTradeNo)
        val tradeStatus = result["trade_status"]
        if (tradeStatus == "TRADE_SUCCESS" || tradeStatus == "TRADE_FINISHED") {
            payOrderService.markPaid(
                outTradeNo = outTradeNo,
                tradeNo = result["trade_no"] as String?,
                buyerUserId = result["buyer_user_id"] as String?,
                // 支付宝已停发 buyer_user_id，open_id 才是当前能支撑找回的标识
                buyerOpenId = result["buyer_open_id"] as String?,
                buyerLogonId = result["buyer_logon_id"] as String?,
                paidAmountYuan = result["total_amount"] as String?,
            )
        } else if (tradeStatus == "TRADE_CLOSED") {
            payOrderService.markClosed(outTradeNo)
        }
        payOrderService.find(outTradeNo)
    }.onFailure {
        log.warn("结果页主动查单失败，沿用本地状态 outTradeNo={}", safe(outTradeNo), it)
    }.getOrNull()

    private fun fenToYuan(amountFen: Long): String =
        java.math.BigDecimal(amountFen).movePointLeft(2).setScale(2).toPlainString()

    private fun unavailable(action: String): ResponseEntity<*> {
        log.error("{}被拒绝：支付宝密钥未就绪，请检查启动日志中的配置自检结论", action)
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(mapOf("success" to false, "code" to "CONFIG_UNAVAILABLE", "message" to "服务暂时不可用，请稍后重试"))
    }

    private fun safe(value: Any?): String = Sensitive.safeLog(value)
}
