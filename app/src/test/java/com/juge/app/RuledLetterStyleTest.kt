package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.RenderScene
import com.juge.app.render.RuledLetterRenderer
import com.juge.app.render.traits
import com.juge.app.ui.adjust.canAdjustCardCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * 「信纸」（`p_ruled_letter`）：251×258 设计稿里的横线信纸，入库为 2048×2048 真透明整幅贴图。
 *
 * 产品要求（2026-12-06）：
 * 1. 归类**明信片风格**、默认 **4×4**；
 * 2. 文字像手写在真实信纸上：**每一行都落在相邻两条横线之间**，不跨线；
 * 3. 方向从左往右，行首贴横线起点，越过纸边自动折到下一行；
 * 4. 纸面、横线与纸外投影都在素材里——不铺背景色、不叠加代码投影、强制直角。
 *
 * 素材实测（2048×2048）：13 条横线，首条 y=215、间距 142.83（≈6.97% 卡高），
 * 纸面 x≈33~2014 / y 0~1984，四角透明。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RuledLetterStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val presetId = "p_ruled_letter"
    private val displayName = "信纸"
    private val resName = "ruled_letter"
    private val drawableId = R.drawable.ruled_letter
    private val shape = WidgetShape.RULED_LETTER

    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == presetId }

    private fun textBox(width: Int, height: Int): CardTextRenderer.TextBox {
        val scene = RenderScene(
            context = context,
            content = "",
            style = style,
            scale = 1f,
            densityScale = 1f,
            targetWidth = width,
            targetHeight = height,
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888),
        )
        return CardTextRenderer.textBoxFor(scene)
    }

    private fun decodeAsset(): Bitmap {
        val options = BitmapFactory.Options().apply { inScaled = false }
        return context.resources.openRawResource(drawableId).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("信纸 素材无法解码")
    }

    // ── 分类 / 尺寸 ────────────────────────────────────────────────────

    @Test
    fun `归类明信片风格且默认四比四`() {
        val (name, preset) = WidgetStyle.POSTCARD_RENDERED_PRESETS
            .singleOrNull { it.first == displayName }
            ?: error("信纸 应出现在明信片风格行")
        assertEquals(displayName, name)
        assertEquals(presetId, preset.presetId)
        assertEquals(WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
        assertEquals(shape, style.shape)
        assertEquals(displayName, shape.displayName)
        assertEquals(resName, style.presetImageResName)
        assertEquals(displayName, WidgetStyle.presetDisplayName(style))
        assertTrue("信纸 是会员风格", WidgetStyle.isProPreset(style))
    }

    // ── 素材 ────────────────────────────────────────────────────────────

    @Test
    fun `素材为 2048 方图且四角真透明`() {
        val bitmap = decodeAsset()
        try {
            assertEquals("信纸 素材应为 2048×2048 方图", 2048, bitmap.width)
            assertEquals("信纸 素材应为 2048×2048 方图", 2048, bitmap.height)
            val corners = listOf(
                bitmap.getPixel(0, 0),
                bitmap.getPixel(bitmap.width - 1, 0),
                bitmap.getPixel(0, bitmap.height - 1),
                bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
            )
            assertTrue(
                "信纸 四角必须为真透明（纸外是投影留白），实际 alpha=${corners.map(Color::alpha)}",
                corners.all { Color.alpha(it) < 16 },
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `素材横线位置与排版常量一致`() {
        // 排版常量是从素材实测来的；素材换版后这里会先失败，提醒同步改 RuledLetterRenderer。
        val bitmap = decodeAsset()
        try {
            val profile = DoubleArray(bitmap.height) { rowMeanLuminance(bitmap, it) }
            val rules = (0 until RuledLetterRenderer.RULE_COUNT).map { i ->
                val expected = bitmap.height * (
                    RuledLetterRenderer.FIRST_RULE_FRACTION +
                        RuledLetterRenderer.RULE_PITCH_FRACTION * i
                    )
                val lo = (expected - 14).toInt().coerceAtLeast(0)
                val hi = (expected + 15).toInt().coerceAtMost(bitmap.height)
                (lo until hi).minBy { profile[it] }
            }
            val first = bitmap.height * RuledLetterRenderer.FIRST_RULE_FRACTION
            val pitch = bitmap.height * RuledLetterRenderer.RULE_PITCH_FRACTION
            assertTrue(
                "首条横线实测 ${rules.first()} 与排版常量 ${first.toInt()} 偏差过大",
                abs(rules.first() - first) <= 6f,
            )
            for (i in 1 until rules.size) {
                val step = rules[i] - rules[i - 1]
                assertTrue(
                    "第 $i 条横线间距 $step 与排版常量 ${pitch.toInt()} 偏差过大",
                    abs(step - pitch) <= 4f,
                )
            }
        } finally {
            bitmap.recycle()
        }
    }

    // ── 可调项 ──────────────────────────────────────────────────────────

    @Test
    fun `整幅贴图在素材里 不铺底色且强制直角`() {
        assertEquals(Color.TRANSPARENT, style.backgroundColor)
        assertFalse(
            "纸面与投影就是素材本身，不能设背景色",
            WidgetStyle.supportsBackgroundColor(shape),
        )
        assertFalse(
            "底色铺整卡会在纸外露出一圈方角，不是文本区专用底板",
            WidgetStyle.hasTextAreaBackground(shape),
        )
        assertTrue("信纸 应跳过整卡投影", shape.traits().transparentCard)
        assertTrue("信纸 应强制直角", shape.traits().forcesSquareCorners)
        assertFalse(
            "信纸 强制直角时圆角步进器必须禁用",
            canAdjustCardCorner(shape),
        )
        assertFalse("信纸 不应声明整卡投影", shape.traits().cardShadow != null)
        assertFalse("素材由整卡铺图消费，不应走家族自己摆放", shape.traits().drawsOwnBackground)
    }

    // ── 正文落点 ────────────────────────────────────────────────────────

    @Test
    fun `正文安全区落在横线之间且左右贴纸面`() {
        for ((w, h) in listOf(2048 to 2048, 1125 to 1125, 250 to 250)) {
            val box = textBox(w, h)
            assertEquals(0.05f, box.left / w, 0.001f)
            assertEquals(0.95f, (box.left + box.width) / w, 0.001f)
            assertEquals(RuledLetterRenderer.FIRST_RULE_FRACTION, box.top / h, 0.001f)
            assertEquals(
                RuledLetterRenderer.RULE_PITCH_FRACTION * RuledLetterRenderer.MAX_LINES,
                box.height / h,
                0.001f,
            )
            assertFalse("信纸逐行落位，不需要字体自带首末行留白", box.includeFontPad)
        }
    }

    // ── 渲染结果 ────────────────────────────────────────────────────────

    /**
     * 核心验收：**每一行正文都完整落在自己的横线间隔里，且不碰线**。
     *
     * 判据（「墨迹」= 与空白信纸渲染结果差异显著的像素，见 [InkDiff]）：
     * 1. 间隔内（避开横线上下各 3px）至少有一行墨迹；
     * 2. 紧贴横线的 2px 带里没有任何墨迹——跨线的字会先在这里冒出来；
     * 3. 墨迹行数 ≤ 纸面可写行数。
     *
     * 为什么不直接按亮度判「墨」：素材本身有做旧斑点、纸边暗部，横线在纸边处也会偏深，
     * 单看亮度会把横线自己算成字。这里拿同一张素材的空白渲染当基线逐像素比对，只认**新增**的深色。
     */
    @Test
    fun `渲染出的正文逐行落在横线之间且不跨线`() {
        val sample = "生活不止眼前的苟且，还有诗和远方的田野，我们赤手空拳来到人世间，为找到那片海不顾一切。"
        // 参数是 **dp**，位图会按屏幕密度放大（xxhdpi 下 250dp → 1125px）
        for ((w, h) in listOf(250 to 250, 180 to 180)) {
            val bitmap = WidgetCanvasRenderer.render(context, w, h, sample, style)
            val baseline = WidgetCanvasRenderer.render(context, w, h, "", style)
            try {
                // WidgetCanvasRenderer 会按屏幕密度放大：几何一律以**位图**尺寸为准
                val pitch = bitmap.height * RuledLetterRenderer.RULE_PITCH_FRACTION
                val firstTop = bitmap.height * RuledLetterRenderer.FIRST_RULE_FRACTION
                val ink = InkDiff(bitmap, baseline)
                var linesWithInk = 0
                for (line in 0 until RuledLetterRenderer.MAX_LINES) {
                    val top = firstTop + line * pitch
                    val bottom = top + pitch
                    val inside = ((top + 3).toInt() until (bottom - 3).toInt())
                        .sumOf { ink.rowCount(it) }
                    if (inside > 0) linesWithInk++
                }
                // 横线上下各 2px 内不应有墨迹——跨线的字会先在这里冒出来
                for (rule in 0..RuledLetterRenderer.MAX_LINES) {
                    val ruleY = (firstTop + rule * pitch).toInt()
                    for (dy in 1..2) {
                        for (y in intArrayOf(ruleY - dy, ruleY + dy)) {
                            if (y in 1 until bitmap.height - 1) {
                                assertEquals(
                                    "$w×$h：正文跨过第 $rule 条横线（y=$y 有墨迹）",
                                    0,
                                    ink.rowCount(y),
                                )
                            }
                        }
                    }
                }
                assertTrue("$w×$h：正文至少应排出两行，实际 $linesWithInk 行", linesWithInk >= 2)
                assertTrue(
                    "$w×$h：正文行数超过纸面可写行数（$linesWithInk）",
                    linesWithInk <= RuledLetterRenderer.MAX_LINES,
                )
            } finally {
                bitmap.recycle()
                baseline.recycle()
            }
        }
    }

    @Test
    fun `每行起点贴纸面左侧`() {
        val sample = "第一行短句。第二行写长一点，用来确认自动换行之后仍然从纸面左边开始，" +
            "而不是居中、缩进或者留在上一行末尾。第三行继续写，确认每行都贴左边。"
        val bitmap = WidgetCanvasRenderer.render(context, 250, 250, sample, style)
        val baseline = WidgetCanvasRenderer.render(context, 250, 250, "", style)
        try {
            val pitch = bitmap.height * RuledLetterRenderer.RULE_PITCH_FRACTION
            val firstTop = bitmap.height * RuledLetterRenderer.FIRST_RULE_FRACTION
            val ink = InkDiff(bitmap, baseline)
            for (line in 0 until 2) {
                val top = (firstTop + line * pitch).toInt() + 3
                val bottom = (firstTop + (line + 1) * pitch).toInt() - 3
                val leftmost = (0 until bitmap.width).firstOrNull { x ->
                    (top until bottom).any { y -> ink.has(x, y) }
                }
                assertNotNull("第 $line 行应有墨迹", leftmost)
                val leftFraction = leftmost!!.toFloat() / bitmap.width
                assertTrue(
                    "第 $line 行起点 $leftFraction 偏离纸面左侧（应为 4%~13%）",
                    leftFraction in 0.04f..0.13f,
                )
            }
        } finally {
            bitmap.recycle()
            baseline.recycle()
        }
    }

    @Test
    fun `用户手动换行也各占一条横线间隔`() {
        // 「换行也是」——用户自己敲的换行必须让后一段从**下一条横线**开始，而不是接着上一行排
        val sample = "第一行。\n第二行。\n第三行。"
        val bitmap = WidgetCanvasRenderer.render(context, 250, 250, sample, style)
        val baseline = WidgetCanvasRenderer.render(context, 250, 250, "", style)
        try {
            val pitch = bitmap.height * RuledLetterRenderer.RULE_PITCH_FRACTION
            val firstTop = bitmap.height * RuledLetterRenderer.FIRST_RULE_FRACTION
            val ink = InkDiff(bitmap, baseline)
            for (line in 0 until 3) {
                val top = (firstTop + line * pitch).toInt() + 3
                val bottom = (firstTop + (line + 1) * pitch).toInt() - 3
                val count = (top until bottom).sumOf { ink.rowCount(it) }
                assertTrue("手动换行后第 $line 段应落在第 $line 条间隔里，实际墨迹 $count", count > 0)
            }
        } finally {
            bitmap.recycle()
            baseline.recycle()
        }
    }

    @Test
    fun `字号调到最大也不跨线`() {
        // 用户可以把字号拉到 48sp；此时必须自动缩小到「一行塞得进横线间距」，而不是画到线上
        val big = style.copy(fontSizeSp = 48f)
        val bitmap = WidgetCanvasRenderer.render(context, 250, 250, "大大的字也不能压线，不然就不好看了。", big)
        val baseline = WidgetCanvasRenderer.render(context, 250, 250, "", big)
        try {
            val pitch = bitmap.height * RuledLetterRenderer.RULE_PITCH_FRACTION
            val firstTop = bitmap.height * RuledLetterRenderer.FIRST_RULE_FRACTION
            val ink = InkDiff(bitmap, baseline)
            for (rulePx in 0..RuledLetterRenderer.MAX_LINES) {
                val y0 = (firstTop + rulePx * pitch).toInt()
                for (dy in 1..2) {
                    for (y in intArrayOf(y0 - dy, y0 + dy)) {
                        if (y in 1 until bitmap.height - 1) {
                            assertEquals(
                                "大字号下正文跨过第 $rulePx 条横线（y=$y 有墨迹）",
                                0,
                                ink.rowCount(y),
                            )
                        }
                    }
                }
            }
        } finally {
            bitmap.recycle()
            baseline.recycle()
        }
    }

    @Test
    fun `超长文本不画出纸面`() {
        val tooLong = "字".repeat(1200)
        val bitmap = WidgetCanvasRenderer.render(context, 250, 250, tooLong, style)
        val baseline = WidgetCanvasRenderer.render(context, 250, 250, "", style)
        try {
            val bottomLimit = (bitmap.height * (
                RuledLetterRenderer.FIRST_RULE_FRACTION +
                    RuledLetterRenderer.RULE_PITCH_FRACTION * RuledLetterRenderer.MAX_LINES
                )).toInt()
            val ink = InkDiff(bitmap, baseline)
            for (y in bottomLimit + 3 until bitmap.height) {
                assertEquals(
                    "超长文本画到了纸面下方（y=$y）",
                    0,
                    ink.rowCount(y),
                )
            }
            // 省略号收尾，但每一行都不越出纸面：右侧留白外不应有墨迹
            for (y in 0 until bitmap.height) {
                val rightEdge = (bitmap.width * 0.975f).toInt()
                for (x in rightEdge until bitmap.width) {
                    assertFalse("超长文本越过纸面右沿（x=$x, y=$y）", ink.has(x, y))
                }
            }
        } finally {
            bitmap.recycle()
            baseline.recycle()
        }
    }

    @Test
    fun `空白内容不画任何墨迹`() {
        val blank = WidgetCanvasRenderer.render(context, 250, 250, "", style)
        val spaces = WidgetCanvasRenderer.render(context, 250, 250, "   ", style)
        try {
            val ink = InkDiff(spaces, blank)
            assertEquals("只有空白的信纸不应排任何字", 0, ink.total)
        } finally {
            blank.recycle()
            spaces.recycle()
        }
    }

    @Test
    fun `信纸出处固定 16sp 不随正文字号缩放且字体跟随正文`() {
        val small = renderOnlySource(style.copy(fontSizeSp = 12f))
        val large = renderOnlySource(style.copy(fontSizeSp = 48f))
        val sans = renderOnlySource(style.copy(font = WidgetFont.SOURCE_HAN_SANS))
        val blank = WidgetCanvasRenderer.render(context, 250, 250, "", style)
        try {
            assertTrue("信纸没有画出出处", InkDiff(small, blank).total > 0)
            assertTrue("正文字号变化后信纸出处大小发生变化", samePixels(small, large))
            assertFalse("切换正文字体后信纸出处字形没有跟随", samePixels(small, sans))
        } finally {
            small.recycle()
            large.recycle()
            sans.recycle()
            blank.recycle()
        }
    }

    // ── 工具 ────────────────────────────────────────────────────────────

    private fun rowMeanLuminance(bitmap: Bitmap, y: Int): Double {
        var sum = 0.0
        var count = 0
        for (x in 300 until 1750) {
            sum += luminance(bitmap.getPixel(x, y))
            count++
        }
        return sum / count
    }

    /**
     * 「渲染后比空白信纸新增了多少墨」。
     *
     * 判据：同一像素的亮度比空白基线低 40 以上（正文墨色 #3B302A 亮度约 50，
     * 纸面约 200~235，半透明抗锯齿边缘会落在两者之间），且渲染后确实比纸面暗。
     * 这样素材自带的斑点、横线深色都不会被算进墨迹，只认真正画上去的字。
     */
    private class InkDiff(private val bitmap: Bitmap, private val baseline: Bitmap) {
        private val rows = IntArray(bitmap.height)
        val total: Int

        init {
            var sum = 0
            for (y in 0 until bitmap.height) {
                var count = 0
                for (x in 0 until bitmap.width) {
                    if (has(x, y)) count++
                }
                rows[y] = count
                sum += count
            }
            total = sum
        }

        fun rowCount(y: Int): Int = rows[y]

        fun has(x: Int, y: Int): Boolean {
            val c = bitmap.getPixel(x, y)
            if (Color.alpha(c) < 200) return false
            val after = luminanceOf(c)
            val before = luminanceOf(baseline.getPixel(x, y))
            return after < 150 && before - after > 40
        }

        private fun luminanceOf(color: Int): Double =
            0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)
    }

    private fun renderOnlySource(textStyle: WidgetStyle): Bitmap =
        WidgetCanvasRenderer.render(
            context = context,
            widthDp = 250,
            heightDp = 250,
            content = "",
            style = textStyle,
            source = "汪曾祺",
        )

    private fun samePixels(a: Bitmap, b: Bitmap): Boolean {
        if (a.width != b.width || a.height != b.height) return false
        val left = IntArray(a.width * a.height)
        val right = IntArray(b.width * b.height)
        a.getPixels(left, 0, a.width, 0, 0, a.width, a.height)
        b.getPixels(right, 0, b.width, 0, 0, b.width, b.height)
        return left.contentEquals(right)
    }

    private fun luminance(color: Int): Double =
        0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)
}
