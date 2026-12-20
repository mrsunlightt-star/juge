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

    @Test
    fun `署名写在最后一行时也能拆出来`() {
        val raw = "第一行正文\n第二行正文\n—— 刘慈欣《三体》"
        val (body, source) = QuoteAttribution.splitTrailing(raw)
        assertEquals("第一行正文\n第二行正文", body)
        assertEquals("刘慈欣《三体》", source)
    }

    @Test
    fun `单个破折号两侧有空格时按出处处理`() {
        val (body, source) = QuoteAttribution.splitTrailing("但愿人长久，千里共婵娟。 — 苏轼")
        assertEquals("但愿人长久，千里共婵娟。", body)
        assertEquals("苏轼", source)
    }

    @Test
    fun `正文中间的连接号不拆`() {
        val raw = "我想—不，我不想了"
        val (body, source) = QuoteAttribution.splitTrailing(raw)
        assertEquals(raw, body)
        assertEquals("", source)
    }

    @Test
    fun `显式出处优先于正文尾部识别`() {
        val (body, source) = QuoteAttribution.resolve("正文 —— 李白", "杜甫")
        assertEquals("正文 —— 李白", body)
        assertEquals("杜甫", source)
    }

    @Test
    fun `没有显式出处时回退到尾部识别`() {
        val (body, source) = QuoteAttribution.resolve("正文 —— 李白", "")
        assertEquals("正文", body)
        assertEquals("李白", source)
    }

    @Test
    fun `出处写法统一去掉首尾空白与前导破折号`() {
        assertEquals("刘慈欣《三体》", QuoteAttribution.normalize("  —— 刘慈欣《三体》  "))
        assertEquals("", QuoteAttribution.normalize("   "))
    }

    @Test
    fun `正文里的双破折号不被误拆成出处`() {
        val raw = "生活——就是一场旅行"
        val (body, source) = QuoteAttribution.split(raw)
        assertEquals(raw, body)
        assertEquals("", source)
        assertEquals(raw to "", QuoteAttribution.splitTrailing(raw))
        assertEquals(raw to "", QuoteAttribution.splitForMigration(raw))
        // 句末标点后跟普通句子：日常显示拆分无法完全区分，但持久化迁移绝不落库改写
        assertEquals("生活。——就是一场旅行" to "", QuoteAttribution.splitForMigration("生活。——就是一场旅行"))
    }

    @Test
    fun `迁移只拆高置信度署名`() {
        assertEquals("正文" to "作者", QuoteAttribution.splitForMigration("正文 — 作者"))
        assertEquals("正文" to "作者", QuoteAttribution.splitForMigration("正文 -- 作者"))
        assertEquals("正文。" to "作者《书名》", QuoteAttribution.splitForMigration("正文。——作者《书名》"))
        assertEquals("第一行\n正文" to "作者", QuoteAttribution.splitForMigration("第一行\n正文\n—— 作者"))
        // 单个半角连字符与无空白无标点的写法不参与自动迁移
        assertEquals("正文 - 作者" to "", QuoteAttribution.splitForMigration("正文 - 作者"))
        assertEquals("正文——作者" to "", QuoteAttribution.splitForMigration("正文——作者"))
        // splitTrailing 同样收紧：无空白也不在句末标点后的破折号不拆
        assertEquals("正文——作者" to "", QuoteAttribution.splitTrailing("正文——作者"))
    }
}
