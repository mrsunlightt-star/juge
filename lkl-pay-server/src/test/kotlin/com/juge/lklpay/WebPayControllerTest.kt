package com.juge.lklpay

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
import com.juge.lklpay.service.WebPayTokenService
import com.juge.lklpay.web.WebPayController
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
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
    private val configStatus = mock(AlipayConfigStatus::class.java)
    private val webProps = WebPayProperties()

    private lateinit var mvc: MockMvc

    private fun build(enabled: Boolean = true): MockMvc {
        webProps.enabled = enabled
        return MockMvcBuilders.standaloneSetup(
            WebPayController(
                webProps,
                PayProperties(mapOf(PRODUCT to PayProperties.Product(subject = "句阁 PRO 会员", amountFen = 399))),
                configStatus,
                wapPay,
                orders,
                tokens,
                issuance,
                redeemCodes,
                PayApiThrottle(),
                ClientIpResolver(),
            )
        ).build()
    }

    @BeforeEach
    fun setUp() {
        mvc = build(enabled = true)
        `when`(configStatus.keyReady).thenReturn(true)
    }

    // ── 通道开关 ──────────────────────────────────────────────

    @Test
    fun `未签约时明确拒绝下单而不是透出支付宝报错`() {
        build(enabled = false)
            .perform(post("/api/webpay/create").contentType(MediaType.APPLICATION_JSON).content("""{"productId":"$PRODUCT"}"""))
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("CHANNEL_DISABLED"))
        // 关键：一个订单行都不该写。否则未签约期间所有尝试都会在订单表里留下垃圾
        verify(orders, never()).recordCreated(anyString(), anyString(), anyString(), anyLong())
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

        // 服务端传给下单方法的金额必须是目录里的 399 分。
        // 用 ArgumentCaptor 而不是 verify(eq(399L), ...)：Mockito 不允许
        // 「字面值 + matcher」混用，而这里的第三个参数是 lambda（必须用 matcher 包裹）。
        val amountCaptor: ArgumentCaptor<Long> = ArgumentCaptor.forClass(Long::class.java) as ArgumentCaptor<Long>
        verify(wapPay).createWapOrder(amountCaptor.capture(), anyString(), anyArg(), anyString())

        // 客户端传的是 0.01 元 / 1 分，服务端必须无视它们，用目录价
        assertEquals(399L, amountCaptor.value)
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
            amountFen = 399L,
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

        verify(issuance, never()).issueForOrder(anyString())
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
        `when`(issuance.issueForOrder(ORDER)).thenReturn("v1.payload.sig")

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content("""{"token":"good"}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.status").value(PayOrder.STATUS_PAID))
            .andExpect(jsonPath("$.data.credential").value("v1.payload.sig"))
            .andExpect(jsonPath("$.data.amountYuan").value("3.99"))
    }

    @Test
    fun `已支付时同时给出可手抄的兑换码`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(issuance.issueForOrder(ORDER)).thenReturn("v1.payload.sig")
        `when`(redeemCodes.issueFor(ORDER)).thenReturn("JG-ABCD-EFGH-JKMN")

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content("""{"token":"good"}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.redeemCode").value("JG-ABCD-EFGH-JKMN"))
    }

    @Test
    fun `未支付时不给兑换码`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_CLOSED))

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content("""{"token":"good"}"""))
            .andExpect(jsonPath("$.data.redeemCode").doesNotExist())

        // issueFor 的第二个参数有默认值（ttlDays），Kotlin 在调用点会补齐它 ——
        // 只传 anyString() 会剩下一个未消费的 matcher，报 InvalidUseOfMatchers。
        verify(redeemCodes, never()).issueFor(anyString(), anyLong())
    }

    // ── 兑换 ─────────────────────────────────────────────────

    @Test
    fun `兑换有效码时签发凭证`() {
        `when`(redeemCodes.redeem("JG-ABCD-EFGH-JKMN")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(issuance.issueForOrder(ORDER)).thenReturn("v1.payload.sig")

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"JG-ABCD-EFGH-JKMN"}""")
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
                .content("""{"code":"JG-XXXX-XXXX-XXXX"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("CODE_INVALID"))

        verify(issuance, never()).issueForOrder(anyString())
    }

    @Test
    fun `签发失败时不返回成功`() {
        `when`(redeemCodes.redeem("JG-ABCD-EFGH-JKMN")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_PAID))
        `when`(issuance.issueForOrder(ORDER)).thenReturn(null)

        mvc.perform(
            post("/api/webpay/redeem")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"code":"JG-ABCD-EFGH-JKMN"}""")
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

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content("""{"token":"good"}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.status").value(PayOrder.STATUS_CREATED))
            .andExpect(jsonPath("$.data.credential").doesNotExist())

        verify(issuance, never()).issueForOrder(anyString())
    }

    @Test
    fun `已关闭订单不签发凭证`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(order(PayOrder.STATUS_CLOSED))

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content("""{"token":"good"}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.status").value(PayOrder.STATUS_CLOSED))
            .andExpect(jsonPath("$.data.credential").doesNotExist())

        verify(issuance, never()).issueForOrder(anyString())
    }

    @Test
    fun `订单不存在时不泄露内部细节`() {
        `when`(tokens.peekOrderNo("good")).thenReturn(ORDER)
        `when`(orders.find(ORDER)).thenReturn(null)

        mvc.perform(post("/api/webpay/result").contentType(MediaType.APPLICATION_JSON).content("""{"token":"good"}"""))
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
        amountFen = 399,
        status = status,
        createdAt = 0,
    )

    companion object {
        private const val PRODUCT = "pro_permanent"
        private const val ORDER = "20261126000000ABCDEF123456"
    }
}
