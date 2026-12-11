package com.juge.lklpay.service

import com.juge.lklpay.config.EntitlementProperties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * PRO 权益凭证签发器。
 *
 * ## 为什么需要它
 *
 * 原先客户端判断「是不是 PRO」只有一个本地布尔：`TrialManager` 读三个相同的
 * SharedPreferences 键 + 一个用包签名当种子的 checksum，全对就放行。这套东西的
 * 密钥材料就在 APK 里——反编译拿到签名证书、照抄 `computeChecksum` 的算法，
 * 手工写六个键就是永久 PRO。对 3.99 元的买断产品，这属于「防君子不防高手」，
 * 但用户要求加固，于是把「值不值得放行」的判断从「本地算得出来」改成
 * 「服务端签得出来」。
 *
 * ## 凭证长什么样
 *
 * ```
 * v1.<base64url(payload JSON)>.<base64url(RS256 签名)>
 * ```
 *
 * payload 字段（顺序固定，便于客户端与测试复算）：
 * - `v`              凭证格式版本，当前 1
 * - `productId`      商品 ID，当前 pro_permanent
 * - `buyerHash`      SHA-256(支付宝用户号) 的 hex，**不落明文的用户号**
 * - `deviceKeyHash`  **绑定的设备标识**（客户端设备公钥的 SHA-256，base64url）。
 *                    2026-11-28 新增：产品定为「一台设备」，客户端会把它与自己
 *                    当前的设备标识逐字比对，不一致即拒绝放行。见
 *                    [DeviceBindingService]。老凭证没有这个字段，客户端按「不匹配」处理
 *                    —— 那正是已有用户的凭证会失效一次、需重走找回的原因。
 * - `paidAt`         最早付款时间（毫秒）
 * - `issuedAt`       签发时间（毫秒）
 * - `nonce`          随机串，让同一份权益每次签发结果不同（便于日志对账，不做重放防护）
 *
 * ## 密钥从哪来
 *
 * `certs/entitlement_private_key.pem`（PKCS#8，仅服务端持有，`.gitignore` 里的 `certs/`
 * 已经把它挡在仓库外）。客户端只内置对应的公钥，公钥泄露无法伪造签名。
 *
 * 与支付宝那三把钥匙**完全独立**：换支付宝密钥、换 APPID 都不影响已发出的凭证。
 */
@Service
class EntitlementSigner(private val props: EntitlementProperties) {

    private val log = LoggerFactory.getLogger(EntitlementSigner::class.java)

    private val privateKey: PrivateKey by lazy { loadPrivateKey(props.privateKeyPath) }

    /** 验签用公钥。与客户端内置公钥同源；只在服务端复核完整凭证时使用。 */
    private val publicKey: PublicKey by lazy { loadPublicKey(props.publicKeyPath) }

    /**
     * 服务端验签后的凭证内容。
     *
     * 字段与 [issue] 写入的 payload 一一对应；`buyerHash` 用来反查订单，
     * `deviceKeyHash` 用来确认凭证属于提交兑换的这台设备。
     */
    data class VerifiedEntitlement(
        val productId: String,
        val buyerHash: String,
        val deviceKeyHash: String,
        val paidAt: Long,
        val issuedAt: Long,
    )

    /** 签发是否可用。密钥读不出来时 `/recover` 仍能回答「找到/没找到」，只是不带凭证。 */
    val ready: Boolean by lazy {
        runCatching { privateKey }.isSuccess.also { ok ->
            if (!ok) log.error("权益凭证私钥不可用（{}），/recover 将不带凭证返回", props.privateKeyPath)
        }
    }

    /**
     * 给一笔已确认的购买签发凭证。调用方负责保证「确实付过款」。
     *
     * @param buyerUserId 支付宝用户号，只参与哈希，不写入任何返回体
     * @param productId   商品 ID
     * @param paidAt      最早付款时间（毫秒）
     * @param deviceKeyHash 绑定的设备标识（客户端设备公钥的 SHA-256）。
     *   **必填**：设备绑定是产品承诺（「一台设备」）的一部分，允许传空等于把它做成可选项。
     *   调用方必须先用 [DeviceBindingService.claim] 或 `rebindAfterIdentityVerified`
     *   拿到明确的放行结论，再把这里的值传进来。
     */
    fun issue(buyerUserId: String, productId: String, paidAt: Long, deviceKeyHash: String): String {
        // 没有设备标识就不签 —— 与其签一份不绑设备的凭证（那会让「一台设备」失效），
        // 不如在这里显式失败，让调用方的错误立刻暴露。
        require(deviceKeyHash.isNotBlank()) { "签发权益凭证必须有设备标识：设备绑定是授权模型的一部分" }

        val payload = buildString {
            append("{\"v\":1")
            append(",\"productId\":\"").append(productId.escapeJson()).append('"')
            append(",\"buyerHash\":\"").append(sha256Hex(buyerUserId)).append('"')
            append(",\"deviceKeyHash\":\"").append(deviceKeyHash.escapeJson()).append('"')
            append(",\"paidAt\":").append(paidAt)
            append(",\"issuedAt\":").append(System.currentTimeMillis())
            append(",\"nonce\":\"").append(randomNonce()).append('"')
            append('}')
        }
        val payloadBytes = payload.toByteArray(StandardCharsets.UTF_8)
        val signature = Signature.getInstance(SIGN_ALGORITHM).run {
            initSign(privateKey)
            update(payloadBytes)
            sign()
        }
        val encoded = Base64.getUrlEncoder().withoutPadding()
        return "${PREFIX}.${encoded.encodeToString(payloadBytes)}.${encoded.encodeToString(signature)}"
    }

