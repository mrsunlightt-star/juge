package com.juge.app

import com.juge.app.data.DeviceIdentity
import com.juge.app.data.EntitlementVerifier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 「一台设备」授权模型的客户端一侧（2026-11-28）。
 *
 * ## 这条策略在客户端落地的位置
 *
 * 凭证 payload 里有 `deviceKeyHash`，验签通过后必须再比对本机标识。
 * 只验签不比对的后果就是产品承诺落空：一份凭证复制到第二台设备照样能用，
 * 而 UI 上写着「激活后绑定本机」。
 *
 * ## 为什么不依赖 Robolectric
 *
 * [DeviceIdentity] 提供了 [DeviceIdentity.testDeviceKeyOverride] 注入点，
 * [EntitlementVerifier] 的验签是纯 JVM 密码学。这套用例因此是普通 JUnit，
 * 跑得快，也能精确定位「是验签失败还是设备不匹配」。
 */
// TestEntitlements 用 android.util.Base64 做编解码，那个类在纯 JVM 单测里是空壳
// （方法返回 null），所以这里必须跑在 Robolectric 下。Robolectric 提供的是
// 真实的 Base64 实现，而本用例要验的密码学逻辑（Signature/KeyFactory）走的是
// JDK 自带实现，两者都真实。
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27])
class DeviceBindingClientTest {

    private val deviceA = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
    private val deviceB = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"

    @Before
    fun setUp() {
        TestEntitlements.installTestPublicKey()
    }

    @After
    fun tearDown() {
        TestEntitlements.clearTestPublicKey()
        TestEntitlements.clearTestDevice()
    }

    @Test
    fun `凭证属于本机时验签通过`() {
        val credential = TestEntitlements.sign(deviceKeyHash = deviceA)
        val entitlement = EntitlementVerifier.verifyForThisDevice(credential, deviceA)

        assertNotNull("同一台设备的凭证必须放行", entitlement)
        assertEquals(deviceA, entitlement!!.deviceKeyHash)
    }

    @Test
    fun `凭证属于别的设备时拒绝`() {
        // 这正是「把凭证复制到第二台设备」的场景：签名完全合法，但不该给用。
        val credential = TestEntitlements.sign(deviceKeyHash = deviceA)

        assertNull(
            "属于 A 的凭证不能在 B 上放行",
            EntitlementVerifier.verifyForThisDevice(credential, deviceB),
        )
        // 但纯验签仍然应该通过 —— 两件事必须能分开排查
        assertNotNull("verify 只回答「是不是服务端签的」，与设备无关", EntitlementVerifier.verify(credential))
    }

    @Test
    fun `老凭证没有设备字段时拒绝`() {
        // 政策上线前签发的凭证没有 deviceKeyHash。按「不匹配」处理：
        // 它们必须重走一次找回才能落到设备上。
        val credential = TestEntitlements.sign(deviceKeyHash = "")

        assertNull(
            "无设备字段的老凭证不放行（需重走找回）",
            EntitlementVerifier.verifyForThisDevice(credential, deviceA),
        )
    }

    @Test
    fun `本机标识取不到时拒绝`() {
        val credential = TestEntitlements.sign(deviceKeyHash = deviceA)

        assertNull(
            "拿不到本机标识就不能放行 —— 否则「一台设备」变成「随便哪台」",
            EntitlementVerifier.verifyForThisDevice(credential, null),
        )
        assertNull(EntitlementVerifier.verifyForThisDevice(credential, ""))
    }

    @Test
    fun `设备标识比对是逐字的`() {
        val credential = TestEntitlements.sign(deviceKeyHash = deviceA)

        // 只差一个字符也必须拒绝：任何「前缀匹配」「忽略大小写」的宽松都是漏洞
        val almost = deviceA.dropLast(1) + "C"
        assertNull(EntitlementVerifier.verifyForThisDevice(credential, almost))
        assertNotNull(EntitlementVerifier.verifyForThisDevice(credential, deviceA))
    }

    @Test
    fun `伪造签名的凭证即使设备对得上也不放行`() {
        // 设备比对只是附加条件，签名仍是唯一防线
        val foreign = TestEntitlements.signWithForeignKey()

        assertNull(
            "不是服务端私钥签的凭证，设备匹配也不能放行",
            EntitlementVerifier.verifyForThisDevice(foreign, deviceA),
        )
    }

    @Test
    fun `篡改 payload 换设备也要被拦`() {
        // 把 A 的凭证 payload 改成 B 的设备标识、但保留原签名：签名校验必须失败。
        val tampered = TestEntitlements.signThenTamper()

        assertNull(EntitlementVerifier.verifyForThisDevice(tampered, deviceA))
    }

    @Test
    fun `设备标识的形状与真实值一致`() {
        // 43 字符 base64url（SHA-256 无填充）。服务端按这个形状校验，
        // 客户端生成的值必须对得上，否则会被 DeviceBindingService 判为非法。
        val key = DeviceIdentity.testDeviceKey("seed")

        assertEquals(43, key.length)
        assertTrue("必须是 base64url 字符集，实际：$key", key.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertFalse("不应含 base64 填充符", key.contains('='))
    }
}
