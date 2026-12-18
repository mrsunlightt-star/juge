package com.juge.app.data

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException

internal data class ReminderImportItem(
    val content: String,
    val source: String = "",
    val categoryName: String = "",
)

internal data class QuoteImportStats(
    val inserted: Int = 0,
    val categories: Int = 0,
    val duplicates: Int = 0,
)

internal data class QuoteImportParse(
    val quotes: List<ReminderImportItem> = emptyList(),
    /** 文件内部的重复条目（同正文 + 同出处） */
    val duplicates: Int = 0,
)

/**
 * Markdown / 纯文本金句解析：只解析文本，不碰数据库。
 *
 * 兼容本应用导出的格式，也兼容鸿蒙版导出的「正文一个引用块、出处单独一个引用块」。
 * 分类来自 `## 标题`；没有引用块时按「一行一句」的纯文本处理。
 */
internal object QuoteMarkdownImporter {

    private val SECTION_HEADING = Regex("""^\s{0,3}##\s+(.+?)\s*#*\s*$""")
    private val ANY_HEADING = Regex("""^\s{0,3}#{1,6}\s+""")
    private val BLOCK_QUOTE = Regex("""^\s{0,3}>\s?(.*)$""")
    private val SOURCE_LINE = Regex("""^(?:—{1,3}|－{1,3}|-{2,3})\s*(.+)$""")
    private val COUNT_LINE = Regex("""^共\s*\d+\s*句""")
    private val BULLET = Regex("""^[-*+]\s+""")

    fun parse(markdown: String): QuoteImportParse {
        val text = markdown
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val lines = text.split('\n')
        val raw = mutableListOf<ReminderImportItem>()
        var section = ""
        var sawBlockQuote = false
        var index = 0

        while (index < lines.size) {
            val line = lines[index]
            val heading = SECTION_HEADING.matchEntire(line)
            if (heading != null) {
                section = cleanHeading(heading.groupValues[1])
                index++
                continue
            }
            if (ANY_HEADING.containsMatchIn(line)) {
                index++
                continue
            }
            if (!BLOCK_QUOTE.matches(line)) {
                index++
                continue
            }

            sawBlockQuote = true
            val block = mutableListOf<String>()
            while (index < lines.size) {
                val quoted = BLOCK_QUOTE.matchEntire(lines[index]) ?: break
                block += quoted.groupValues[1]
                index++
            }
            appendBlock(block = block, section = section, out = raw)
        }

        if (!sawBlockQuote) {
            section = ""
            lines.forEach { original ->
                val line = original.trim()
                val heading = SECTION_HEADING.matchEntire(line)
                if (heading != null) {
                    section = cleanHeading(heading.groupValues[1])
                    return@forEach
                }
                if (
                    line.isEmpty() ||
                    ANY_HEADING.containsMatchIn(line) ||
                    COUNT_LINE.containsMatchIn(line) ||
                    line == "暂无金句。"
                ) {
                    return@forEach
                }
                val sourceOnly = sourceOf(line)
                if (sourceOnly.isNotEmpty()) {
                    val previous = raw.lastOrNull()
                    if (
                        previous != null &&
                        previous.source.isEmpty() &&
                        previous.categoryName == section
                    ) {
                        raw[raw.lastIndex] = previous.copy(source = sourceOnly)
                    }
                    return@forEach
                }
                val bullet = line.replace(BULLET, "")
                val (body, source) = QuoteAttribution.resolve(bullet, "")
                if (body.trim().isNotEmpty()) {
                    raw += ReminderImportItem(
                        content = body.trim(),
                        source = QuoteAttribution.normalize(source),
                        categoryName = section,
                    )
                }
            }
        }

        val seen = mutableSetOf<String>()
        val quotes = mutableListOf<ReminderImportItem>()
        var duplicates = 0
        raw.forEach { item ->
            val (body, extractedSource) = QuoteAttribution.resolve(item.content, item.source)
            val content = body.trim()
            if (content.isEmpty()) return@forEach
            val source = QuoteAttribution.normalize(extractedSource)
            val key = keyOf(content, source)
            if (!seen.add(key)) {
                duplicates++
                return@forEach
            }
            quotes += ReminderImportItem(
                content = content,
                source = source,
                categoryName = cleanHeading(item.categoryName),
            )
        }
        return QuoteImportParse(quotes = quotes, duplicates = duplicates)
    }

    fun keyOf(content: String, source: String): String =
        content.trim() + "\u0000" + QuoteAttribution.normalize(source)

    private fun cleanHeading(raw: String): String =
        raw.trim().ifEmpty { "未分类" }

    /**
     * 一个引用块可能只有正文，也可能把出处放在最后一行。
     * 出处被导出成下一个引用块时，块内只剩署名，需要挂回上一条。
     */
    private fun appendBlock(
        block: List<String>,
        section: String,
        out: MutableList<ReminderImportItem>,
    ) {
        var end = block.size
        while (end > 0 && block[end - 1].isBlank()) end--
        var source = ""
        if (end > 0) {
            source = sourceOf(block[end - 1])
            if (source.isNotEmpty()) {
                end--
                while (end > 0 && block[end - 1].isBlank()) end--
            }
        }
        val content = block.subList(0, end).joinToString("\n").trim()
        if (content.isEmpty()) {
            val previous = out.lastOrNull()
            if (
                source.isNotEmpty() &&
                previous != null &&
                previous.categoryName == section &&
                previous.source.isEmpty()
            ) {
                out[out.lastIndex] = previous.copy(source = source)
            }
            return
        }
        out += ReminderImportItem(content = content, source = source, categoryName = section)
    }

    /** 出处行：`— 苏轼` / `—— 苏轼` / `-- 苏轼`；其余一律当正文。 */
    private fun sourceOf(line: String): String {
        val match = SOURCE_LINE.matchEntire(line.trim()) ?: return ""
        return QuoteAttribution.normalize(match.groupValues[1])
    }
}

/**
 * 只读取用户在系统文件面板中明确选择的文件，不申请外部存储权限。
 * 读取过程中按实际字节数再次限流，避免文件面板返回不可信的大小。
 */
internal object QuoteImportFile {

    const val MAX_BYTES: Long = 8L * 1024 * 1024

    fun read(
        context: Context,
        uri: Uri,
        maxBytes: Long = MAX_BYTES,
    ): String {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法打开所选文件")
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                total += read
                if (total > maxBytes) throw QuoteImportFileTooLargeException()
                output.write(buffer, 0, read)
            }
            return output.toByteArray().toString(Charsets.UTF_8)
        }
    }
}

internal class QuoteImportFileTooLargeException : IOException("文件超过 8MB")