    /**
     * 复核一段完整凭证：验签并解析 payload。
     *
     * 这是 2026-12-11 起 `/api/webpay/redeem` 接受完整凭证的入口。
     * 之前只有客户端会验签，服务端只认 16 位兑换码，导致「网页说两种等价、
     * 粘完整凭证却被服务端拒绝」。现在服务端也验一遍：
     *   - 验签回答「这段凭证是不是本服务端签的」；
     *   - 再由调用方用 `buyerHash` + `paidAt` 反查订单、用 `deviceKeyHash` 校验设备；
     *   - 订单状态仍以数据库为准，退款后不满足 `isProEntitling`，不会放行。
     *
     * 任何一步失败都返回 null，调用方按「凭证无效」处理，不要做「尽力解析」。
     */
    fun verify(credential: String): VerifiedEntitlement? {
        val parts = credential.trim().split('.')
        if (parts.size != 3 || parts[0] != PREFIX) return null

        val payloadBytes = decodeUrlSafe(parts[1]) ?: return null
        val signatureBytes = decodeUrlSafe(parts[2]) ?: return null

        val signatureOk = runCatching {
            Signature.getInstance(SIGN_ALGORITHM).run {
                initVerify(publicKey)
                update(payloadBytes)
                verify(signatureBytes)
            }
        }.getOrElse { false }
        if (!signatureOk) return null

        // payload 是本类自己签的固定形状：字段值只有 hex / base64url / 数字，
        // 不含引号转义。这里用最小解析而不是引入 JSON 库 —— Spring Boot 4 的
        // Jackson 3 包名已迁到 tools.jackson，写死哪一边都容易在升级时炸。
        val payload = String(payloadBytes, StandardCharsets.UTF_8)
        return VerifiedEntitlement(
            productId = jsonString(payload, "productId") ?: return null,
            buyerHash = jsonString(payload, "buyerHash") ?: return null,
            deviceKeyHash = jsonString(payload, "deviceKeyHash") ?: return null,
            paidAt = jsonLong(payload, "paidAt") ?: return null,
            issuedAt = jsonLong(payload, "issuedAt") ?: 0L,
        )
    }

    /** 从固定形状的 payload 里取字符串字段；只用于 [verify] 解析自己签出的凭证。 */
    private fun jsonString(json: String, name: String): String? =
        Regex("\"$name\"\\s*:\\s*\"([^\"]*)\"").find(json)?.groupValues?.get(1)

    /** 从固定形状的 payload 里取数字字段。 */
    private fun jsonLong(json: String, name: String): Long? =
        Regex("\"$name\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()

    /** 只暴露给测试与运维排查：公钥指纹，与客户端内置的公钥应完全一致。 */
    fun publicKeyFingerprint(): String =
        runCatching {
            val pub = KeyFactory.getInstance("RSA").generatePublic(
                java.security.spec.X509EncodedKeySpec(
                    Base64.getMimeDecoder().decode(
                        readPem(props.publicKeyPath),
                    ),
                ),
            )
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(pub.encoded)
                .let { Base64.getEncoder().encodeToString(it) }
        }.getOrElse { "unavailable" }

    private fun loadPrivateKey(path: String): PrivateKey {
        val der = Base64.getMimeDecoder().decode(readPem(path))
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(der))
    }

    private fun loadPublicKey(path: String): PublicKey {
        val der = Base64.getMimeDecoder().decode(readPem(path))
        return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
    }

    /** 客户端凭证用不带 padding 的 base64url；Java 解码器要求补位，这里统一补齐。 */
    private fun decodeUrlSafe(value: String): ByteArray? = runCatching {
        val padded = value + "=".repeat((4 - value.length % 4) % 4)
        Base64.getUrlDecoder().decode(padded)
    }.getOrNull()

    private fun readPem(path: String): String {
        val content = Files.readString(Path.of(path))
        val single = content
            .replace(Regex("-----BEGIN [A-Z ]+-----"), "")
            .replace(Regex("-----END [A-Z ]+-----"), "")
            .filter { !it.isWhitespace() }
        check(single.isNotEmpty()) { "凭证密钥文件为空：$path" }
        return single
    }

    private fun randomNonce(): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(
            java.security.SecureRandom().generateSeed(12),
        )

    private fun String.escapeJson(): String = buildString {
        for (c in this@escapeJson) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }

    companion object {
        /** 凭证前缀，客户端据此拒绝未知格式，避免把任意字符串当凭证解析 */
        const val PREFIX = "v1"

        /** 与服务端其它签名保持一致的 SHA256withRSA（支付宝叫 RSA2） */
        const val SIGN_ALGORITHM = "SHA256withRSA"

        /**
         * buyerHash 的算法。签发时写进 payload，兑换时用它反查订单；
         * 两处必须用同一个函数，否则「凭证是真的但找不到订单」。
         */
        internal fun sha256Hex(value: String): String =
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}
