package com.juge.app.data

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

internal data class ReminderImportItem(
    val content: String,
    val source: String = "",
    val categoryName: String = "",
)

internal data class QuoteImportStats(
    val inserted: Int = 0,
    val categories: Int = 0,
    val duplicates: Int = 0,
    /** 正文为空 / 正文超 500 字 / 出处超 120 字等被跳过的条数 */
    val invalid: Int = 0,
)

internal data class QuoteImportParse(
    val quotes: List<ReminderImportItem> = emptyList(),
    /** 文件内部的重复条目（同正文 + 同出处） */
    val duplicates: Int = 0,
    /** 正文为空 / 超长等被跳过的条数 */
    val invalid: Int = 0,
    /** 文件条目超过单次导入上限，后续内容未解析 */
    val truncated: Boolean = false,
)

/** 正文 / 出处长度与单次导入条数上限：解析、落库与编辑 UI 共用同一口径。 */
internal object QuoteLimits {
    const val MAX_CONTENT_LENGTH = 500
    const val MAX_SOURCE_LENGTH = 120
    const val MAX_IMPORT_ITEMS = 10_000
}

/**
 * Markdown / 纯文本金句解析：只解析文本，不碰数据库。
 *
 * 兼容本应用导出的格式，也兼容鸿蒙版导出的「正文一个引用块、出处单独一个引用块」。
 * 分类来自 `## 标题`；没有引用块时按「一行一句」的纯文本处理。
 */
internal object QuoteMarkdownImporter {

    private val SECTION_HEADING = Regex("""^\s{0,3}##\s+(.+?)\s*$""")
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
        val raw = mutableListOf<ReminderImportItem>()
        var section = ""
        var sawBlockQuote = false
        var truncated = false

        // 第一遍：引用块。用 lineSequence 逐行读取，不把 8MB 文本切成上百万个行字符串；
        // 候选条目最多保留 MAX_IMPORT_ITEMS 条，避免超短行文件把内存撑爆。
        val iterator = text.lineSequence().iterator()
        var pending: String? = null
        fun nextLine(): String? {
            val buffered = pending
            if (buffered != null) {
                pending = null
                return buffered
            }
            return if (iterator.hasNext()) iterator.next() else null
        }
        while (true) {
            val line = nextLine() ?: break
            val heading = SECTION_HEADING.matchEntire(line)
            if (heading != null) {
                section = cleanHeading(heading.groupValues[1])
                continue
            }
            if (ANY_HEADING.containsMatchIn(line)) continue
            val firstQuoted = BLOCK_QUOTE.matchEntire(line) ?: continue

            sawBlockQuote = true
            val block = mutableListOf<String>()
            block += firstQuoted.groupValues[1]
            while (true) {
                val next = nextLine() ?: break
                val quoted = BLOCK_QUOTE.matchEntire(next)
                if (quoted == null) {
                    pending = next
                    break
                }
                block += quoted.groupValues[1]
            }
            appendBlock(block = block, section = section, out = raw)
            if (raw.size > QuoteLimits.MAX_IMPORT_ITEMS) {
                raw.removeAt(raw.lastIndex)
                truncated = true
                break
            }
        }

        if (!sawBlockQuote) {
            raw.clear()
            section = ""
            plain@ for (original in text.lineSequence()) {
                val line = original.trim()
                val heading = SECTION_HEADING.matchEntire(line)
                if (heading != null) {
                    section = cleanHeading(heading.groupValues[1])
                    continue@plain
                }
                if (
                    line.isEmpty() ||
                    ANY_HEADING.containsMatchIn(line) ||
                    COUNT_LINE.containsMatchIn(line) ||
                    line == "暂无金句。"
                ) {
                    continue@plain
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
                    continue@plain
                }
                val bullet = line.replace(BULLET, "")
                val (body, source) = QuoteAttribution.resolve(bullet, "")
                if (body.trim().isNotEmpty()) {
                    if (raw.size >= QuoteLimits.MAX_IMPORT_ITEMS) {
                        truncated = true
                        break@plain
                    }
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
        var invalid = 0
        raw.forEach { item ->
            val (body, extractedSource) = QuoteAttribution.resolve(item.content, item.source)
            val content = body.trim()
            if (content.isEmpty()) return@forEach
            val source = QuoteAttribution.normalize(extractedSource)
            if (content.length > QuoteLimits.MAX_CONTENT_LENGTH ||
                source.length > QuoteLimits.MAX_SOURCE_LENGTH
            ) {
                invalid++
                return@forEach
            }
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
        return QuoteImportParse(
            quotes = quotes,
            duplicates = duplicates,
            invalid = invalid,
            truncated = truncated,
        )
    }

    fun keyOf(content: String, source: String): String =
        content.trim() + "\u0000" + QuoteAttribution.normalize(source)

    private fun cleanHeading(raw: String): String {
        var text = raw.trim()
        // CommonMark：标题末尾的闭合 # 序列必须紧跟在空白之后（或整段都是 #）
        // 才算闭合标记；「## C#」里的 # 是标题正文，不能剥成「C」。
        if (text.isNotEmpty()) {
            var end = text.length - 1
            while (end >= 0 && text[end] == '#') end--
            if (end < text.length - 1 && (end < 0 || text[end].isWhitespace())) {
                text = if (end < 0) "" else text.substring(0, end).trim()
            }
        }
        return text.ifEmpty { "未分类" }
    }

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
        val bytes = input.use { stream ->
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
            output.toByteArray()
        }
        return decodeText(bytes)
    }

    /**
     * 严格解码：识别 UTF-8 / UTF-16 BOM；无 BOM 时先严格 UTF-8，失败再回退 GB18030
     * （兼容 Windows 记事本保存的 GBK/GB18030 中文文本）。绝不用会静默替换成
     * U+FFFD 的解码方式，避免整篇乱码直接写进金句库。
     */
    private fun decodeText(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val bom = when {
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                Charsets.UTF_8 to 3
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                Charsets.UTF_16LE to 2
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                Charsets.UTF_16BE to 2
            else -> null
        }
        if (bom != null) {
            return decodeStrict(bytes, bom.second, bom.first)
                ?: throw QuoteImportEncodingException()
        }
        val utf8 = decodeStrict(bytes, 0, Charsets.UTF_8)
        if (utf8 != null && '\u0000' !in utf8) return utf8
        val gb18030 = decodeStrict(bytes, 0, Charset.forName("GB18030"))
        if (gb18030 != null && '\u0000' !in gb18030) return gb18030
        throw QuoteImportEncodingException()
    }

    private fun decodeStrict(bytes: ByteArray, offset: Int, charset: Charset): String? = try {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    } catch (_: CharacterCodingException) {
        null
    }
}

internal class QuoteImportFileTooLargeException : IOException("文件超过 8MB")

internal class QuoteImportEncodingException : IOException("文件编码不支持，请另存为 UTF-8 后重试")
