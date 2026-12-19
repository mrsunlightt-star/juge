package com.juge.app.render

import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.juge.app.data.WidgetStyle

/**
 * 信纸正文：把文字一段段排进纸上的横线之间。
 *
 * 用户要求（2026-12-06）：
 * 1. 文字不能超出相邻两条横线之间的高度，像在真实信纸上手写；
 * 2. 方向从左往右，每行从横线起点开始；到纸边自动折到下一行；
 * 3. 每个文字行占一个横线间隔，行数用完就省略。
 *
 * 因此普通 `StaticLayout` 的「按 fontSpacing 连续排」不能直接用：纸上的横线间距是固定的，
 * 而字号是可调的。这里的做法是
 * 1. 先按用户字号建 `StaticLayout` 求出自然折行（尊重英文单词边界与用户换行）；
 * 2. 若行高超过横线间距，**等比缩小字号**直到「墨迹高度（ascent+descent）≤ 间隔」；
 * 3. 每个折行单独画：基线落在下一横线上方一点，整行墨迹恰好卡在两条横线之间。
 *
 * 几何来自素材实测（`ruled_letter.webp` 2048×2048）：13 条横线，
 * 首条 y=215、间距 142.83，换算成卡高比例见下面的常量。
 */
internal object RuledLetterRenderer {

    /** 首条横线的 y（占卡高比例）：215 / 2048 */
    const val FIRST_RULE_FRACTION = 215f / 2048f

    /** 横线间距（占卡高比例）：142.83 / 2048 */
    const val RULE_PITCH_FRACTION = 142.83f / 2048f

    /** 横线条数；相邻两条之间就是一个可写行，共 [RULE_COUNT] - 1 行（13 条线 → 12 行） */
    const val RULE_COUNT = 13

    /** 可写行数：横线之间的间隔数 */
    const val MAX_LINES = RULE_COUNT - 1

    /** 每行左右留白（占卡宽比例）：横线几乎铺满纸面，首字不贴纸边但也别缩进太多 */
    private const val TEXT_LEFT_FRACTION = 0.05f
    private const val TEXT_RIGHT_FRACTION = 0.95f

    /**
     * 行高上限占横线间距的比例。
     *
     * 留 10% 余量（上下各 5%）给墨迹的视觉呼吸，避免笔画顶到横线；
     * 同时把它当字号上限的判据——超过就缩小字号，而不是让字跨线。
     */
    private const val MAX_INK_FRACTION_OF_PITCH = 0.90f

    /** 基线离下一条横线的距离（占横线间距比例），即「字压在线上」的那点缝 */
    private const val BASELINE_GAP_FRACTION_OF_PITCH = 0.05f

    /** 排版安全区：第一行所在间隔的上沿到第 [MAX_LINES] 行间隔的下沿 */
    fun textRect(width: Float, height: Float): RectF {
        val left = width * TEXT_LEFT_FRACTION
        val right = width * TEXT_RIGHT_FRACTION
        val top = height * FIRST_RULE_FRACTION
        val bottom = top + height * RULE_PITCH_FRACTION * MAX_LINES
        return RectF(left, top, right, bottom)
    }

    /** 第 [index] 条横线的 y */
    fun ruleY(index: Int, height: Float): Float =
        height * (FIRST_RULE_FRACTION + RULE_PITCH_FRACTION * index)

