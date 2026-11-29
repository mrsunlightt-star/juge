package com.juge.app.data

import android.content.Context
import android.util.Base64
import timber.log.Timber
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * 本机设备标识（2026-11-28，配合「一台设备」授权模型）。
 *
 * ## 它是什么
 *
 * 首次运行时生成 32 字节随机值存在本 App 的 prefs 里，对外只传它的
 * SHA-256（base64url，43 字符）。服务端存这个哈希、把它写进凭证 payload；
 * 客户端验签后再比对「凭证里的 deviceKeyHash == 本机的 deviceKeyHash」，
 * 不一致就不放行。
 *
 * ## 为什么不是 ANDROID_ID / IMEI / MAC
 *
 * | 方案 | 问题 |
 * |---|---|
 * | `Settings.Secure.ANDROID_ID` | 自 Android 8 起按「签名 + 用户」隔离，**重装即变**；用户还能在系统里重置。拿它当标识，一次重装就变成「新设备」，用户会莫名失去会员 |
 * | IMEI / MAC / 序列号 | 高版本系统上取不到，且属过度收集，与「不设账号、不收集用户信息」的对外承诺冲突 |
 * | 自己生成的随机值 | 随 App 数据存续、与硬件无关、不可反推、无权限需求 |
 *
 * 「清除 App 数据」会连这个值一起丢掉，那次确实会被判为新设备 ——
 * 这本来就走「支付宝找回」（唯一合法的换机通道），与产品设计一致。
 *
 * ## 为什么不用密钥对
 *
 * 考虑过用 RSA 密钥对（公钥哈希当标识），理由是「将来可以让设备证明自己」。
 * 放弃了：当前协议没有任何地方需要设备签名，而 AndroidKeyStore 在低端机、
 * 部分定制 ROM 上存在生成失败与读不出的历史问题 —— 用一个**不需要的能力**
 * 去换一类真实的激活失败，不划算。真要加设备证明时，换标识格式比修 KeyStore 兼容性容易。
 *
 * ## 它不是密钥
 *
 * 这个值明文发给服务端、脱敏后进日志都不影响安全：它能做的只是「声称自己占了
 * 某个设备位」。拿到凭证的前提仍然是服务端私钥签名，而私钥不在任何客户端上。
 * 换句话说，[DeviceIdentity] 提供的是**授权约束**，不是**身份认证**。
 */
object DeviceIdentity {

    private const val PREFS_NAME = "juge_device_identity"
    private const val KEY_DEVICE_HASH = "device_key_hash"

    /** 32 字节 = 256 位熵。够长到不会碰撞，也够短到不值得为它设计回收机制 */
    private const val SEED_BYTES = 32

    private val random = SecureRandom()

    /**
     * 取本机设备标识；首次调用时生成并持久化。
     *
     * 首次会走一次 `commit()`（同步落盘，约几毫秒）。之后每次只是读一个字符串，
     * 但依然建议在 IO 线程调用 —— 调用点都在网络请求前后，不必为此破例。
     *
     * 失败时返回 null。调用方必须把它当成「无法激活」处理，**不要**退化成
     * 「不带设备标识继续发请求」：服务端会拒绝（见 DeviceBindingService.claim），
     * 而本地失败能给出更准确的提示。
     */
    fun deviceKeyHash(context: Context): String? {
        // 测试注入点：让单测能指定一个确定的设备标识。
        // 生产路径恒为 null（没人写它）—— 与 EntitlementVerifier.testPublicKeyOverride 同一套思路。
        testDeviceKeyOverride?.let { return it }

        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        prefs.getString(KEY_DEVICE_HASH, null)?.takeIf { it.isNotBlank() }?.let { return it }

        return runCatching {
            val seed = ByteArray(SEED_BYTES).also { random.nextBytes(it) }
            val hash = sha256Base64Url(seed)
            prefs.edit().putString(KEY_DEVICE_HASH, hash).commit()
            Timber.i("DeviceIdentity: 已生成设备标识 fingerprint=%s", hash.take(8))
            hash
        }.getOrElse {
            Timber.e(it, "DeviceIdentity: 生成设备标识失败")
            // 不清空既有值：把「偶发失败一次」变成「永久换机」是最糟的处理
            prefs.getString(KEY_DEVICE_HASH, null)
        }
    }

    private fun sha256Base64Url(bytes: ByteArray): String =
        Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(bytes),
            Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING,
        )

    /**
     * 仅供单元测试：造一个形状合法（43 字符 base64url）的稳定标识。
     *
     * 真实路径依赖 Context 与 SharedPreferences，而协议层测试只关心
     * 「字段有没有被带上、格式对不对」。给测试一个明确的入口，
     * 比在 Robolectric 里伪造 prefs 更直白。
     */
    internal fun testDeviceKey(seed: String): String = sha256Base64Url(seed.toByteArray())

    /**
     * 仅供单元测试：强制本机设备标识。
     *
     * 真实路径要生成随机种子并写 prefs，而单测需要「凭证里的设备标识」与
     * 「TrialManager 算出来的本机标识」严格相等 —— 两边都得能指定才行。
     * 生产代码里没有任何地方写它。
     */
    internal var testDeviceKeyOverride: String? = null
}
