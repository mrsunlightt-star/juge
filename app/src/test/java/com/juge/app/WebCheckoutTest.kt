package com.juge.app

import android.content.Intent
import android.net.Uri
import com.juge.app.pay.PayApi
import com.juge.app.pay.WebCheckout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 网页付款后「浏览器 → App」这一段：深度链接解析与 token 兑换。
 *
 * 这两件事串起来就是「付完自动激活」的全部。它们各自的失败模式差异很大，
 * 所以分开断言：
 *
 * | 情形 | 期望 | 用户感受 |
 * |---|---|---|
 * | 不是本 App 的链接 | 忽略 | 无感 |
 * | 链接对但没 token | 忽略 | 无感 |
 * | token 有效 | 激活 | 付款即会员 |
 * | token 已用/过期 | 明确提示换凭据 | 不会白等 |
 * | 还没付款成功 | 提示稍等再开 | 知道钱可能还在路上 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27])
class WebCheckoutTest {

    private val validCredential = "v1." + "A".repeat(40) + "." + "B".repeat(40)

    /**
     * 测试用设备标识（43 字符 base64url，与真实值形状一致）。
     *
     * 所有 Dependencies 都显式注入它：真实实现要读 Context/SharedPreferences，
     * 而这些用例刻意传 context = null 来保持纯逻辑。设备标识是 2026-11-28
     * 新增的必填项（产品定位「一台设备」），不注入的话每次都会在
     * 「无法读取本机设备信息」处提前返回，测不到真正要测的分支。
     */
    private val testDevice = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"

    // ── 深度链接解析 ──────────────────────────────────────

    @Test
    fun `解析出 token`() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("juge://activate?token=abc123"))
        assertEquals("abc123", WebCheckout.extractToken(intent))
    }

    @Test
    fun `scheme 大小写不敏感`() {
        // 浏览器/系统在不同路径上可能改大小写，容忍它比严格匹配更实际
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("JUGE://activate?token=x"))
        assertEquals("x", WebCheckout.extractToken(intent))
    }

    @Test
    fun `别的 scheme 一律忽略`() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://puretxt.cn/activate?token=x"))
        assertNull(WebCheckout.extractToken(intent))
    }

    @Test
    fun `host 不对时忽略`() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("juge://other?token=x"))
        assertNull(WebCheckout.extractToken(intent))
    }

    @Test
    fun `没有 data 的 Intent 返回空`() {
        assertNull(WebCheckout.extractToken(Intent(Intent.ACTION_MAIN)))
        assertNull(WebCheckout.extractToken(null))
    }

    @Test
    fun `有 host 但没有 token 返回空`() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("juge://activate"))
        assertNull(WebCheckout.extractToken(intent))
    }

    @Test
    fun `空 token 返回空`() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("juge://activate?token="))
        assertNull(WebCheckout.extractToken(intent))
    }

    // ── 购买页地址 ────────────────────────────────────────

    @Test
    fun `购买页地址带 from 标记`() {
        // from=app 让结果页在付款成功后自动唤起 App，而不是展示激活码
        val url = WebCheckout.checkoutUrl("https://puretxt.cn")
        assertEquals("https://puretxt.cn/buy.html?from=app", url)
    }

    // ── token 兑换 ───────────────────────────────────────

    @Test
    fun `空 token 直接判失效不发请求`() = runBlocking {
        var called = false
        val deps = WebCheckout.Dependencies(
            deviceKey = { testDevice },
            redeem = { _, _ -> called = true; Result.failure(Exception()) },
            activate = { _, _ -> true },
        )
        val outcome = WebCheckout.redeemByToken(context = null, token = "", dependencies = deps)

        assertEquals(WebCheckout.Outcome.Expired, outcome)
        assertEquals(false, called)
    }

    @Test
    fun `有效 token 激活`() = runBlocking {
        var activatedWith: String? = null
        val deps = WebCheckout.Dependencies(
            deviceKey = { testDevice },
            redeem = { _, _ -> Result.success(WebCheckout.RedeemResult(validCredential)) },
            activate = { _, credential -> activatedWith = credential; true },
        )
        val outcome = WebCheckout.redeemByToken(context = null, token = "tok", dependencies = deps)

        assertEquals(WebCheckout.Outcome.Activated, outcome)
        assertEquals(validCredential, activatedWith)
    }

    @Test
    fun `尚未付款时给出可重试的结论`() = runBlocking {
        val deps = WebCheckout.Dependencies(
            deviceKey = { testDevice },
            redeem = { _, _ -> Result.failure(PayApi.ApiException("尚未收到付款确认", "NOT_PAID")) },
            activate = { _, _ -> true },
        )
        val outcome = WebCheckout.redeemByToken(context = null, token = "tok", dependencies = deps)

        // 用户可能在支付宝里还没点确认就切回来了。这是正常时序，不是错误。
        assertTrue("应可重试，实际 $outcome", outcome is WebCheckout.Outcome.Failed)
    }

    @Test
    fun `token 失效时提示换凭据`() = runBlocking {
        val deps = WebCheckout.Dependencies(
            deviceKey = { testDevice },
            redeem = { _, _ -> Result.failure(PayApi.ApiException("订单凭据已失效", "TOKEN_INVALID")) },
            activate = { _, _ -> true },
        )
        val outcome = WebCheckout.redeemByToken(context = null, token = "tok", dependencies = deps)

        assertEquals(WebCheckout.Outcome.Expired, outcome)
    }

    @Test
    fun `本地验签失败时引导联系客服`() = runBlocking {
        val deps = WebCheckout.Dependencies(
            deviceKey = { testDevice },
            redeem = { _, _ -> Result.success(WebCheckout.RedeemResult(validCredential)) },
            activate = { _, _ -> false },
        )
        val outcome = WebCheckout.redeemByToken(context = null, token = "tok", dependencies = deps)

        assertTrue(outcome is WebCheckout.Outcome.Failed)
        assertTrue(
            "重试无用的情形应引导联系客服",
            (outcome as WebCheckout.Outcome.Failed).message.contains("联系客服"),
        )
    }
}
