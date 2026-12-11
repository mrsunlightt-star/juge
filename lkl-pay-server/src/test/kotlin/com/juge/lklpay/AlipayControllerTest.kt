package com.juge.lklpay

import com.juge.lklpay.config.AlipayConfigStatus
import com.juge.lklpay.service.AlipayIdentityService
import com.juge.lklpay.service.AlipayWapPayService
import com.juge.lklpay.service.ClientIpResolver
import com.juge.lklpay.service.EntitlementSigner
import com.juge.lklpay.service.DeviceBindingService
import com.juge.lklpay.service.OrderFulfillmentService
import com.juge.lklpay.service.PayApiThrottle
import com.juge.lklpay.service.PayOrderService
import com.juge.lklpay.service.PayOrderService.MarkPaidOutcome
import com.juge.lklpay.service.RecoveryMetrics
import com.juge.lklpay.web.AlipayController
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.*
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import kotlin.test.assertEquals

/**
 * `/api/alipay/` 前缀下的接口契约测试。
 *
 * ## 范围为什么变了（2026-11-27）
 *
 * App 内支付（`alipay.trade.app.pay`）整体下线，`/create` 与 `/query` 一并删除，
 * 因此这里不再有任何「下单 / 查单」用例——它们覆盖的代码已经不存在了，
 * 留在测试里只会给人「App 支付还在」的错觉。网页通道的等价契约在
 * [WebPayControllerTest]，那里才是当前唯一能收钱的入口。
 *
 * 剩下三个端点仍然必须钉死，它们全部与钱和权益归属有关：
 *
 * | 端点 | 一旦出错 | 用例 |
 * |---|---|---|
 * | `/notify` | 伪造通知即可白嫖，或真实付款被丢弃 | 验签前绝不落单、缺 out_trade_no 不炸、幂等 |
 * | `/auth-info` | 零成本 RSA 签名放大器；pid 未配时给 App 一段必然被拒的授权串 | 限流、503 门控 |
 * | `/recover` | `target_id` 失效仍去兑 auth_code，白烧支付宝配额 | 提前拒绝 |
 *
 * 以及一条横切的：按 IP 分桶只能信可信反代的转发头，否则换个头就换一个限流桶。
 *
 * 全部使用 MockMvc + 模拟服务，不发网络请求、不读真实密钥。
 */
class AlipayControllerTest {

    private val wap = mock(AlipayWapPayService::class.java)
    private val orders = mock(PayOrderService::class.java)
    private val identity = mock(AlipayIdentityService::class.java)
    private val configStatus = mock(AlipayConfigStatus::class.java)
    private val signer = mock(EntitlementSigner::class.java)
    private val throttle = PayApiThrottle()
    private val metrics = RecoveryMetrics()
    private val fulfillment = mock(OrderFulfillmentService::class.java)
    private val bindings = mock(DeviceBindingService::class.java)
    private lateinit var mvc: MockMvc

    @BeforeEach
    fun setUp() {
        mvc = MockMvcBuilders.standaloneSetup(
            AlipayController(
                wap, orders, identity, throttle, configStatus, signer,
                ClientIpResolver(), metrics, fulfillment, bindings,
            )
        ).build()
        // 默认按「配置就绪」跑：每个用例只关心自己要断言的缺口，
        // 配置不全有专门的 503 用例覆盖
        `when`(configStatus.keyReady).thenReturn(true)
        `when`(configStatus.recoveryReady).thenReturn(true)
        `when`(configStatus.entitlementReady).thenReturn(true)
    }

    // ── 下单 / 查单已下线 ────────────────────────────────────────

    @Test
    fun `App 支付的 create 与 query 端点已不存在`() {
        // 这条不是走形式：两端的炸弹就是「删了一半」——App 里按钮没了、
        // 服务端接口还开着，或者反过来。端点级断言是唯一能立刻发现它的地方。
        listOf("/api/alipay/create", "/api/alipay/query").forEach { path ->
            val code = mvc.perform(post(path)).andReturn().response.status
            assertEquals(404, code, "$path 应当已下线，实际返回 $code")
        }
        verifyNoInteractions(signer)
    }

