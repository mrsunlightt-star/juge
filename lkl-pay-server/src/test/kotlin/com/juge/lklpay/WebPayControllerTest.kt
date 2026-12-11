package com.juge.lklpay

import com.juge.lklpay.config.AlipayConfigStatus
import com.juge.lklpay.config.PayProperties
import com.juge.lklpay.config.WebPayProperties
import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.service.AlipayWapPayService
import com.juge.lklpay.service.ClientIpResolver
import com.juge.lklpay.service.DeviceBindingService
import com.juge.lklpay.service.EntitlementIssuanceService
import com.juge.lklpay.service.EntitlementSigner
import com.juge.lklpay.service.PayApiThrottle
import com.juge.lklpay.service.OrderFulfillmentService
import com.juge.lklpay.service.PayOrderService
import com.juge.lklpay.service.RedeemCodeService
import com.juge.lklpay.service.WebPayTokenService
import com.juge.lklpay.web.WebPayController
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.*
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders

/**
 * 网页收银台（手机网站支付）接口契约测试。
 *
 * 全部使用 MockMvc + 模拟网关，不发网络请求、不读真实密钥。
 * 覆盖的四条是这条通道最容易出事的地方：
 *   1. 未签约时必须明确拒绝，而不是把支付宝的「未签约」报错透给用户
 *   2. 金额只从服务端目录取，客户端传什么金额都不认（防 1 分钱买 PRO）
 *   3. 结果页凭据无效时不能签发凭证
 *   4. 已支付才给凭证，未支付（CREATED / CLOSED）一律不给
 */
class WebPayControllerTest {

    private val wapPay = mock(AlipayWapPayService::class.java)
    private val orders = mock(PayOrderService::class.java)
    private val tokens = mock(WebPayTokenService::class.java)
    private val issuance = mock(EntitlementIssuanceService::class.java)
    private val redeemCodes = mock(RedeemCodeService::class.java)
    private val fulfillment = mock(OrderFulfillmentService::class.java)
    private val bindings = mock(DeviceBindingService::class.java)
    private val configStatus = mock(AlipayConfigStatus::class.java)
    private val webProps = WebPayProperties()

    private lateinit var mvc: MockMvc

    /**
     * 结果页请求体。
     *
     * 2026-11-28 起 `/result` 必须带 deviceKey 才会签发凭证（纯网页流程不带它，
     * 只拿兑换码）。这些用例测的是「凭证签发链路」，所以默认带上。
     */
    private fun tokenBody(token: String = "good", deviceKey: String = DEVICE): String =
        """{"token":"$token","deviceKey":"$deviceKey"}"""

    private fun build(enabled: Boolean = true): MockMvc {
        webProps.enabled = enabled
        return MockMvcBuilders.standaloneSetup(
            WebPayController(
                webProps,
                PayProperties(mapOf(PRODUCT to PayProperties.Product(subject = "句阁 PRO 会员", amountFen = 299))),
                configStatus,
                wapPay,
                orders,
                tokens,
                issuance,
                redeemCodes,
                PayApiThrottle(),
                ClientIpResolver(),
                fulfillment,
                bindings,
            )
        ).build()
    }

    @BeforeEach
    fun setUp() {
        mvc = build(enabled = true)
        `when`(configStatus.keyReady).thenReturn(true)
        // 凭证签发默认可用：不配的话每个用例都会先撞 ISSUE_UNAVAILABLE，
        // 掩盖掉它真正要断言的那条分支。
        `when`(configStatus.entitlementReady).thenReturn(true)
        // 设备绑定默认放行（返回请求里的标识），需要拒绝的用例自行覆盖
        `when`(bindings.claim(anyString(), anyString()))
            .thenAnswer { DeviceBindingService.BindResult.Allowed(it.getArgument(1)) }
    }

    // ── 通道开关 ──────────────────────────────────────────────

