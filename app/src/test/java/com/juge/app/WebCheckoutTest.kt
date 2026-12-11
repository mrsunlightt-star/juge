package com.juge.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.juge.app.data.DeviceIdentity
import com.juge.app.pay.PayApi
import com.juge.app.pay.WebCheckout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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

    @Test
    fun `购买页地址带本机设备标识哈希`() {
        // 结果页在浏览器里拿不到设备标识；购买页把 dk 带过去，下单时存到订单，
        // 结果页才能签出绑定本机的完整凭证（自动回跳失败时复制粘贴用）。
        DeviceIdentity.testDeviceKeyOverride = "D".repeat(43)
        try {
            val url = WebCheckout.checkoutUrl(RuntimeEnvironment.getApplication(), "https://puretxt.cn")
            assertEquals(
                "https://puretxt.cn/buy.html?from=app&dk=" + "D".repeat(43),
                url,
            )
        } finally {
            DeviceIdentity.testDeviceKeyOverride = null
        }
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

        // 用户可能在支付宝里还没点确认就切回来了。这是正常时序，不是错误，
        // 必须落到 NotPaidYet 这一类：界面靠它把人领去结果页重查，而不是报「激活失败」。
        assertEquals(WebCheckout.Outcome.NotPaidYet, outcome)
    }

    @Test
    fun `已退款订单不可激活`() = runBlocking {
        val deps = WebCheckout.Dependencies(
            deviceKey = { testDevice },
            redeem = { _, _ ->
                Result.failure(PayApi.ApiException("订单已退款", WebCheckout.CODE_ORDER_REFUNDED))
            },
            activate = { _, _ -> true },
        )
        val outcome = WebCheckout.redeemByToken(context = null, token = "tok", dependencies = deps)

        assertTrue(outcome is WebCheckout.Outcome.Failed)
        assertEquals("这笔订单已退款，无法激活会员", (outcome as WebCheckout.Outcome.Failed).message)
    }

    @Test
    fun `订单已关闭时归为终态而不是可重试`() = runBlocking {
        val deps = WebCheckout.Dependencies(
            deviceKey = { testDevice },
            redeem = { _, _ ->
                Result.failure(PayApi.ApiException("订单未支付或已关闭", WebCheckout.CODE_ORDER_CLOSED))
            },
            activate = { _, _ -> true },
        )
        val outcome = WebCheckout.redeemByToken(context = null, token = "tok", dependencies = deps)

        // CLOSED 是终态：界面不能再提示“稍后重试”，否则用户会对着一个
        // 永远不会变成 PAID 的订单反复刷新。
        assertEquals(WebCheckout.Outcome.Closed, outcome)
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
    fun `是否失效只看错误码，不看文案里有没有失效二字`() = runBlocking {
        // 文案里带「失效」但错误码是别的：不能被判成 Expired（那会让界面让用户去换凭据）
        val notExpired = WebCheckout.redeemByToken(
            context = null,
            token = "tok",
            dependencies = WebCheckout.Dependencies(
                deviceKey = { testDevice },
                redeem = { _, _ -> Result.failure(PayApi.ApiException("兑换码已失效，请重新签发", "CODE_INVALID")) },
                activate = { _, _ -> true },
            ),
        )
        assertTrue(notExpired is WebCheckout.Outcome.Failed)

        // 文案一个字没提失效，但服务端回的是 410 的错误码：就是 token 不能用了
        val expired = WebCheckout.redeemByToken(
            context = null,
            token = "tok",
            dependencies = WebCheckout.Dependencies(
                deviceKey = { testDevice },
                redeem = { _, _ -> Result.failure(PayApi.ApiException("请换个方式继续", "TOKEN_INVALID")) },
                activate = { _, _ -> true },
            ),
        )
        assertEquals(WebCheckout.Outcome.Expired, expired)
    }

    @Test
    fun `网络异常等非接口错误归为失败并带默认文案`() = runBlocking {
        val outcome = WebCheckout.redeemByToken(
            context = null,
            token = "tok",
            dependencies = WebCheckout.Dependencies(
                deviceKey = { testDevice },
                redeem = { _, _ -> Result.failure(java.io.IOException("connection reset")) },
                activate = { _, _ -> true },
            ),
        )
        assertTrue(outcome is WebCheckout.Outcome.Failed)
        assertEquals("激活失败，请稍后重试", (outcome as WebCheckout.Outcome.Failed).message)
    }

    // ── 重建 Activity 时不重放 token ─────────────────────────

    @Test
    fun `首次创建时从启动 Intent 取 token`() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("juge://activate?token=abc123"))
        assertEquals("abc123", WebCheckout.pendingToken(intent, null))
    }

    @Test
    fun `重建时不再从 Intent 取已兑换过的 token`() {
        // Activity 重建时系统会把同一个启动 Intent 原样再送进来。
        val sameIntent = Intent(Intent.ACTION_VIEW, Uri.parse("juge://activate?token=used-one"))
        // 兑换一结束调用方就清空待兑换的 token，所以存进状态的是 null
        val consumed = Bundle().apply { putString(WebCheckout.STATE_PENDING_TOKEN, null) }

        assertNull(WebCheckout.pendingToken(sameIntent, consumed))
    }

    @Test
    fun `重建时尚未兑换完的 token 原样带回`() {
        // 进程在兑换途中被杀：回来要接着兑换，而且认的是状态里那一枚，
        // 不是 Intent 里的（运行中浏览器可能又唤起过一次，Intent 与状态不一定同步）
        val staleIntent = Intent(Intent.ACTION_VIEW, Uri.parse("juge://activate?token=older"))
        val inFlight = Bundle().apply { putString(WebCheckout.STATE_PENDING_TOKEN, "newer") }

        assertEquals("newer", WebCheckout.pendingToken(staleIntent, inFlight))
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
