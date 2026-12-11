package com.juge.lklpay.web

import com.juge.lklpay.config.AlipayConfigStatus
import com.juge.lklpay.config.PayProperties
import com.juge.lklpay.config.WebPayProperties
import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.service.AlipayWapPayService
import com.juge.lklpay.service.ClientIpResolver
import com.juge.lklpay.service.DeviceBindingService
import com.juge.lklpay.service.EntitlementIssuanceService
import com.juge.lklpay.service.EntitlementSigner
import com.juge.lklpay.service.OrderFulfillmentService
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
    /** 发货（兑换码签发）。付款确认时发，不再等用户打开结果页 */
    private val orderFulfillmentService: OrderFulfillmentService,
    /** 单一设备授权：结果页与兑换码只能「首次占位」，只有找回能换机 */
    private val deviceBindingService: DeviceBindingService,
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
        /**
         * App 跳转购买页时带来的本机设备标识哈希（`?dk=`）。
         *
         * 纯网页流程为空，结果页只展示兑换码；App 内流程带上它，
         * 结果页的 `/result` 请求即使没有 body.deviceKey，也能回落到这里，
         * 从而签出绑定该设备的完整凭证。它不是密钥，只是随机数的 SHA-256。
         */
        val deviceKey: String = "",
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
                // 只存设备标识哈希，不存任何硬件标识；纯网页流程为 null。
                // 长度兜底：列只有 128，畸形输入不该让整笔下单失败。
                checkoutDeviceKeyHash = req.deviceKey.trim()
                    .takeIf { it.isNotEmpty() && it.length <= 128 },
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

    /**
     * @param token 结果页的一次性令牌
     * @param deviceKey 本机设备标识（设备公钥的 SHA-256）。**纯网页流程不带它**，
     *   只展示兑换码；App 内流程（fromApp=1）带上它，服务端据此签发绑定到本机的凭证。
     */
    data class ResultRequest(
        val token: String = "",
        val deviceKey: String = "",
    )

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
            // 410 不再是死路（2026-11-28）：兑换码在付款确认时就已经签发了，
            // 用户只要回 App 输入它即可，不需要这枚 token。结果页的 410 卡片会
            // 同时给出「兑换码在 App 里输入」和「用支付宝找回」两条自助路径。
            //
            // 这里刻意**不**透露太多：token 可能只是过期，也可能是别人在试。
            // 「请联系客服」保留为兜底，但不再是唯一出口。
            return ResponseEntity.status(HttpStatus.GONE).body(
                mapOf(
                    "success" to false,
                    "code" to "TOKEN_INVALID",
                    "message" to "订单凭据已失效。若已付款，请回 App 用「支付宝找回」恢复，或联系客服核对（附支付宝交易记录）",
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

            // ## 凭证：只有「这台设备」能拿到（2026-11-28）
            //
            // 结果页在浏览器里，本来没有设备标识 —— 但 App 内购买会带 fromApp=1，
            // 由 App 通过 /api/webpay/result 携 deviceKey 来换凭证；纯网页流程
            // 不签凭证，只展示兑换码（用户手抄回 App，在 App 里完成设备绑定）。
            //
            // 这样「一台设备」不会被网页这条路径绕过：浏览器拿不到凭证字符串，
            // 也就不存在「把凭证复制到第二台设备」这条路。
            //
            // 2026-12-11 起：App 内下单会把设备标识哈希存在订单上（`?dk=`）。
            // 结果页的浏览器请求没有 body.deviceKey，但可以回落到订单记录——
            // 于是结果页能展示一份绑定手机的完整凭证，供自动回跳失败时复制粘贴。
            // 凭证仍然绑设备；在别人的浏览器里打开 token 也拿不到可用的授权。
            val deviceKey = req.deviceKey.trim().ifEmpty {
                effective.checkoutDeviceKeyHash.orEmpty()
            }
            // deviceConflict 只能表示「这份授权已被别的设备占用」。
            // 不能简单用「credential == null」反推：凭证私钥不可用、订单不满足签发条件
            // 时同样签不出凭证，把它们都报成“已在另一台设备激活”会把客服引向错误方向。
            var deviceOccupied = false
            val credential = if (paid && deviceKey.isNotEmpty()) {
                when (val bind = deviceBindingService.claim(outTradeNo, deviceKey)) {
                    is DeviceBindingService.BindResult.Allowed ->
                        issuanceService.issueForOrder(outTradeNo, bind.deviceKeyHash)

                    is DeviceBindingService.BindResult.OccupiedByOther -> {
                        deviceOccupied = true
                        // 不签，但要给出可执行的下一步（App 里找回=换机）
                        log.warn(
                            "结果页拒绝签发凭证：设备不是本单绑定设备 outTradeNo={} 结果={}",
                            safe(outTradeNo), bind::class.simpleName,
                        )
                        null
                    }

                    DeviceBindingService.BindResult.DeviceKeyMissing -> null
                }
            } else {
                null
            }

            // 兑换码：付款确认时（notify / 查单 / 此处兜底）已经签发过，
            // 这里只读不写。万一早期订单没有（政策上线前付的款），兜底发一次 ——
            // 幂等，且这是「用户已经站在结果页上」的最后一道保险。
            val redeemCode = if (paid) orderFulfillmentService.fulfill(outTradeNo) else null

            // 设备冲突时要告诉前端「去找回」，而不是让用户以为凭证丢了。
            // 只有真正的“已被别的设备占用”才置 true；签发失败会走 credential 为空
            // 的通用提示，不会误导成换机问题。
            val deviceConflict = paid && deviceOccupied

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
                        "deviceConflict" to deviceConflict,
                    ),
                ),
            )
        } catch (e: Exception) {
            log.error("结果页查询异常 outTradeNo={}", safe(outTradeNo), e)
            ResponseEntity.internalServerError()
                .body(mapOf("success" to false, "message" to "服务暂时不可用，请稍后重试"))
        }
    }

    /**
     * @param code 用户输入的兑换码
     * @param deviceKey 本机设备标识。兑换码是「首次绑定设备」的入口，必须带。
     */
    data class RedeemRequest(
        val code: String = "",
        val deviceKey: String = "",
    )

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
     *
     * ## 2026-11-28 修正的三件事
     *
     * 1. **签发前置检查**：不再先消费码再签发。凭证私钥不可用时直接挡在最前面，
     *    用户看到「稍后重试」，而他的码**还没有被消费**。
     * 2. **消费后可自愈**：万一签发阶段仍失败（私钥突然读不出），用户再次提交
     *    会走 [RedeemCodeService.orderNoIfRedeemed] 这条只读分支重新签发，
     *    而不是永久卡在「已被使用」。
     * 3. **设备绑定**：兑换码第一次兑换时绑定本机；换机必须走支付宝找回。
     */
    @PostMapping("/redeem")
    fun redeem(@RequestBody req: RedeemRequest, request: HttpServletRequest): ResponseEntity<*> {
        if (!configStatus.keyReady) return unavailable("兑换")

        if (!payApiThrottle.tryConsume("web-redeem", clientIpResolver.resolve(request), PayApiThrottle.RECOVER_LIMIT_PER_MINUTE)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(mapOf("success" to false, "code" to "RATE_LIMITED", "message" to "操作过于频繁，请稍后再试"))
        }

        // 设备标识先挡：没有它，签出来的凭证就不绑设备（那会让「一台设备」失效），
        // 而消费掉码之后才发现就晚了 —— 用户的码会被白白吃掉。
        val deviceKey = req.deviceKey.trim()
        if (deviceKey.isEmpty()) {
            return ResponseEntity.badRequest().body(
                mapOf(
                    "success" to false,
                    "code" to "DEVICE_KEY_REQUIRED",
                    "message" to "请更新到最新版本后再激活",
                ),
            )
        }

        // 凭证签发能力必须**先**确认，再消费码。
        // 原先是先 redeem() 再签发，签发失败时码已经置为已兑换 ——
        // 用户付了钱、码废了、凭证没有，且重试只会得到「已被使用」。
        // entitlementReady 与 keyReady 是两个独立状态（见 AlipayConfigStatus），
        // 支付宝密钥正常不代表凭证私钥正常，所以这里必须单独判。
        if (!configStatus.entitlementReady) {
            log.error("拒绝兑换：权益凭证私钥不可用，未消费兑换码")
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                mapOf(
                    "success" to false,
                    "code" to "ISSUE_UNAVAILABLE",
                    "message" to "凭证签发暂时不可用，请稍后重试（你的激活码未被消耗）",
                ),
            )
        }

        // 完整凭证：不走兑换码表，改为服务端验签 + 订单状态复核。
        // 客户端已经做过本地验签与设备比对，这里再验一次是纵深防御；
        // 更重要的是只有服务端知道订单后来有没有退款。
        val rawCode = req.code.trim()
        if (looksLikeCredential(rawCode)) {
            return redeemFullCredential(rawCode, deviceKey)
        }

        // 正常路径：码未使用 → CAS 消费成功
        var outTradeNo = redeemCodeService.redeem(rawCode)
        var alreadyRedeemed = false

        if (outTradeNo == null) {
            // 消费失败有三种可能：码不存在 / 已过期 / 已被使用。
            // 前两种无解，第三种**可能是自己上一次兑换时签发失败了** ——
            // 这种情况下允许重新签发（签发幂等，且设备绑定仍会拦「别的设备」）。
            outTradeNo = redeemCodeService.orderNoIfRedeemed(rawCode)
            alreadyRedeemed = outTradeNo != null
            if (outTradeNo == null) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                    mapOf(
                        "success" to false,
                        "code" to "CODE_INVALID",
                        // 三种情况（不存在 / 已用 / 过期）对外同一句：区分开是给枚举者的信号
                        "message" to "凭证无效、已被使用或已过期，请核对后重试",
                    ),
                )
            }
            log.info(
                "兑换码此前已被兑换，重试补发凭证 outTradeNo={}",
                safe(outTradeNo),
            )
        }

        val order = payOrderService.find(outTradeNo)

        // 设备放行判定：首次兑换时占位；已被别的设备占用则拒绝，
        // 并明确告诉用户「换机请用支付宝找回」—— 这才是「一台设备」的可执行出口。
        val bind = deviceBindingService.claim(outTradeNo, deviceKey)
        if (bind !is DeviceBindingService.BindResult.Allowed) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                mapOf(
                    "success" to false,
                    "code" to "DEVICE_MISMATCH",
                    "message" to if (bind is DeviceBindingService.BindResult.OccupiedByOther) {
                        "该会员已在另一台设备上激活。换机请在 App 内使用「支付宝找回」迁移授权"
                    } else {
                        "设备标识无效，请更新到最新版本后重试"
                    },
                ),
            )
        }

        val credential = issuanceService.issueForOrder(outTradeNo, bind.deviceKeyHash)
            ?: return ResponseEntity.status(HttpStatus.CONFLICT).body(
                mapOf(
                    "success" to false,
                    "code" to "ISSUE_FAILED",
                    // 这里码**已经**被消费了，所以必须明确说「重试即可」——
                    // orderNoIfRedeemed 那条分支会让重试成功，不会永久失效。
                    "message" to "凭证签发暂时失败，请稍后重试（激活码已被记录，重试即可）",
                ),
            )

        log.info(
            "兑换成功 outTradeNo={} buyerHash={} 补发={}",
            safe(outTradeNo),
            Sensitive.buyerHash(order?.buyerUserId),
            alreadyRedeemed,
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
     * 完整凭证兑换：验签 → 反查订单 → 确认状态/商品/金额 → 校验设备 → 补发凭证。
     *
     * 为什么不直接返回提交上来的凭证：
     *   - 重新签发一次，确保客户端拿到的是当前密钥签出的新凭证；
     *   - 也让 `issuedAt` 反映本次确认时间，便于客服对账。
     *
     * 退款是终态：订单一旦 REFUNDED，[PayOrderService.isProEntitling] 返回 false，
     * 这里明确回 `ORDER_REFUNDED`，而不是含糊的「凭证无效」——
     * 用户需要知道「不是码抄错了，是这单已经退了」。
     */
    private fun redeemFullCredential(credential: String, deviceKey: String): ResponseEntity<*> {
        val entitlement = issuanceService.verifyCredential(credential)
            ?: return ResponseEntity.badRequest().body(
                mapOf(
                    "success" to false,
                    "code" to "CODE_INVALID",
                    "message" to "凭证无效、已被使用或已过期，请核对后重试",
                ),
            )

        if (entitlement.productId != PayOrderService.PRODUCT_ID) {
            log.warn("完整凭证兑换被拒：商品不符 productId={}", Sensitive.safeLog(entitlement.productId))
            return ResponseEntity.badRequest().body(
                mapOf(
                    "success" to false,
                    "code" to "CODE_INVALID",
                    "message" to "凭证无效、已被使用或已过期，请核对后重试",
                ),
            )
        }

        // 设备必须与凭证签发时绑定的设备一致。凭证被复制到第二台设备时，
        // 这里直接拒绝，并给出「找回」这条可执行的路。
        if (entitlement.deviceKeyHash.isBlank() || entitlement.deviceKeyHash != deviceKey) {
            log.warn(
                "完整凭证兑换被拒：设备不符 credentialDevice={} requestDevice={}",
                Sensitive.safeLog(entitlement.deviceKeyHash.take(8)),
                Sensitive.safeLog(deviceKey.take(8)),
            )
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                mapOf(
                    "success" to false,
                    "code" to "DEVICE_MISMATCH",
                    "message" to "该会员已在另一台设备上激活。换机请在 App 内使用「支付宝找回」迁移授权",
                ),
            )
        }

        val candidates = payOrderService.findForCredential(entitlement.paidAt, entitlement.buyerHash)
        if (candidates.isEmpty()) {
            log.warn("完整凭证兑换被拒：找不到对应订单 paidAt={}", entitlement.paidAt)
            return ResponseEntity.badRequest().body(
                mapOf(
                    "success" to false,
                    "code" to "CODE_INVALID",
                    "message" to "凭证无效、已被使用或已过期，请核对后重试",
                ),
            )
        }

        // 只找到退款单（没有仍为 PAID 的候选）时给出明确的终态文案。
        if (candidates.any { it.status == PayOrder.STATUS_REFUNDED } &&
            candidates.none { it.status == PayOrder.STATUS_PAID }
        ) {
            log.info("完整凭证兑换被拒：订单已退款 paidAt={}", entitlement.paidAt)
            return ResponseEntity.badRequest().body(
                mapOf(
                    "success" to false,
                    "code" to "ORDER_REFUNDED",
                    "message" to "这笔订单已退款，无法激活会员",
                ),
            )
        }

        val expectedFen = payProperties.products[PayOrderService.PRODUCT_ID]?.amountFen
        val order = candidates.firstOrNull { PayOrderService.isProEntitling(it, expectedFen) }
            ?: return ResponseEntity.badRequest().body(
                mapOf(
                    "success" to false,
                    "code" to "CODE_INVALID",
                    "message" to "凭证无效、已被使用或已过期，请核对后重试",
                ),
            )

        val bind = deviceBindingService.claim(order.outTradeNo, deviceKey)
        if (bind !is DeviceBindingService.BindResult.Allowed) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                mapOf(
                    "success" to false,
                    "code" to "DEVICE_MISMATCH",
                    "message" to if (bind is DeviceBindingService.BindResult.OccupiedByOther) {
                        "该会员已在另一台设备上激活。换机请在 App 内使用「支付宝找回」迁移授权"
                    } else {
                        "设备标识无效，请更新到最新版本后重试"
                    },
                ),
            )
        }

        val fresh = issuanceService.issueForOrder(order.outTradeNo, bind.deviceKeyHash)
            ?: return ResponseEntity.status(HttpStatus.CONFLICT).body(
                mapOf(
                    "success" to false,
                    "code" to "ISSUE_FAILED",
                    // 完整凭证没有被「消耗」，重试即可，和兑换码的语义不同。
                    "message" to "凭证签发暂时失败，请稍后重试（这张凭证没有被消耗）",
                ),
            )

        log.info(
            "完整凭证兑换成功 outTradeNo={} buyerHash={}",
            Sensitive.safeLog(order.outTradeNo),
            entitlement.buyerHash.take(12),
        )

        return ResponseEntity.ok(
            mapOf(
                "success" to true,
                "data" to mapOf(
                    "credential" to fresh,
                    "paid_at" to order.paidAt,
                ),
            ),
        )
    }

    /** 完整凭证的形态：v1.<payload>.<sig> 三段。真正的有效性由验签回答。 */
    private fun looksLikeCredential(code: String): Boolean {
        val parts = code.split('.')
        return parts.size == 3 && parts[0] == EntitlementSigner.PREFIX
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