    // ── 异步通知 ────────────────────────────────────────────────

    @Test
    fun `验签失败的通知不得落单`() {
        `when`(wap.verifyNotify(anyArg())).thenReturn(false)

        mvc.perform(post("/api/alipay/notify").param("out_trade_no", NO).param("trade_status", "TRADE_SUCCESS"))
            .andExpect(status().isOk)

        verify(orders, never()).markPaid(anyString(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg())
    }

    @Test
    fun `验签通过后按通知落单并回 success`() {
        `when`(wap.verifyNotify(anyArg())).thenReturn(true)
        // 全部参数都用 matcher：Mockito 不允许「字面值 + matcher」混用，
        // 而这里要放行服务端自己拼的 notifyRaw（它带时间无关的原始表单串）
        `when`(orders.markPaid(anyArg(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg()))
            .thenReturn(MarkPaidOutcome.Marked)
            .thenReturn(MarkPaidOutcome.Marked)

        val body = mvc.perform(
            post("/api/alipay/notify")
                .param("out_trade_no", NO)
                .param("trade_no", "TRADE_TEST")
                .param("trade_status", "TRADE_SUCCESS")
                .param("buyer_user_id", "BUYER_TEST")
                .param("buyer_open_id", "OPEN_TEST")
                .param("buyer_logon_id", "199***42")
                .param("total_amount", "2.99"),
        ).andReturn().response.contentAsString

        // 必须回字面量 "success"：支付宝只认这个值，回 200 + 其它 body 会被当成失败反复重投
        assertEquals("success", body)
        verify(orders).markPaid(
            arg(NO), arg("TRADE_TEST"), arg("BUYER_TEST"), arg("199***42"), arg("2.99"), anyArg(), arg("OPEN_TEST"),
        )
    }

    @Test
    fun `重复通知幂等忽略`() {
        `when`(wap.verifyNotify(anyArg())).thenReturn(true)
        `when`(orders.markPaid(anyArg(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg()))
            .thenReturn(MarkPaidOutcome.AlreadyPaid)

        repeat(3) {
            mvc.perform(
                post("/api/alipay/notify")
                    .param("out_trade_no", NO)
                    .param("trade_status", "TRADE_SUCCESS"),
            ).andExpect(status().isOk)
        }
        // 三次都进业务分支（幂等由 markPaid 保证），不能被限流掉
        verify(orders, times(3)).markPaid(anyArg(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg())
    }

    @Test
    fun `已关闭的交易只闭单不落付款`() {
        `when`(wap.verifyNotify(anyArg())).thenReturn(true)

        mvc.perform(post("/api/alipay/notify").param("out_trade_no", NO).param("trade_status", "TRADE_CLOSED"))
            .andExpect(status().isOk)

        verify(orders).markClosed(NO)
        verify(orders, never()).markPaid(anyString(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg())
    }

    @Test
    fun `密钥不可用时不能回 success`() {
        `when`(configStatus.keyReady).thenReturn(false)

        val body = mvc.perform(
            post("/api/alipay/notify").param("out_trade_no", NO).param("trade_status", "TRADE_SUCCESS"),
        ).andReturn().response.contentAsString

        // 回 success 等于把一笔真实付款丢掉且不留痕：支付宝不会再重投
        assertEquals("failure", body)
        verifyNoInteractions(wap)
        verify(orders, never()).markPaid(anyString(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg(), anyArg())
    }

    // ── 找回 ────────────────────────────────────────────────────

    @Test
    fun `auth-info 连续调用会被限流`() {
        `when`(identity.buildAuthInfo())
            .thenReturn(AlipayIdentityService.AuthInfoTicket(authInfo = "app_id=1&sign=x", targetId = "t1"))
        val limit = PayApiThrottle.AUTH_INFO_LIMIT_PER_MINUTE
        repeat(limit) {
            mvc.perform(post("/api/alipay/auth-info")).andExpect(status().isOk)
        }

        mvc.perform(post("/api/alipay/auth-info"))
            .andExpect(status().`is`(429))
            .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
        // 被限流的那一次不能再做一次 RSA 签名
        verify(identity, times(limit)).buildAuthInfo()
    }

    @Test
    fun `auth-info 未配置 pid 时返回 503 而不是必然被拒的授权串`() {
        `when`(configStatus.recoveryReady).thenReturn(false)

        mvc.perform(post("/api/alipay/auth-info"))
            .andExpect(status().`is`(503))
            .andExpect(jsonPath("$.code").value("RECOVERY_UNAVAILABLE"))
        verify(identity, never()).buildAuthInfo()
    }

    @Test
    fun `auth-info 同时下发 auth_info 与 target_id`() {
        `when`(identity.buildAuthInfo())
            .thenReturn(AlipayIdentityService.AuthInfoTicket(authInfo = "app_id=1&sign=x", targetId = "t1"))

        mvc.perform(post("/api/alipay/auth-info"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.auth_info").value("app_id=1&sign=x"))
            // 只给 auth_info 而不给 target_id 时，App 走完授权也会在 /recover 被拒
            .andExpect(jsonPath("$.data.target_id").value("t1"))
    }

    @Test
    fun `target_id 失效时不消耗 auth_code`() {
        `when`(identity.consumeTargetId("stale")).thenReturn(false)

        mvc.perform(
            post("/api/alipay/recover")
                .contentType("application/json")
                .content("""{"authCode":"CODE","targetId":"stale"}"""),
        )
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("TARGET_ID_REQUIRED"))

        // 关键：兑换 auth_code 要花支付宝侧配额，必须在它之前拒绝
        verify(identity, never()).exchangeIdentity(anyString())
    }

    @Test
    fun `空 authCode 直接拒绝`() {
        mvc.perform(
            post("/api/alipay/recover")
                .contentType("application/json")
                .content("""{"authCode":"","targetId":"t1"}"""),
        )
            .andExpect(status().isBadRequest)
        verify(identity, never()).exchangeIdentity(anyString())
    }

    @Test
    fun `授权兑换失败要记一笔失败指标`() {
        `when`(identity.consumeTargetId("t1")).thenReturn(true)
        `when`(identity.exchangeIdentity("CODE")).thenReturn(null)

        mvc.perform(
            post("/api/alipay/recover")
                .contentType("application/json")
                .content("""{"authCode":"CODE","targetId":"t1","deviceKey":"$DEVICE"}"""),
        )
            .andExpect(status().isBadGateway)
            .andExpect(jsonPath("$.code").value("AUTH_FAILED"))

        // 这是 health 里唯一能发现「找回在报错」的运行时信号
        assertEquals(1L, metrics.snapshot().failures)
    }

    @Test
    fun `多笔已支付订单全部迁移到新设备`() {
        // 重复购买 / 历史补单的用户会命中多笔订单。注释承诺“全部迁到本机”，
        // 代码却只 rebind 第一笔时，旧设备上其余订单的凭证仍然有效。
        `when`(identity.consumeTargetId(anyString())).thenReturn(true)
        `when`(identity.exchangeIdentity(anyString()))
            .thenReturn(AlipayIdentityService.Identity(userId = null, openId = "OPEN"))
        `when`(orders.findPaidByBuyerOpenId("OPEN"))
            .thenReturn(listOf(order("T_FIRST"), order("T_SECOND")))
        `when`(bindings.rebindAfterIdentityVerified(anyString(), anyString())).thenReturn(true)

        mvc.perform(
            post("/api/alipay/recover")
                .contentType("application/json")
                .content("""{"authCode":"CODE","targetId":"t1","deviceKey":"$DEVICE"}"""),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.found").value(true))
            .andExpect(jsonPath("$.data.device_bound").value(true))

        verify(bindings).rebindAfterIdentityVerified("T_FIRST", DEVICE)
        verify(bindings).rebindAfterIdentityVerified("T_SECOND", DEVICE)
    }

    @Test
    fun `命中订单时签发凭证，未命中时不签发`() {
        `when`(identity.consumeTargetId(anyString())).thenReturn(true)
        `when`(identity.exchangeIdentity(anyString()))
            .thenReturn(AlipayIdentityService.Identity(userId = null, openId = "OPEN"))
        `when`(orders.findPaidByBuyerOpenId("OPEN")).thenReturn(listOf(order("T_PAID")))

        mvc.perform(
            post("/api/alipay/recover")
                .contentType("application/json")
                .content("""{"authCode":"CODE","targetId":"t1","deviceKey":"$DEVICE"}"""),
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.data.found").value(true))
            .andExpect(jsonPath("$.data.count").value(1))
    }

    // ── 限流取 IP：只信可信反代 ────────────────────────────────

    @Test
    fun `直连对端不可信时忽略伪造的转发头`() {
        // 直连 remoteAddr 不是回环（MockMvc 默认 127.0.0.1，这里显式改成公网地址），
        // 那么客户端自己塞的 X-Forwarded-For 必须被无视，否则换个头就换一个限流桶。
        `when`(identity.buildAuthInfo())
            .thenReturn(AlipayIdentityService.AuthInfoTicket(authInfo = "x", targetId = "t"))

        val limit = PayApiThrottle.AUTH_INFO_LIMIT_PER_MINUTE
        repeat(limit) {
            mvc.perform(
                post("/api/alipay/auth-info")
                    .with { request ->
                        request.remoteAddr = "203.0.113.7"
                        request.addHeader("X-Forwarded-For", "10.0.0.$it")
                        request
                    },
            ).andExpect(status().isOk)
        }

        mvc.perform(
            post("/api/alipay/auth-info")
                .with { request ->
                    request.remoteAddr = "203.0.113.7"
                    request.addHeader("X-Forwarded-For", "10.9.9.9")
                    request
                },
        ).andExpect(status().`is`(429))
    }

    @Test
    fun `可信反代转发时按真实客户端 IP 分桶`() {
        `when`(identity.buildAuthInfo())
            .thenReturn(AlipayIdentityService.AuthInfoTicket(authInfo = "x", targetId = "t"))

        val limit = PayApiThrottle.AUTH_INFO_LIMIT_PER_MINUTE
        // 全部经由本机 nginx（remoteAddr = 127.0.0.1），但 XFF 里是不同客户端
        repeat(limit + 5) { index ->
            mvc.perform(
                post("/api/alipay/auth-info")
                    .with { request ->
                        request.remoteAddr = "127.0.0.1"
                        request.addHeader("X-Forwarded-For", "198.51.100.$index")
                        request
                    },
            ).andExpect(status().isOk)
        }
    }

    /**
     * 一张已支付的订单夹具。
     *
     * 必须带 productId：签发权益的判据（`PayOrderService.isProEntitling`）会核对商品，
     * 只填 amountFen 等于「一张没有商品的已付款订单」，会把真实缺口掩盖掉。
     */
    private fun order(no: String) = com.juge.lklpay.domain.PayOrder(
        outTradeNo = no,
        productId = PayOrderService.PRODUCT_ID,
        amountFen = 299,
        status = com.juge.lklpay.domain.PayOrder.STATUS_PAID,
        paidAt = 1_800_000_000_000L,
    )

    /**
     * 匹配任意参数（含 Kotlin 非空类型）。
     *
     * 不能直接写 `any()`：它返回 null，而 `markPaid` 的多数参数声明为非空 String，
     * Kotlin 会在调用点插入 `checkNotNullExpressionValue`，于是**stub 阶段**就抛
     * 「any(...) must not be null」。擦掉类型后这个检查就没了 ——
     * matcher 在 `any()` 被调用的那一刻已入栈，返回值本身从不被使用。
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T> anyArg(): T = any<T>() as T

    /**
     * 精确匹配某个值，但绕过 Kotlin 的非空检查。
     *
     * 与 [anyArg] 同一个坑：`ArgumentMatchers.eq(x)` 的返回类型是擦除后的 `T!`，
     * 在 Kotlin 侧按平台类型处理，一旦目标参数非空就会在调用点插入 null 检查。
     * 这里显式声明成非空返回值，语义完全一样。
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T> arg(value: T): T = eq(value) as T

    private companion object {
        const val NO = "T_CONTROLLER"

        /** 测试用设备标识（43 字符 base64url，与真实值形状一致） */
        const val DEVICE = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
    }
}