    fun drawContent(scene: RenderScene) {
        val content = scene.quoteBody
        val source = scene.quoteSource
        if (content.isBlank() && source.isBlank()) return

        val style = scene.style
        val width = scene.targetWidth.toFloat()
        val height = scene.targetHeight.toFloat()
        val pitch = height * RULE_PITCH_FRACTION
        val textWidth = (width * (TEXT_RIGHT_FRACTION - TEXT_LEFT_FRACTION)).coerceAtLeast(1f)
        if (pitch <= 0f) return

        // 2026-12-19：底行不再整行让给出处，正文可以写满全部 12 个横向间隔；
        // 出处仍固定落在最底间隔的右端，末行正文遇到出处时让出右侧宽度。
        val hasSource = source.isNotBlank()
        val bodyLines = MAX_LINES

        val requestedSize = style.fontSizeSp * scene.scale * CardTextRenderer.FONT_SIZE_SCALE
        val paint = CardTextRenderer.createTextPaint(style, scene.context, requestedSize)
        val textSize = fitTextSize(paint, requestedSize, pitch)
        if (textSize <= 0.5f) return
        paint.textSize = textSize

        val sourcePaint = if (hasSource) CardTextRenderer.createSourceTextPaint(scene) else null
        val sourceText = sourcePaint?.let {
            TextUtils.ellipsize(source, it, textWidth, TextUtils.TruncateAt.END).toString()
        }.orEmpty()
        val sourceWidth = sourcePaint?.measureText(sourceText) ?: 0f
        val sourceGap = CardTextRenderer.SOURCE_SHARED_GAP_DP * scene.densityScale

        val fullLayout = buildLayout(content, paint, textWidth, style, maxLines = null)
        val layout = if (fullLayout.lineCount > bodyLines) {
            buildLayout(content, paint, textWidth, style, maxLines = bodyLines)
        } else {
            fullLayout
        }
        val drawnLines = layout.lineCount

        val descent = paint.fontMetrics.descent
        val baselineGap = pitch * BASELINE_GAP_FRACTION_OF_PITCH
        val left = width * TEXT_LEFT_FRACTION
        val right = width * TEXT_RIGHT_FRACTION

        val canvas = scene.canvas
        canvas.save()
        for (line in 0 until drawnLines) {
            // 最底一行若与出处共享，只允许排到出处左侧；超出部分用省略号收尾
            val sharesBottomLineWithSource = hasSource && line == MAX_LINES - 1
            val lineLimit = if (sharesBottomLineWithSource) {
                (textWidth - sourceWidth - sourceGap).coerceAtLeast(1f)
            } else {
                textWidth
            }
            var text = lineText(layout, content, line, paint, textWidth)
            if (sharesBottomLineWithSource) {
                text = TextUtils.ellipsize(text, paint, lineLimit, TextUtils.TruncateAt.END).toString()
            }
            if (text.isEmpty()) continue
            val baseline = ruleY(line + 1, height) - descent - baselineGap
            val x = when (style.textAlign.uppercase()) {
                "LEFT" -> left
                "RIGHT" -> left + lineLimit - paint.measureText(text)
                else -> left + (lineLimit - paint.measureText(text)) / 2f
            }
            canvas.save()
            // 兜底：即使字体度量与预期不符，也不让这一行的墨迹画到相邻间隔里
            canvas.clipRect(left, ruleY(line, height), left + lineLimit, ruleY(line + 1, height))
            canvas.drawText(text, x, baseline, paint)
            canvas.restore()
        }
        canvas.restore()

        if (sourcePaint != null) {
            if (sourceText.isNotEmpty()) {
                val sourceBaseline = ruleY(MAX_LINES, height) - sourcePaint.fontMetrics.descent - baselineGap
                // 出处固定右下角，不随正文对齐方式移动
                val sourceX = right - sourcePaint.measureText(sourceText)
                canvas.save()
                canvas.clipRect(left, ruleY(MAX_LINES - 1, height), right, ruleY(MAX_LINES, height))
                canvas.drawText(sourceText, sourceX, sourceBaseline, sourcePaint)
                canvas.restore()
            }
        }
    }

    private fun buildLayout(
        content: String,
        paint: TextPaint,
        textWidth: Float,
        style: WidgetStyle,
        maxLines: Int?,
    ): StaticLayout {
        val alignment = when (style.textAlign.uppercase()) {
            "LEFT" -> Layout.Alignment.ALIGN_NORMAL
            "RIGHT" -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        return StaticLayout.Builder
            .obtain(content, 0, content.length, paint, textWidth.toInt())
            .setAlignment(alignment)
            .setLineSpacing(0f, 1f)
            .setIncludePad(false)
            .apply {
                if (maxLines != null) {
                    setMaxLines(maxLines)
                    setEllipsize(android.text.TextUtils.TruncateAt.END)
                }
            }
            .build()
    }

    /**
     * 用户字号只在**不超过横线间距**时才原样使用；超了就按比例缩小。
     *
     * 字体度量与字号近似线性，先按比例缩一次、再校验一两次即可收敛。
     *
     * 刻意**不读** `lineSpacingMultiplier`：这里的行距由纸上的横线决定，用户调行距没有意义；
     * 若把它算进去，用户调一次行距字就缩一圈，反而像坏了。
     */
    private fun fitTextSize(
        paint: TextPaint,
        requestedSize: Float,
        pitch: Float,
    ): Float {
        val budget = pitch * MAX_INK_FRACTION_OF_PITCH
        var size = requestedSize
        repeat(3) {
            paint.textSize = size
            val ink = paint.fontMetrics.descent - paint.fontMetrics.ascent
            if (ink <= budget || ink <= 0f) return size
            size *= budget / ink
        }
        paint.textSize = size
        return size
    }

    /**
     * 一行的文字。
     *
     * 逐行 `drawText` 拿不到 `StaticLayout` 的省略号（它只标记 ellipsisCount，不改源文本），
     * 而被截断的行 `getLineEnd` 仍返回整行末尾；直接画会越过纸边、被兜底 clip 硬切。
     * 所以这里对截断行重新按宽度求省略号，和普通正文的收尾观感一致。
     */
    private fun lineText(
        layout: StaticLayout,
        content: String,
        line: Int,
        paint: TextPaint,
        textWidth: Float,
    ): String {
        val start = layout.getLineStart(line)
        val end = layout.getLineEnd(line)
        if (start >= end) return ""
        val slice = content.substring(start, end).trimEnd('\n')
        if (layout.getEllipsisCount(line) == 0) return slice
        return TextUtils.ellipsize(slice, paint, textWidth, TextUtils.TruncateAt.END).toString()
    }
}
