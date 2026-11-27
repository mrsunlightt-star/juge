package com.juge.lklpay

import com.juge.lklpay.service.Sensitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * 买家标识的日志脱敏（P1-8）。
 *
 * `buyerLogonId` 早就有 maskLogonId，但 `buyerUserId` 一直明文进日志——
 * 而它才是权益归属的唯一依据（findPaidByBuyer 按它反查）。
 * 日志是 0644、保留 14 天，读到 buyer_user_id 就等于知道「这个支付宝账号买过」。
 */
class BuyerHashTest {

    @Test
    fun `buyerHash 不泄露原文且稳定`() {
        val raw = "2088000000000001"
        val h = Sensitive.buyerHash(raw)
        assertEquals(h, Sensitive.buyerHash(raw), "同一输入必须稳定，否则无法对账")
        assertTrue(raw !in h, "结果里不能含原文")
        assertEquals(16, h.length, "取前 16 位 hex")
        assertTrue(h.all { it in "0123456789abcdef" })
    }

    @Test
    fun `不同买家得到不同的 buyerHash`() {
        assertNotEquals(
            Sensitive.buyerHash("2088000000000001"),
            Sensitive.buyerHash("2088000000000002"),
        )
    }

    @Test
    fun `缺失或空值有明确占位`() {
        assertEquals("<none>", Sensitive.buyerHash(null))
        assertEquals("<none>", Sensitive.buyerHash(""))
        assertEquals("<none>", Sensitive.buyerHash("   "))
    }

    @Test
    fun `buyerHash 与凭证 payload 的字段口径一致`() {
        // EntitlementSigner 用裸 SHA-256 hex；Sensitive 加了 "juge-buyer:" 域前缀。
        // 两者**不要求相同**（凭证里是给客户端看的，日志里是防枚举的），
        // 但要确认：日志侧的哈希不能原样落成凭证里的值，否则「日志 → 伪造凭证」就成了链条。
        // 这里固定住「两侧不同」这一事实，避免将来有人把它们统一成同一个函数。
        val raw = "2088000000000001"
        val logHash = Sensitive.buyerHash(raw)
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        assertNotEquals(digest.take(16), logHash, "日志哈希不应等于凭证 buyerHash")
    }
}