    @Test
    fun `未签约时明确拒绝下单而不是透出支付宝报错`() {
        build(enabled = false)
            .perform(post("/api/webpay/create").contentType(MediaType.APPLICATION_JSON).content("""{"productId":"$PRODUCT"}"""))
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("CHANNEL_DISABLED"))
        // 关键：一个订单行都不该写。否则未签约期间所有尝试都会在订单表里留下垃圾
        verify(orders, never()).recordCreated(anyString(), anyString(), anyString(), anyLong(), isNull())
    }

    // ── 金额与商品 ────────────────────────────────────────────

    @Test
    fun `未知商品拒绝下单`() {
        mvc.perform(
            post("/api/webpay/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"productId":"pro_cheap"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.success").value(false))
        verify(wapPay, never()).createWapOrder(anyLong(), anyString(), anyArg(), anyString())
    }

    @Test
    fun `下单金额取自服务端商品目录`() {
        `when`(wapPay.createWapOrder(anyLong(), anyString(), anyArg(), anyString()))
            .thenReturn(AlipayWapPayService.WapOrder("20261126000000ABCDEF123456", "<form></form>"))

        // 客户端多塞一个 totalAmount 字段，服务端必须完全忽略它
        mvc.perform(
            post("/api/webpay/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"productId":"$PRODUCT","totalAmount":"0.01","amountFen":1}""")
        ).andExpect(status().isOk)

        // 服务端传给下单方法的金额必须是目录里的 299 分。
        // 用 ArgumentCaptor 而不是 verify(eq(299L), ...)：Mockito 不允许
        // 「字面值 + matcher」混用，而这里的第三个参数是 lambda（必须用 matcher 包裹）。
        val amountCaptor: ArgumentCaptor<Long> = ArgumentCaptor.forClass(Long::class.java) as ArgumentCaptor<Long>
        verify(wapPay).createWapOrder(amountCaptor.capture(), anyString(), anyArg(), anyString())

        // 客户端传的是 0.01 元 / 1 分，服务端必须无视它们，用目录价
        assertEquals(299L, amountCaptor.value)
    }

    @Test
    fun `下单成功后必须落订单行`() {
        `when`(wapPay.createWapOrder(anyLong(), anyString(), anyArg(), anyString()))
            .thenReturn(AlipayWapPayService.WapOrder("20261126000000ABCDEF123456", "<form></form>"))

        mvc.perform(
            post("/api/webpay/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"productId":"$PRODUCT"}""")
        ).andExpect(status().isOk)

        // 四个参数全是非空 String/Long，直接写具体值即可。
        // 用 eq(...) 反而会踩 Kotlin 的非空检查（matcher 返回 null），
        // 并且一旦某个 eq 没被消费完就变成 UnfinishedVerification。
        verify(orders).recordCreated(
            outTradeNo = "20261126000000ABCDEF123456",
            productId = PRODUCT,
            subject = "句阁 PRO 会员",
            amountFen = 299L,
            checkoutDeviceKeyHash = null,
        )
    }

    @Test
    fun `下单时带上 dk 会把设备标识存到订单`() {
        `when`(wapPay.createWapOrder(anyLong(), anyString(), anyArg(), anyString()))
            .thenReturn(AlipayWapPayService.WapOrder("20261126000000ABCDEF123456", "<form></form>"))

        mvc.perform(
            post("/api/webpay/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"productId":"$PRODUCT","deviceKey":"$DEVICE"}""")
        ).andExpect(status().isOk)

        verify(orders).recordCreated(
            outTradeNo = "20261126000000ABCDEF123456",
            productId = PRODUCT,
            subject = "句阁 PRO 会员",
            amountFen = 299L,
            checkoutDeviceKeyHash = DEVICE,
        )
    }

    // ── 结果页 ───────────────────────────────────────────────

    @Test
    fun `凭据无效时拒绝且不签发凭证`() {
        `when`(tokens.peekOrderNo("bad-token")).thenReturn(null)

        mvc.perform(
            post("/api/webpay/result")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"token":"bad-token"}""")
        )
            .andExpect(status().isGone)
            .andExpect(jsonPath("$.code").value("TOKEN_INVALID"))

        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `缺少凭据时不查库`() {
        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content("""{"token":""}"""))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("TOKEN_REQUIRED"))
        verify(tokens, never()).peekOrderNo(anyString())
    }

    @Test
    fun `已支付时返回凭证`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(issuance.issueForOrder(anyString(), anyString())).thenReturn("v1.payload.sig")

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content(tokenBody()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.status").value(PayOrder.STATUS_PAID))
            .andExpect(jsonPath("$.data.credential").value("v1.payload.sig"))
            .andExpect(jsonPath("$.data.amountYuan").value("2.99"))
    }

    @Test
    fun `已支付时同时给出可手抄的兑换码`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(issuance.issueForOrder(anyString(), anyString())).thenReturn("v1.payload.sig")
        `when`(fulfillment.fulfill(ORDER)).thenReturn("JG-ABCD-EFGH-JKMN")

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content(tokenBody()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.redeemCode").value("JG-ABCD-EFGH-JKMN"))
    }

    @Test
    fun `未支付时不给兑换码`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_CLOSED))

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content(tokenBody()))
            .andExpect(jsonPath("$.data.redeemCode").doesNotExist())

        // 发货只在已支付时发生。fulfill 里那句「付款确认即发货」是
        // 2026-11-28 的核心修复：码不再等用户打开结果页才签发。
        verify(fulfillment, never()).fulfill(anyString())
    }

    // ── 兑换 ─────────────────────────────────────────────────

    @Test
    fun `兑换有效码时签发凭证`() {
        `when`(redeemCodes.redeem("JG-ABCD-EFGH-JKMN")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(issuance.issueForOrder(anyString(), anyString())).thenReturn("v1.payload.sig")

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"JG-ABCD-EFGH-JKMN","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.credential").value("v1.payload.sig"))
    }

    @Test
    fun `无效码不签发凭证`() {
        `when`(redeemCodes.redeem("JG-XXXX-XXXX-XXXX")).thenReturn(null)

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"JG-XXXX-XXXX-XXXX","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("CODE_INVALID"))

        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `签发失败时不返回成功`() {
        `when`(redeemCodes.redeem("JG-ABCD-EFGH-JKMN")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(issuance.issueForOrder(anyString(), anyString())).thenReturn(null)

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"JG-ABCD-EFGH-JKMN","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("ISSUE_FAILED"))
    }

    @Test
    fun `未支付时不签发凭证`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_CREATED))
        // 本地 CREATED 时会主动查单；查不到结论（网关抖动）则沿用本地状态
        `when`(wapPay.queryOrder(ORDER)).thenThrow(RuntimeException("网关超时"))

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content(tokenBody()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.status").value(PayOrder.STATUS_CREATED))
            .andExpect(jsonPath("$.data.credential").doesNotExist())

        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `已关闭订单不签发凭证`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_CLOSED))

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content(tokenBody()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.status").value(PayOrder.STATUS_CLOSED))
            .andExpect(jsonPath("$.data.credential").doesNotExist())

        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `订单不存在时不泄露内部细节`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(null)

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content(tokenBody()))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("ORDER_MISSING"))
    }

    // ── 配置未就绪 ────────────────────────────────────────────

    @Test
    fun `密钥未就绪时下单回 503 而不是 500`() {
        `when`(configStatus.keyReady).thenReturn(false)

        mvc.perform(
            post("/api/webpay/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"productId":"$PRODUCT"}""")
        )
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("CONFIG_UNAVAILABLE"))
    }

    /**
     * 匹配「任意回调函数」参数。
     *
     * 不能直接写 `any()`：Mockito.any() 返回 null，而 createWapOrder 的回调参数在
     * Kotlin 里声明为 `(String) -> String`（非空），Kotlin 会在调用点插入
     * `checkNotNullExpressionValue`，于是 stub 阶段就抛
     * 「NullPointer any(...) must not be null」。
     *
     * 用 `as T` 做一次擦除类型的 unchecked cast 后就没有这个检查了——
     * 而 Mockito 的 matcher 在 `any()` 被调用的那一刻就已入栈，返回值本身从不被使用。
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T> anyArg(): T = any<T>() as T

    private fun order(status: String) = PayOrder(
        outTradeNo = ORDER,
        productId = PRODUCT,
        subject = "句阁 PRO 会员",
        amountFen = 299,
        status = status,
        createdAt = 0,
    )

    // ── 单一设备授权（2026-11-28）─────────────────────────────

    @Test
    fun `没有 deviceKey 时结果页不签发凭证`() {
        // 纯网页流程：浏览器拿不到凭证字符串，只拿兑换码。
        // 这样「把凭证复制到第二台设备」这条路在网页侧就不存在了。
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(fulfillment.fulfill(ORDER)).thenReturn("JG-ABCD-EFGH-JKMN")

        mvc.perform(
            post("/api/webpay/result")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"token":"good"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.credential").doesNotExist())
            .andExpect(jsonPath("$.data.redeemCode").value("JG-ABCD-EFGH-JKMN"))
            .andExpect(jsonPath("$.data.deviceConflict").value(false))

        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `App 内下单时结果页不带 deviceKey 也能签出完整凭证`() {
        // App 跳购买页时把设备标识哈希带在 `?dk=`，下单时存到订单；
        // 结果页的浏览器请求只有 token，服务端回落到订单记录，仍能签出绑定手机的凭证。
        // 这是「自动回跳失败时复制粘贴完整凭证」的前提。
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(
            order(PayOrder.STATUS_PAID).apply { checkoutDeviceKeyHash = DEVICE }
        )
        `when`(fulfillment.fulfill(ORDER)).thenReturn("JG-ABCD-EFGH-JKMN")
        `when`(issuance.issueForOrder(ORDER, DEVICE)).thenReturn("v1.from-order.sig")

        mvc.perform(
            post("/api/webpay/result")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"token":"good"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.credential").value("v1.from-order.sig"))
            .andExpect(jsonPath("$.data.redeemCode").value("JG-ABCD-EFGH-JKMN"))
    }

    @Test
    fun `设备已被别的设备占用时结果页不签发并标记冲突`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(bindings.claim(ORDER, DEVICE))
            .thenReturn(DeviceBindingService.BindResult.OccupiedByOther(DEVICE))

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content(tokenBody()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.credential").doesNotExist())
            // 客户端据此提示「用支付宝找回迁移」—— 必须能被区分出来，
            // 否则用户只会看到「凭证丢了」。
            .andExpect(jsonPath("$.data.deviceConflict").value(true))

        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `签发失败不会被误报成设备冲突`() {
        // 设备放行、订单已支付，但凭证签发返回 null（私钥不可用 / 订单条件不符）。
        // 这不能归成“已在另一台设备激活”—— 用户会照着提示去做一次没用的找回。
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(bindings.claim(ORDER, DEVICE))
            .thenReturn(DeviceBindingService.BindResult.Allowed(DEVICE))
        `when`(issuance.issueForOrder(ORDER, DEVICE)).thenReturn(null)

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content(tokenBody()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.credential").doesNotExist())
            .andExpect(jsonPath("$.data.deviceConflict").value(false))
    }

    @Test
    fun `兑换时设备冲突返回可执行的提示`() {
        `when`(redeemCodes.redeem("JG-ABCD-EFGH-JKMN")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(bindings.claim(ORDER, DEVICE))
            .thenReturn(DeviceBindingService.BindResult.OccupiedByOther(DEVICE))

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"JG-ABCD-EFGH-JKMN","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("DEVICE_MISMATCH"))
            // 提示必须指向「支付宝找回」，这是唯一的换机通道
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("找回")))

        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `兑换没带 deviceKey 时在消费之前拒绝`() {
        // 顺序很重要：没有设备标识就不该消费码。否则用户的码被吃掉、
        // 却发现签不出绑定本机的凭证。
        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"JG-ABCD-EFGH-JKMN"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("DEVICE_KEY_REQUIRED"))

        verify(redeemCodes, never()).redeem(anyString())
    }

    @Test
    fun `凭证私钥不可用时兑换不消费码`() {
        // 这是 P1-2 的核心：先前是先 redeem 再签发，签发失败时码已经废了。
        // 现在 entitlementReady 挡在最前面，用户的码保持可用状态。
        `when`(configStatus.entitlementReady).thenReturn(false)

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"JG-ABCD-EFGH-JKMN","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("ISSUE_UNAVAILABLE"))

        verify(redeemCodes, never()).redeem(anyString())
        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `已兑换但曾签发失败的码可以重试补发`() {
        // 用户第一次兑换时签发失败（码已消费）。再次提交时走只读分支重新签发，
        // 而不是永久得到「已被使用」。
        `when`(redeemCodes.redeem("JG-ABCD-EFGH-JKMN")).thenReturn(null)
        `when`(redeemCodes.orderNoIfRedeemed("JG-ABCD-EFGH-JKMN")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(issuance.issueForOrder(anyString(), anyString())).thenReturn("v1.payload.sig")

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"JG-ABCD-EFGH-JKMN","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.credential").value("v1.payload.sig"))
    }

    // ── 完整凭证兑换（2026-12-11）────────────────────────────

    private fun verified(
        device: String = DEVICE,
        paidAt: Long = 1_760_000_123_456L,
        buyerHash: String = BUYER_HASH,
    ) = EntitlementSigner.VerifiedEntitlement(
        productId = PRODUCT,
        buyerHash = buyerHash,
        deviceKeyHash = device,
        paidAt = paidAt,
        issuedAt = 1_760_000_999_999L,
    )

    @Test
    fun `完整凭证：验签通过且订单仍 PAID 时补发凭证`() {
        val credential = "v1.payload.sig"
        `when`(issuance.verifyCredential(credential)).thenReturn(verified())
        `when`(orders.findForCredential(1_760_000_123_456L, BUYER_HASH))
            .thenReturn(listOf(order(PayOrder.STATUS_PAID)))
        `when`(issuance.issueForOrder(ORDER, DEVICE)).thenReturn("v1.fresh.sig")

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"$credential","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.credential").value("v1.fresh.sig"))

        // 完整凭证不走兑换码表，否则会误消费一个不存在的码
        verify(redeemCodes, never()).redeem(anyString())
    }

    @Test
    fun `完整凭证：订单已退款时明确拒绝且不补发`() {
        val credential = "v1.payload.sig"
        `when`(issuance.verifyCredential(credential)).thenReturn(verified())
        `when`(orders.findForCredential(1_760_000_123_456L, BUYER_HASH))
            .thenReturn(listOf(order(PayOrder.STATUS_REFUNDED)))

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"$credential","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("ORDER_REFUNDED"))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("退款")))

        // 退款是终态：一条新凭证都不该签
        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `完整凭证：设备不符时拒绝并指向找回`() {
        val credential = "v1.payload.sig"
        `when`(issuance.verifyCredential(credential)).thenReturn(verified(device = "OTHER-DEVICE"))

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"$credential","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("DEVICE_MISMATCH"))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("找回")))

        verify(orders, never()).findForCredential(anyLong(), anyString())
        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    @Test
    fun `完整凭证：验签不过时按无效凭证拒绝`() {
        val credential = "v1.tampered.sig"
        `when`(issuance.verifyCredential(credential)).thenReturn(null)

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"$credential","deviceKey":"$DEVICE"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("CODE_INVALID"))

        verify(orders, never()).findForCredential(anyLong(), anyString())
        verify(issuance, never()).issueForOrder(anyString(), anyString())
    }

    companion object {
        private const val PRODUCT = "pro_permanent"
        private const val ORDER = "20261126000000ABCDEF123456"

        /** 测试用设备标识：43 字符 base64url，与真实值的形状一致 */
        private const val DEVICE = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"

        /** 完整凭证 payload 里的 buyerHash（测试不校验哈希算法，只校验透传） */
        private const val BUYER_HASH = "buyer-hash"
    }
}
