package com.juge.lklpay

import com.juge.lklpay.service.RedeemCodeService
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 兑换码的生成、归一化与一次性。
 *
 * 这三条直接决定「一张码能不能被换出两份权益」，是最该被钉住的地方。
 * 用真实的 H2（`@SpringBootTest`）而不是 mock repository：
 * 一次性依赖的是 `update ... where redeemedAt is null` 这条 SQL 的语义，
 * mock 掉就等于不测。
 */
@SpringBootTest(
    properties = [
        "spring.datasource.url=jdbc:h2:mem:redeem-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
    ]
)
class RedeemCodeServiceTest {

    @Autowired
    private lateinit var service: RedeemCodeService

    @Test
    fun `同一订单重复签发返回同一个码`() {
        val first = service.issueFor("T_REDEEM_IDEMPOTENT")
        val second = service.issueFor("T_REDEEM_IDEMPOTENT")

        // 不幂等的后果：一笔付款产出多个可用码 = 一份权益卖成多份
        assertEquals(first, second)
    }

    @Test
    fun `不同订单得到不同的码`() {
        val a = service.issueFor("T_REDEEM_A")
        val b = service.issueFor("T_REDEEM_B")
        assertNotEquals(a, b)
    }

    @Test
    fun `码的形态是四组四位且不含易混字符`() {
        val code = service.issueFor("T_REDEEM_SHAPE")

        assertEquals(19, code.length, "应为 XXXX-XXXX-XXXX-XXXX 共 19 字符，实际：$code")
        assertEquals(listOf(4, 4, 4, 4), code.split("-").map { it.length })

        // 0/O/1/I 这类字符手抄必错，必须不在字符集里
        val confusing = setOf('0', 'O', '1', 'I', 'L')
        assertTrue(code.none { it in confusing }, "码里出现了易混字符：$code")
    }

    @Test
    fun `兑换一次后不能再用`() {
        val code = service.issueFor("T_REDEEM_ONCE")

        assertEquals("T_REDEEM_ONCE", service.redeem(code))
        // 第二次必须失败，且不能返回订单号 —— 否则一码多单
        assertNull(service.redeem(code))
    }

    @Test
    fun `不存在的码返回空`() {
        assertNull(service.redeem("JG-AAAA-BBBB-CCCC"))
        assertNull(service.redeem(""))
    }

    @Test
    fun `用户输入的大小写与空格被归一化`() {
        val code = service.issueFor("T_REDEEM_NORMALIZE")

        // 模拟用户手抄：小写、带多余空格、零宽字符
        val messy = " " + code.lowercase().replace("-", " ") + "\u200B "
        assertEquals("T_REDEEM_NORMALIZE", service.redeem(messy))
    }

    @Test
    fun `全角连字符被归一化`() {
        val code = service.issueFor("T_REDEEM_FULLWIDTH")
        val fullWidth = code.replace('-', '－')

        assertEquals("T_REDEEM_FULLWIDTH", service.redeem(fullWidth))
    }

    @Test
    fun `没打连字符也能兑换`() {
        val code = service.issueFor("T_REDEEM_NODASH")
        assertEquals("T_REDEEM_NODASH", service.redeem(code.replace("-", "")))
    }

    @Test
    fun `查码接口不消费码`() {
        val code = service.issueFor("T_REDEEM_PEEK")
        assertEquals(code, service.findFor("T_REDEEM_PEEK"))
        // 查过之后仍然能兑换
        assertEquals("T_REDEEM_PEEK", service.redeem(code))
    }
}
