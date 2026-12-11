package com.juge.app

import com.juge.app.pay.PayApi
import com.juge.app.pay.WebPurchaseRedeem
import com.juge.app.pay.WebPurchaseRedeem.Outcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网页购买后的兑换（[WebPurchaseRedeem]）。
 *
 * ## 测的是「失败要分得清」
 *
 * 成功路径只有一条，失败有四种，而它们的**应对方式完全不同**：
 *
 * | 情形 | 用户该做什么 |
 * |---|---|
 * | 格式不对（手误） | 重新复制，不用等网络 |
 * | 服务端说无效/已用/过期 | 核对，或联系客服 |
 * | 网络/限流 | 稍后重试 |
 * | 服务端给凭证但本地验签不过 | **重试无用**，要联系客服或更新版本 |
 *
 * 最后一条混进「请重试」的话，用户会无限重试一个永远不会成功的操作 ——
 * 这比直接报错更伤。所以这些用例断言的是**分类**，不是文案。
 *
 * ## 为什么不用 Mockito
 *
 * 与仓库里其余 App 测试一致：走 Robolectric + 真实依赖对象，
 * 只把「网络」这一层换成闭包。本类甚至不需要 Robolectric ——
 * [WebPurchaseRedeem.Dependencies] 的设计本来就允许纯 JVM 注入。
 */
class WebPurchaseRedeemTest {

    /** 形状合法的最小凭证：`v1.<40 位>.<40 位>` */
    private val validCredential = "v1." + "A".repeat(40) + "." + "B".repeat(40)

    /**
     * 测试用设备标识。真实实现读 Context/SharedPreferences，而这些用例走
     * context = null 的纯逻辑路径，所以显式注入 —— 不注入会在
     * 「无法读取本机设备信息」处提前返回，掩盖真正要断言的分支。
     */
    private val testDevice = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"

    // ── 形状校验：不发网络请求的那一层 ──────────────────────

    @Test
    fun `空输入被判为格式错误`() {
        assertEquals("请输入购买后拿到的激活码", WebPurchaseRedeem.validateShape(""))
        assertEquals("请输入购买后拿到的激活码", WebPurchaseRedeem.validateShape("   "))
    }

    @Test
    fun `段数不对被判为格式错误`() {
        // 常见手误：只复制了前两段
        assertTrue(WebPurchaseRedeem.validateShape("v1.only-two-parts") != null)
        // 多粘了一段
        assertTrue(WebPurchaseRedeem.validateShape("a.b.c.d") != null)
    }

    @Test
    fun `版本前缀不认时明确提示更新`() {
        val msg = WebPurchaseRedeem.validateShape("v2." + "A".repeat(40) + "." + "B".repeat(40))
        assertTrue("应提示版本问题，实际：$msg", msg != null && msg.contains("版本"))
    }

    @Test
    fun `含非法字符被判为格式错误`() {
        val bad = "v1." + "A".repeat(39) + "!" + "." + "B".repeat(40)
        assertTrue(WebPurchaseRedeem.validateShape(bad) != null)
    }

    @Test
    fun `粘了一半被判为不完整`() {
        assertTrue(WebPurchaseRedeem.validateShape("v1.short.short") != null)
    }

    @Test
    fun `合法凭证通过形状校验`() {
        assertNull(WebPurchaseRedeem.validateShape(validCredential))
    }

    // ── 归一化 ────────────────────────────────────────────

    @Test
    fun `空格与零宽字符被去掉`() {
        // 从微信/QQ 聊天窗口粘过来常带这些东西
        assertEquals(
            validCredential,
            WebPurchaseRedeem.normalize("  $validCredential\u200B\n"),
        )
    }

    @Test
    fun `格式错误时完全不发网络请求`() = runBlocking {
        var networkCalled = false
        val deps = WebPurchaseRedeem.Dependencies(
            deviceKey = { testDevice },
            // 这些用例测的是「服务端结论的分派」，凭证本身用一个格式合法的假串；
            // 本地验签单独在下方用例里覆盖，这里统一放行。
            verifyLocal = { _, _ -> true },
            redeem = { _, _ -> networkCalled = true; Result.failure(Exception("不该被调用")) },
            activate = { _, _, _ -> true },
        )

        val outcome = WebPurchaseRedeem.redeem(context = null, rawCode = "not-a-code", dependencies = deps)

        assertTrue(outcome is Outcome.Malformed)
        assertEquals("格式错误不该浪费一次网络往返", false, networkCalled)
    }

    // ── 服务端结论的分派 ───────────────────────────────────

