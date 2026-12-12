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
}
