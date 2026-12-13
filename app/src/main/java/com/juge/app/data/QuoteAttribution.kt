package com.juge.app.data

/**
 * 金句出处与正文的拆分规则（唯一出处）。
 *
 * 历史原因：`reminders` 曾只有 `content` 一列，出处被用户（和种子数据）直接写在正文后面，
 * 形如「正文。——作者《书名》」。这让四处一起受罪：
 * - 列表里出处随正文折行，读完分不清哪句是引文、哪句是作者；
 * - 组件正文把出处一起排进去，白占字数预算；
 * - 导出 Markdown 时整串当一条引用，结构是错的；
 * - 排序/搜索把作者也算进正文长度。
 *
 * 现在出处有独立的 [Reminder.source] 列。写入时用 [split] 把「正文 —— 出处」拆开，
 * 编辑时用 [join] 还原成用户熟悉的单框文本，保证往返无损。
 *
 * **判定刻意保守**：只有「最后一个破折号之后的内容不像一句正文」才认作出处
 * （长度 ≤ [MAX_SOURCE_LENGTH]、不含句读标点）。像「我想——不，我不想了」这种
 * 破折号用在句子中间的写法不会被误切。
 */
object QuoteAttribution {

    /** 中文习惯的破折号是连续两个 em dash */
    private const val DASH = "——"

    /** 出处超过这个长度基本是一句正文而不是「作者《书名》」 */
    private const val MAX_SOURCE_LENGTH = 32

    /** 出处里出现句读标点就说明它其实是正文的一部分 */
    private val SENTENCE_MARKS = charArrayOf('。', '！', '？', '，', '；', '：', '、')

    /**
     * 把「正文 —— 出处」拆成 (正文, 出处)；不像出处的原样返回 (raw, "")。
     *
     * 同时兼容历史数据里的四连破折号（`————作者`）：取最后一个 `——` 作为切点，
     * 再把正文尾部多出来的破折号与空白削掉。
     */
    fun split(raw: String): Pair<String, String> {
        val text = raw.trim()
        if (text.isEmpty()) return raw to ""
        val index = text.lastIndexOf(DASH)
        // 破折号在最前面（整句就是「——出处」）或压根没有：都当没有出处
        if (index <= 0) return text to ""

        // 只削破折号与空白：引号、后引号、」都属于正文本身，
        // 削掉会把「…别人的梦。"」变成「…别人的梦。」，正文的收尾引号就丢了。
        val body = text.substring(0, index).trimEnd(' ', '\u3000', '—')
        val source = text.substring(index).trimStart('—', ' ', '\u3000')
        if (body.isBlank() || source.isBlank()) return text to ""
        if (source.length > MAX_SOURCE_LENGTH) return text to ""
        if (source.any { it in SENTENCE_MARKS }) return text to ""
        return body to source
    }

    /** 反向拼回用户在单框里看到的文本（编辑弹窗预填用） */
    fun join(body: String, source: String): String =
        if (source.isBlank()) body else "$body $DASH $source"

    /**
     * 只拆**最后一行末尾**的署名，兼容单个破折号与半角连字符。
     *
     * 编辑页「正文失焦时自动识别出处」与渲染端都走这条规则：用户既可能写
     * 「正文。——作者《书名》」，也可能分两行写，还可能只用一个「— 作者」。
     * 判定比 [split] 宽松，但保留同样的安全边界（出处过长 / 含句读标点不认）。
     *
     * @return (正文, 出处)；认不出时原样返回 (raw, "")
     */
    fun splitTrailing(raw: String): Pair<String, String> {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        if (text.isEmpty()) return text to ""
        val lineStart = text.lastIndexOf('\n') + 1
        val line = text.substring(lineStart)
        var i = line.length - 1
        while (i >= 0) {
            if (!isDash(line[i])) {
                i--
                continue
            }
            val runEnd = i + 1
            while (i >= 0 && isDash(line[i])) i--
            val runStart = i + 1
            val run = line.substring(runStart, runEnd)
            val body = text.substring(0, lineStart + runStart).trim()
            val source = normalize(line.substring(runEnd))
            if (body.isBlank() || source.isBlank()) continue
            if (!looksLikeSource(line, runStart, runEnd, run)) continue
            if (source.length > MAX_SOURCE_LENGTH) continue
            if (source.any { it in SENTENCE_MARKS }) continue
            return body to source
        }
        return text to ""
    }

    /** 统一出处写法：去掉首尾空白与开头的破折号，保留作者/书名原文 */
    fun normalize(source: String): String {
        var text = source.trim()
        while (text.isNotEmpty() && (isDash(text[0]) || text[0] == ' ' || text[0] == '　')) {
            text = text.substring(1).trim()
        }
        return text
    }

    /**
     * 优先使用独立填写的出处；没有时再从正文尾部识别。
     *
     * 渲染、复制、导出走同一个入口，显式出处与历史内联出处因此得到同一种结果。
     */
    fun resolve(content: String, source: String): Pair<String, String> {
        val explicit = normalize(source)
        return if (explicit.isNotEmpty()) content to explicit else splitTrailing(content)
    }

    private fun looksLikeSource(line: String, runStart: Int, runEnd: Int, run: String): Boolean {
        // 两个及以上的破折号本身就是明确的署名分隔
        if (run.length >= 2) return true
        if (run == "-") {
            // 单个半角连字符只在两侧都有空白时才算署名分隔
            return hasSpaceBefore(line, runStart) && hasSpaceAfter(line, runEnd)
        }
        if (hasSpaceBefore(line, runStart) || hasSpaceAfter(line, runEnd)) return true
        if (runStart <= 0) return false
        return line[runStart - 1] in SENTENCE_ENDINGS
    }

    private fun hasSpaceBefore(line: String, at: Int): Boolean =
        at > 0 && (line[at - 1] == ' ' || line[at - 1] == '\t' || line[at - 1] == '　')

    private fun hasSpaceAfter(line: String, at: Int): Boolean =
        at < line.length && (line[at] == ' ' || line[at] == '\t' || line[at] == '　')

    private fun isDash(ch: Char): Boolean = ch == '—' || ch == '－' || ch == '-'

    /** 单破折号前面是句末标点时，才当它是署名分隔（避免误伤正文里的连接号） */
    private const val SENTENCE_ENDINGS = "。！？!?；;：:.…\"”』」）》"
}

/** 正文 + 出处的成对文本：编辑页与落库回调共用，避免两个裸字符串顺序混淆 */
data class QuoteText(
    val content: String = "",
    val source: String = "",
)