    @Test
    fun `服务端返回凭证时激活`() = runBlocking {
        var activatedWith: String? = null
        val deps = WebPurchaseRedeem.Dependencies(
            deviceKey = { testDevice },
            // 这些用例测的是「服务端结论的分派」，凭证本身用一个格式合法的假串；
            // 本地验签单独在下方用例里覆盖，这里统一放行。
            verifyLocal = { _, _ -> true },
            redeem = { _, _ ->
                Result.success(WebPurchaseRedeem.RedeemResult(validCredential, 1_700_000_000_000L))
            },
            activate = { _, credential, _ -> activatedWith = credential; true },
        )

        val outcome = WebPurchaseRedeem.redeem(context = null, rawCode = validCredential, dependencies = deps)

        assertTrue("应激活成功，实际 $outcome", outcome is Outcome.Activated)
        assertEquals(validCredential, activatedWith)
    }

    @Test
    fun `服务端拒绝时归为 Rejected`() = runBlocking {
        val deps = WebPurchaseRedeem.Dependencies(
            deviceKey = { testDevice },
            // 这些用例测的是「服务端结论的分派」，凭证本身用一个格式合法的假串；
            // 本地验签单独在下方用例里覆盖，这里统一放行。
            verifyLocal = { _, _ -> true },
            redeem = { _, _ ->
                Result.failure(PayApi.ApiException("凭证无效、已被使用或已过期", "CODE_INVALID"))
            },
            activate = { _, _, _ -> true },
        )

        val outcome = WebPurchaseRedeem.redeem(context = null, rawCode = validCredential, dependencies = deps)

        // 关键：这是「码不对」，不是「网络不好」。归为 Failed 会让界面提示「请重试」，
        // 而重试一百次也不会成功。
        assertTrue("应归为 Rejected，实际 $outcome", outcome is Outcome.Rejected)
        assertEquals("凭证无效、已被使用或已过期", (outcome as Outcome.Rejected).message)
    }

    @Test
    fun `限流归为可重试的 Failed`() = runBlocking {
        val deps = WebPurchaseRedeem.Dependencies(
            deviceKey = { testDevice },
            // 这些用例测的是「服务端结论的分派」，凭证本身用一个格式合法的假串；
            // 本地验签单独在下方用例里覆盖，这里统一放行。
            verifyLocal = { _, _ -> true },
            redeem = { _, _ -> Result.failure(PayApi.ApiException("操作过于频繁，请稍后再试", "RATE_LIMITED")) },
            activate = { _, _, _ -> true },
        )

        val outcome = WebPurchaseRedeem.redeem(context = null, rawCode = validCredential, dependencies = deps)

        assertTrue("限流应可重试，实际 $outcome", outcome is Outcome.Failed)
    }

    @Test
    fun `本地验签失败时引导联系客服而不是重试`() = runBlocking {
        val deps = WebPurchaseRedeem.Dependencies(
            deviceKey = { testDevice },
            // 这些用例测的是「服务端结论的分派」，凭证本身用一个格式合法的假串；
            // 本地验签单独在下方用例里覆盖，这里统一放行。
            verifyLocal = { _, _ -> true },
            redeem = { _, _ -> Result.success(WebPurchaseRedeem.RedeemResult(validCredential, null)) },
            // 服务端签了，但本地公钥验不过 —— 两端密钥不一致
            activate = { _, _, _ -> false },
        )

        val outcome = WebPurchaseRedeem.redeem(context = null, rawCode = validCredential, dependencies = deps)

        assertTrue(outcome is Outcome.Failed)
        val message = (outcome as Outcome.Failed).message
        assertTrue("重试无用的情形应引导联系客服，实际：$message", message.contains("联系客服"))
    }

    @Test
    fun `兑换码形态的输入必须放行而不是判成格式错误`() {
        // 这条曾经写反过：当初断言「兑换码应被判为格式错误」，于是
        // 弹窗提示用户输入 JG-XXXX 样式的码，用户照着输了，客户端却在本地
        // 用「应为 v1.xxxx.yyyy 三段」把请求挡回去 —— 一次网络请求都没发出。
        // 服务端 /api/webpay/redeem 本来就接受 16 位码，客户端却先把门关了。
        // 2026-11-26 真机首单：用户已付款 ¥3.99，卡在激活这一步。
        //
        // 正确语义：两种形态都放行，有效性交给服务端（码）与验签（凭证）。
        assertNull("带连字符的 16 位码应放行", WebPurchaseRedeem.validateShape("WCHX-CWTY-3CN4-HK6Y"))
        assertNull("不带连字符的 16 位码应放行", WebPurchaseRedeem.validateShape("WCHXCWTY3CN4HK6Y"))
        assertNull("小写应放行（服务端会大写归一）", WebPurchaseRedeem.validateShape("wchx-cwty-3cn4-hk6y"))
        // 服务端会把全角连字符/破折号/下划线归一成 '-'；客户端形状校验也必须同步，
        // 否则这些“看起来像码”的输入会在本地被挡下，连一次请求都发不出。
        assertNull("全角连字符应放行", WebPurchaseRedeem.validateShape("WCHX－CWTY－3CN4－HK6Y"))
        assertNull("破折号/下划线应放行", WebPurchaseRedeem.validateShape("WCHX—CWTY_3CN4—HK6Y"))
        // 注意：服务端签发的是 16 位、**不带** JG- 前缀的码（如 WCHX-CWTY-3CN4-HK6Y）。
        // 早期文档里的 JG-XXXX-XXXX-XXXX-XXXX 是个错误假设 —— 那是 18 位，
        // 去掉前缀只剩 14 位，本来就不会被签发。这里不把它当作合法样例。
    }

