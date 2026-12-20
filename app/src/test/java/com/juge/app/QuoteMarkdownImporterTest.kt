package com.juge.app

import com.juge.app.data.Category
import com.juge.app.data.QuoteLimits
import com.juge.app.data.QuoteMarkdownExporter
import com.juge.app.data.QuoteMarkdownImporter
import com.juge.app.data.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteMarkdownImporterTest {

    @Test
    fun `本应用导出的 Markdown 可原样回读分类 多行正文和独立出处`() {
        val markdown = QuoteMarkdownExporter.buildMarkdown(
            categories = listOf(Category(id = 1, name = "文学")),
            reminders = listOf(
                Reminder(
                    id = 1,
                    content = "山高水长\n第二行",
                    categoryId = 1,
                    source = "刘慈欣《三体》",
                ),
                Reminder(
                    id = 2,
                    content = "留白也是答案",
                    categoryId = 1,
                    source = "汪曾祺",
                ),
            ),
        )

        val parsed = QuoteMarkdownImporter.parse(markdown)

        assertEquals(2, parsed.quotes.size)
        assertEquals(0, parsed.duplicates)
        assertEquals("文学", parsed.quotes[0].categoryName)
        assertEquals("山高水长\n第二行", parsed.quotes[0].content)
        assertEquals("刘慈欣《三体》", parsed.quotes[0].source)
        assertEquals("留白也是答案", parsed.quotes[1].content)
        assertEquals("汪曾祺", parsed.quotes[1].source)
    }

    @Test
    fun `兼容鸿蒙版把出处放在下一个引用块的导出格式`() {
        val markdown = """
            # 句阁 · 金句合集

            共 1 句，按分类汇总。

            ## 诗歌

            > 山重水复疑无路
            > 柳暗花明又一村

            > — 陆游
        """.trimIndent()

        val parsed = QuoteMarkdownImporter.parse(markdown)

        assertEquals(1, parsed.quotes.size)
        assertEquals("诗歌", parsed.quotes.single().categoryName)
        assertEquals("山重水复疑无路\n柳暗花明又一村", parsed.quotes.single().content)
        assertEquals("陆游", parsed.quotes.single().source)
    }

    @Test
    fun `纯文本一行一句并把末行出处挂回上一句`() {
        val parsed = QuoteMarkdownImporter.parse(
            """
            ## 文学
            人生如逆旅，我亦是行人。
            生活明朗，万物可爱。
            —— 汪曾祺
            """.trimIndent(),
        )

        assertEquals(2, parsed.quotes.size)
        assertEquals("文学", parsed.quotes[0].categoryName)
        assertEquals("人生如逆旅，我亦是行人。", parsed.quotes[0].content)
        assertEquals("", parsed.quotes[0].source)
        assertEquals("生活明朗，万物可爱。", parsed.quotes[1].content)
        assertEquals("汪曾祺", parsed.quotes[1].source)
    }

    @Test
    fun `文件内同正文加同出处只保留一条并忽略 BOM 与 CRLF`() {
        val markdown = "\uFEFF## 文学\r\n\r\n> 同一句\r\n\r\n> —— 苏轼\r\n" +
            "\r\n## 文学\r\n\r\n> 同一句\r\n\r\n> —— 苏轼\r\n"

        val parsed = QuoteMarkdownImporter.parse(markdown)

        assertEquals(1, parsed.quotes.size)
        assertEquals(1, parsed.duplicates)
        assertEquals("同一句", parsed.quotes.single().content)
        assertEquals("苏轼", parsed.quotes.single().source)
    }

    @Test
    fun `标题中的 C井号不被当作闭合标记吞掉`() {
        val markdown = "## C#\n\n> 第一句\n\n## 文学 ##\n\n> 第二句"

        val parsed = QuoteMarkdownImporter.parse(markdown)

        assertEquals(listOf("C#", "文学"), parsed.quotes.map { it.categoryName })
    }

    @Test
    fun `导入跳过超长正文与出处并计数`() {
        val markdown = """
            ## 文学

            > ${"长".repeat(501)}

            > 出处超长

            > —— ${"作".repeat(121)}

            > 正常保留

            > —— 作者
        """.trimIndent()

        val parsed = QuoteMarkdownImporter.parse(markdown)

        assertEquals(1, parsed.quotes.size)
        assertEquals(2, parsed.invalid)
        assertEquals("正常保留", parsed.quotes.single().content)
        assertEquals("作者", parsed.quotes.single().source)
    }

    @Test
    fun `正文里的破折号句子不会被默认解析拆成出处`() {
        val parsed = QuoteMarkdownImporter.parse("生活——就是一场旅行")

        assertEquals("生活——就是一场旅行", parsed.quotes.single().content)
        assertEquals("", parsed.quotes.single().source)
    }

    @Test
    fun `超过单次导入条数上限时截断并标记`() {
        val text = buildString {
            repeat(QuoteLimits.MAX_IMPORT_ITEMS + 5) { index ->
                append("句").append(index).append('\n')
            }
        }

        val parsed = QuoteMarkdownImporter.parse(text)

        assertEquals(QuoteLimits.MAX_IMPORT_ITEMS, parsed.quotes.size)
        assertTrue(parsed.truncated)
    }
}
