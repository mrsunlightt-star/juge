package com.juge.lklpay.web

import com.juge.lklpay.config.AlipayConfigStatus
import com.juge.lklpay.service.AlipayIdentityService
import com.juge.lklpay.service.AlipayWapPayService
import com.juge.lklpay.service.ClientIpResolver
import com.juge.lklpay.service.DeviceBindingService
import com.juge.lklpay.service.EntitlementSigner
import com.juge.lklpay.service.PayApiThrottle
import com.juge.lklpay.service.OrderFulfillmentService
import com.juge.lklpay.service.PayOrderService
import com.juge.lklpay.service.Sensitive
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/alipay")
class AlipayController(
    private val wapPayService: AlipayWapPayService,
    private val payOrderService: PayOrderService,
    private val identityService: AlipayIdentityService,
    private val payApiThrottle: PayApiThrottle,
    private val configStatus: AlipayConfigStatus,
    private val entitlementSigner: EntitlementSigner,
    private val clientIpResolver: ClientIpResolver,
    /** 找回的运行时观测：health 用它回答「通不通」，而不只是「配没配」 */
    private val recoveryMetrics: com.juge.lklpay.service.RecoveryMetrics,
    /** 付款确认后的发货（兑换码）。见 OrderFulfillmentService 的说明 */
    private val orderFulfillmentService: OrderFulfillmentService,
    /** 单一设备授权：找回是唯一允许换机的通道 */
    private val deviceBindingService: DeviceBindingService,
) {

    /**
     * 本类**只服务网页收银台**（手机网站支付）。
     *
     * 2026-11-27 起 App 内支付（`alipay.trade.app.pay`）整体下线：它在支付宝侧要求
     * 「App 已上架」作为商户补全材料，而上架又要求软著（审查 60 日），整条链路
     * 在国内会卡死两个月，且被商户侧「收款额度置 0」直接拒付。既然网页通道已经
     * 跑通真实首单，就不该让用户点到一个必然失败的按钮。
     *
     * 因此这里只剩三个端点，全部与网页通道共用订单表与验签逻辑：
     *   /notify     —— 异步通知（两条通道原本就同址）
     *   /auth-info  —— 换机找回第一步：签发授权串
     *   /recover    —— 换机找回第二步：用 auth_code 换凭证
     *
     * 下单（/create）、查单（/query）已随 App 支付一并删除。网页通道的对应入口是
     * `/api/webpay/{create,result,redeem}`（见 WebPayController）。
     */

    private val log = LoggerFactory.getLogger(AlipayController::class.java)

    /**
     * 取来源 IP。
     *
     * 规则见 [ClientIpResolver]。2026-11-26 从本类抽出：网页收银台是第二个按 IP 限流的
     * 入口，两份实现一定会漂移，而限流这种东西一处松就等于没有。
     */
    private fun clientIp(request: HttpServletRequest): String? = clientIpResolver.resolve(request)

    /**
     * 日志安全：统一委托给 [Sensitive.safeLog]，与限流桶、金额校验日志用同一套净化规则。
     * 动机见 `Sensitive.safeLog` 的注释：验签失败分支要在验签之前记参数，
     * 而参数完全受外部控制，必须防 `\r\n` 伪造日志行。
     */
    private fun safe(value: Any?): String = Sensitive.safeLog(value)

    /**
     * 支付宝异步通知回调（与开放平台「应用网关」同址：/api/alipay/notify）。
     *
     * 处理顺序不可调换：**先验签 → 再处理业务（幂等）→ 返回 "success"**。
     * 返回非 "success" 时支付宝会按策略重投（25 小时内约 8 次）。
     *
     * 验签通过后一律回 "success"：业务侧异常（订单不存在、金额不符）重投也不会自愈，
     * 只会刷日志，因此改以 ERROR 日志 + 订单留档供人工介入。
     */
    @PostMapping("/notify")
    fun notify(@RequestParam params: Map<String, String>, request: HttpServletRequest): ResponseEntity<String> {
        // 密钥不可用时无法验签，此时**不能**回 success——那等于把一笔真实付款丢掉且不留痕。
        // 回 failure 让支付宝重投，等密钥修好后自然补上。
        if (!configStatus.keyReady) return ResponseEntity.ok("failure")

        if (!payApiThrottle.tryConsume("notify", clientIp(request), PayApiThrottle.NOTIFY_LIMIT_PER_MINUTE)) {
            // 回 "failure" 而不是 429：非 "success" 会让支付宝按官方节奏重投，
            // 正常通知最多被推迟，不会丢单。真正的防伪靠下面的验签，限流只是防洪。
            log.warn("异步通知触发限流，已要求支付宝重投")
            return ResponseEntity.ok("failure")
        }

        if (params.isEmpty()) {
            log.warn("支付宝异步通知参数为空，请检查 Content-Type 是否为 application/x-www-form-urlencoded")
            return ResponseEntity.ok("failure")
        }

        if (!wapPayService.verifyNotify(params)) {
            // 这里必须记：验签失败的请求不会进业务分支，不记就完全没有线索。
            // 参数完全受控，所以经过 safe() 处理，避免用换行伪造日志行。
            log.warn(
                "支付宝异步通知验签失败 outTradeNo={} appId={} sellerId={}",
                safe(params["out_trade_no"]), safe(params["app_id"]), safe(params["seller_id"]),
            )
            return ResponseEntity.ok("failure")
        }

        val outTradeNo = params["out_trade_no"]
        if (outTradeNo.isNullOrBlank()) {
            log.warn("支付宝异步通知缺少 out_trade_no，无法处理")
            return ResponseEntity.ok("success")
        }

        when (params["trade_status"]) {
            "TRADE_SUCCESS", "TRADE_FINISHED" -> handlePaidNotify(outTradeNo, params)
            "TRADE_CLOSED" -> {
                log.info("支付宝交易已关闭 outTradeNo={}", safe(outTradeNo))
                payOrderService.markClosed(outTradeNo)
            }
            else -> log.info(
                "支付宝通知非终态，仅确认接收 tradeStatus={} outTradeNo={}",
                safe(params["trade_status"]), safe(outTradeNo),
            )
        }

        return ResponseEntity.ok("success")
    }

    private fun handlePaidNotify(outTradeNo: String, params: Map<String, String>) {
        val outcome = payOrderService.markPaid(
            outTradeNo = outTradeNo,
            tradeNo = params["trade_no"],
            // 支付宝 2026-11 起只下发 buyer_open_id，buyer_user_id 已停发（实测为空）。
            // 两个都传：open_id 是当前唯一能支撑找回的标识，user_id 兼容老订单。
            buyerUserId = params["buyer_user_id"],
            buyerOpenId = params["buyer_open_id"],
            buyerLogonId = params["buyer_logon_id"],
            paidAmountYuan = params["total_amount"],
            notifyRaw = params.entries.joinToString("&") { "${it.key}=${it.value}" },
        )
        when (outcome) {
            PayOrderService.MarkPaidOutcome.Marked -> {
                log.info(
                    "异步通知已落单 outTradeNo={} tradeNo={} buyerHash={}",
                    safe(outTradeNo), safe(params["trade_no"]), Sensitive.buyerHash(params["buyer_user_id"]),
                )
                // 付款确认即发货（2026-11-28）：兑换码不再等用户打开结果页才签发。
                // 原先发货挂在「用户来查看」这个事件上，而结果页 token 只有几分钟窗口，
                // 于是「付了款、没及时回页面」= 永远没有码。这里改挂到付款确认。
                orderFulfillmentService.fulfill(outTradeNo)
            }

            PayOrderService.MarkPaidOutcome.AlreadyPaid -> {
                log.info("重复异步通知，已幂等忽略 outTradeNo={}", safe(outTradeNo))
                // 仍然调一次发货：老订单（政策上线前就已支付）在通知重投时补发兑换码。
                // fulfill 本身幂等，已有的码会原样返回，不会重复生成。
                orderFulfillmentService.fulfill(outTradeNo)
            }

            PayOrderService.MarkPaidOutcome.NotPaid ->
                log.error("异步通知未能将本地订单转为已支付，需人工核查 outTradeNo={}", safe(outTradeNo))

            PayOrderService.MarkPaidOutcome.OrderMissing ->
                log.error("异步通知对应订单不存在，需人工核查 outTradeNo={}", safe(outTradeNo))

            PayOrderService.MarkPaidOutcome.AmountMismatch ->
                log.error(
                    "异步通知金额与订单不符，需人工介入 outTradeNo={} 通知金额={}",
                    safe(outTradeNo), safe(params["total_amount"]),
                )

            PayOrderService.MarkPaidOutcome.AmountMissing ->
                log.error(
                    "异步通知缺少可解析金额，需人工介入 outTradeNo={} 通知金额={}",
                    safe(outTradeNo), safe(params["total_amount"]),
                )
        }
    }

    /**
     * 换手机第一步：取一段签好名的 authInfo，交给 App 的 `AuthTask.authV2` 拉起支付宝授权。
     *
     * 签名在服务端完成，App 只拿到一串能直接交给 SDK 的字符串——应用私钥永不出服务器。
     * 未配置 `alipay.pid` 时返回 503，而不是给 App 一段必然被支付宝拒绝的授权串。
     *
     * 门控顺序与其余四个端点一致：**配置检查 → 限流 → 干活**。
     * 反过来会有两个后果：pid 未配时本端点恒 503，却白白消耗调用方的配额；
     * 第 11 次请求会返回 429 把「配置缺失」这个真正的原因盖掉，
     * 而客户端是按 `RECOVERY_UNAVAILABLE` 显示联系客服文案的。
     */
    @PostMapping("/auth-info")
    fun authInfo(request: HttpServletRequest): ResponseEntity<*> {
        if (!configStatus.recoveryReady) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                mapOf(
                    "success" to false,
                    "code" to "RECOVERY_UNAVAILABLE",
                    "message" to "找回功能暂不可用，请联系客服",
                ),
            )
        }
        // 这是唯一会「纯 CPU 干活」的端点：每次调用做一次 RSA 签名，没有网络请求。
        // 原先漏了限流，等于给出一个零成本的签名放大器。
        if (!payApiThrottle.tryConsume("auth-info", clientIp(request), PayApiThrottle.AUTH_INFO_LIMIT_PER_MINUTE)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(mapOf("success" to false, "code" to "RATE_LIMITED", "message" to "操作过于频繁，请稍后再试"))
        }
        return runCatching { identityService.buildAuthInfo() }.fold(
            onSuccess = { ticket ->
                // 同时下发 target_id：/recover 必须带回它才受理，
                // 这样「别人拿到的授权串」不能直接用来兑换我们用户的凭证。
                ResponseEntity.ok(
                    mapOf(
                        "success" to true,
                        "data" to mapOf(
                            "auth_info" to ticket.authInfo,
                            "target_id" to ticket.targetId,
                        ),
                    ),
                )
            },
            onFailure = {
                log.error("生成 authInfo 失败", it)
                ResponseEntity.internalServerError()
                    .body(mapOf("success" to false, "message" to "服务暂时不可用，请稍后重试"))
            },
        )
    }

    /**
     * 找回请求。
     *
     * @param authCode App 授权拿到的 auth_code（一次性，短时有效）
     * @param targetId /auth-info 下发的 target_id。**必填且一次性**：
     *   它把「我们发起过的那一次授权」和「这次兑换」绑定起来，
     *   使外部批量生成的授权串无法被用于兑换他人凭证。
     *   老客户端不带该字段时会收到 400 TARGET_ID_REQUIRED。
     * @param deviceKey 本机设备标识（设备公钥的 SHA-256，base64url）。2026-11-28 新增。
     *   产品定为「一台设备」后，找回同时承担两件事：确认买主身份 + **把授权迁到这台设备**。
     *   不带它就无法迁移，返回 400 DEVICE_KEY_REQUIRED。
     */
    data class RecoverRequest(
        val authCode: String = "",
        val targetId: String = "",
        val deviceKey: String = "",
    )

    /**
     * 换手机第二步：用 auth_code 换出支付宝用户号，反查是否买过，命中则签发权益凭证。
     *
     * **不签发任何登录态**：响应里没有令牌、没有会话、没有可注销的账号，
     * 服务端也不记录「谁在哪台设备上」。凭证是一段自包含的签名声明
     * （格式见 [EntitlementSigner]），客户端用内置公钥验签，验不过就当没买过。
     *
     * 为什么不再让客户端自己写本地激活记录：那样「是不是 PRO」的判断完全发生在
     * 攻击者可控的进程里——改 prefs、重算 checksum 即可永久激活。加上凭证之后，
     * 本地那三个键只负责「不要每次都验签」，真正的授权来自一段伪造不出来的签名。
     *
     * 凭证密钥不可用时仍返回 found/paid_at，只是不带 `credential`：
     * 用户能知道「买过」，但落不到新设备上，App 会提示联系客服。
     */
    @PostMapping("/recover")
    fun recover(@RequestBody req: RecoverRequest, request: HttpServletRequest): ResponseEntity<*> {
        if (!configStatus.recoveryReady) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                mapOf(
                    "success" to false,
                    "code" to "RECOVERY_UNAVAILABLE",
                    "message" to "找回功能暂不可用，请联系客服",
                ),
            )
        }
        if (!payApiThrottle.tryConsume("recover", clientIp(request), PayApiThrottle.RECOVER_LIMIT_PER_MINUTE)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(mapOf("success" to false, "code" to "RATE_LIMITED", "message" to "操作过于频繁，请稍后再试"))
        }
        if (req.authCode.isBlank()) {
            return ResponseEntity.badRequest()
                .body(mapOf("success" to false, "code" to "INVALID_ARGUMENT", "message" to "授权信息为空"))
        }

        // target_id 校验必须在换 user_id **之前**：
        // 否则一个伪造请求仍会白白消耗一次支付宝侧的 auth_code 兑换配额。
        if (!identityService.consumeTargetId(req.targetId)) {
            log.warn("找回请求的 target_id 无效或已过期，拒绝")
            return ResponseEntity.badRequest().body(
                mapOf(
                    "success" to false,
                    "code" to "TARGET_ID_REQUIRED",
                    "message" to "授权会话已失效，请重新发起找回",
                ),
            )
        }

        // 设备标识同理由此之前挡下：没有它就没法把授权迁到本机，
        // 后续一切都会白跑（还浪费一次支付宝侧兑换）。老版本 App 不带该字段，
        // 会收到这个明确的 code —— 提示语要求用户升级，而不是让他反复重试。
        if (req.deviceKey.isBlank()) {
            log.warn("找回请求缺少设备标识，拒绝（客户端版本过旧？）")
            return ResponseEntity.badRequest().body(
                mapOf(
                    "success" to false,
                    "code" to "DEVICE_KEY_REQUIRED",
                    "message" to "请更新到最新版本后再找回",
                ),
            )
        }

        val identity = identityService.exchangeIdentity(req.authCode)
            ?: run {
                // 授权兑换就失败了：记一笔，让 health 能看出「找回在报错」而不是一直绿着
                recoveryMetrics.recordFailure()
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(
                mapOf(
                    "success" to false,
                    "code" to "AUTH_FAILED",
                    "message" to "支付宝授权校验失败，请重试或联系客服",
                    ),
                )
            }

        // 两种标识都查、结果合并：
        //   - open_id：2026-11 之后的新订单（支付宝只给这个）
        //   - user_id：2026-11 之前的老订单
        // 只查其中一个会让另一批用户彻底找不回。按订单号去重，
        // 因为同一笔历史订单可能两个标识都命中。
        val byOpenId = identity.openId?.let { payOrderService.findPaidByBuyerOpenId(it) } ?: emptyList()
        val byUserId = identity.userId?.let { payOrderService.findPaidByBuyer(it) } ?: emptyList()
        val paid = (byOpenId + byUserId).distinctBy { it.outTradeNo }

        // 记录「这次找回到底命不命中」：这是唯一能发现
        // 「pid 配了但归属标识对不上」的运行时信号（见 RecoveryMetrics 的说明）
        recoveryMetrics.recordAttempt(matched = paid.isNotEmpty())

        val earliestPaidAt = paid.mapNotNull { it.paidAt }.minOrNull()
        log.info(
            "找回查询 openIdHash={} userIdHash={} 命中已支付订单 {} 笔（open_id {} / user_id {}）",
            Sensitive.buyerHash(identity.openId),
            Sensitive.buyerHash(identity.userId),
            paid.size,
            byOpenId.size,
            byUserId.size,
        )

        // 命中已付款订单才签发凭证。paidAt 缺失（历史数据）用当前时间兜底：
        // 凭证里的 paidAt 只用于「什么时候买的」展示，不是授权依据。
        //
        // ## 设备绑定的处理（2026-11-28）
        //
        // 找回是**唯一**允许换机的通道，因此这里做「迁移」而非「占位」：
        // 用户已经用支付宝证明了「我就是买主」，那么把这份授权的设备位改写到
        // 本机是合法的。其余两条路径（结果页 / 兑换码）只能首次占位，不能改写。
        //
        // 一个买主可能命中多笔订单（重复购买、历史补单）。全部迁到本机，
        // 因为「一台设备」约束的是「一份授权同时只能在一台设备上用」，
        // 而不是「一个人只能在一台设备上激活」。
        val deviceKey = req.deviceKey.trim()
        val boundOrderNo = paid.firstOrNull()?.outTradeNo
        val bindingOk = boundOrderNo != null && deviceBindingService.rebindAfterIdentityVerified(boundOrderNo, deviceKey)

        val credential = if (bindingOk && configStatus.entitlementReady) {
            runCatching {
                entitlementSigner.issue(
                    // 凭证里的 buyerUserId 只用于「归属同一买家」的展示与对账，
                    // 优先用 open_id 与当前订单口径一致；老订单则退回 user_id。
                    buyerUserId = identity.openId ?: identity.userId ?: "",
                    productId = PayOrderService.PRODUCT_ID,
                    paidAt = earliestPaidAt ?: System.currentTimeMillis(),
                    deviceKeyHash = deviceKey,
                )
            }.onFailure { log.error("权益凭证签发失败，本次找回不带凭证返回", it) }.getOrNull()
        } else {
            null
        }

        return ResponseEntity.ok(
            mapOf(
                "success" to true,
                "data" to buildMap<String, Any?> {
                    put("found", paid.isNotEmpty())
                    put("paid_at", earliestPaidAt)
                    put("count", paid.size)
                    put("product_id", PayOrderService.PRODUCT_ID)
                    // 让 App 能区分「找到了但迁不过来（没带设备标识）」与「真的没买过」
                    put("device_bound", bindingOk)
                    if (credential != null) put("credential", credential)
                },
            ),
        )
    }

    private fun unavailable(action: String): ResponseEntity<*> {
        log.error("{}被拒绝：支付宝密钥未就绪，请检查启动日志中的配置自检结论", action)
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(mapOf("success" to false, "code" to "CONFIG_UNAVAILABLE", "message" to "服务暂时不可用，请稍后重试"))
    }

}