    @Test
    fun `明显不是兑换码也不是凭证的输入仍然被挡住`() {
        // 放宽判据不等于不判：长度不对、字符集越界、混入奇怪符号的仍应在本地挡住，
        // 省一次往返，也给用户一句能照着改的提示。
        assertNotNull("太短", WebPurchaseRedeem.validateShape("12345"))
        assertNotNull("整句中文不是码", WebPurchaseRedeem.validateShape("hello world this is not a code"))
        // 含 0/O/1/I/L 的 16 位串不算兑换码（服务端字符集刻意排除了它们），
        // 也不是三段式凭证 —— 应被挡下。
        assertNotNull("含易混字形 0/1/L/O 的串不是兑换码", WebPurchaseRedeem.validateShape("0000-1111-LLLL-OOOO"))
    }

    @Test
    fun `兑换码会被原样提交给服务端兑换`() = runBlocking {
        // 放行之后必须真的把码发出去，否则「放行」只是把错误推迟到下一步。
        var submitted: String? = null
        val deps = WebPurchaseRedeem.Dependencies(
            deviceKey = { testDevice },
            // 兑换码不是签名凭证，不能走完整凭证的本地验签分支。
            verifyLocal = { _, _ -> throw AssertionError("兑换码不应做本地凭证验签") },
            redeem = { code, _ ->
                submitted = code
                Result.success(WebPurchaseRedeem.RedeemResult(validCredential, 1L))
            },
            activate = { _, _, _ -> true },
        )

        val outcome = WebPurchaseRedeem.redeem(context = null, rawCode = "WCHX-CWTY-3CN4-HK6Y", dependencies = deps)

        assertEquals(Outcome.Activated, outcome)
        assertEquals("兑换码应原样提交，不应在客户端变形", "WCHX-CWTY-3CN4-HK6Y", submitted)
    }

    @Test
    fun `完整凭证本地验签不通过时不发网络请求`() = runBlocking {
        // 伪造的凭证、或者从别人那里复制来的凭证（设备不符），本地就应该挡住。
        // 这不是安全边界（服务端还会验一次），但能省一次网络往返并给出准确提示。
        var networkCalled = false
        val deps = WebPurchaseRedeem.Dependencies(
            deviceKey = { testDevice },
            verifyLocal = { _, _ -> false },
            redeem = { _, _ -> networkCalled = true; Result.success(WebPurchaseRedeem.RedeemResult(validCredential, 1L)) },
            activate = { _, _, _ -> true },
        )

        val outcome = WebPurchaseRedeem.redeem(context = null, rawCode = validCredential, dependencies = deps)

        assertTrue("应归为 Rejected，实际 $outcome", outcome is Outcome.Rejected)
        assertTrue((outcome as Outcome.Rejected).message.contains("不属于当前设备"))
        assertEquals("本地验签失败不该发网络请求", false, networkCalled)
    }

    @Test
    fun `完整凭证本地通过后仍要服务端确认退款状态`() = runBlocking {
        // 本地验签只能证明「凭证是真的、是本机的」，不能证明「没退款」。
        // 所以本地通过后必须继续提交服务端；服务端说退款，就不能激活。
        var serverCalled = false
        var activated = false
        val deps = WebPurchaseRedeem.Dependencies(
            deviceKey = { testDevice },
            verifyLocal = { _, _ -> true },
            redeem = { _, _ ->
                serverCalled = true
                Result.failure(PayApi.ApiException("这笔订单已退款，无法激活会员", "ORDER_REFUNDED"))
            },
            activate = { _, _, _ -> activated = true; true },
        )

        val outcome = WebPurchaseRedeem.redeem(context = null, rawCode = validCredential, dependencies = deps)

        assertTrue(serverCalled)
        assertTrue("退款是终态，不应落盘激活", !activated)
        assertTrue("应把服务端的退款结论原样交给界面", outcome is Outcome.Rejected)
        assertTrue((outcome as Outcome.Rejected).message.contains("退款"))
    }
}
