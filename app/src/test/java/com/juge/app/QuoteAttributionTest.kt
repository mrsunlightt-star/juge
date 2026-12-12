package com.juge.app

import com.juge.app.data.QuoteAttribution
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 出处拆分规则的回归。
 *
 * 这条规则决定了四处展示（列表 / 预览 / 组件 / 导出）能不能各就各位，
 * 同时必须**不误伤**句子中间的破折号——所以判定刻意保守，这里逐条钉住。
 */
class QuoteAttributionTest {

    @Test
    fun `中文书名出处被拆出来`() {
        val (body, source) = QuoteAttribution.split("弱小和无知不是生存的障碍，傲慢才是。————刘慈欣《三体》")
        assertEquals("弱小和无知不是生存的障碍，傲慢才是。", body)
        assertEquals("刘慈欣《三体》", source)
    }

    @Test
    fun `带引号的正文与空格分隔的出处`() {
        val (body, source) = QuoteAttribution.split(
            "\"你站在桥上看风景，看风景人在楼上看你。\" —— 卞之琳《断章》"
        )
        assertEquals("\"你站在桥上看风景，看风景人在楼上看你。\"", body)
        assertEquals("卞之琳《断章》", source)
    }

    @Test
    fun `句子中间的破折号不被当成出处`() {
        val raw = "我想——不，我不想了"
        val (body, source) = QuoteAttribution.split(raw)
        assertEquals(raw, body)
        assertEquals("", source)
    }

    @Test
    fun `没有破折号时原样返回`() {
        val raw = "life is hard, always"
        val (body, source) = QuoteAttribution.split(raw)
        assertEquals(raw, body)
        assertEquals("", source)
    }

    @Test
    fun `过长的后缀不作出处`() {
        val raw = "前半句——" + "很长的后半句".repeat(8)
        val (body, source) = QuoteAttribution.split(raw)
        assertEquals(raw, body)
        assertEquals("", source)
    }

    @Test
    fun `编辑预填能无损还原`() {
        val body = "生活不止眼前的苟且，还有诗和远方的田野。"
        val source = "高晓松《生活不止眼前的苟且》"
        val joined = QuoteAttribution.join(body, source)
        val (body2, source2) = QuoteAttribution.split(joined)
        assertEquals(body, body2)
        assertEquals(source, source2)
    }
}
