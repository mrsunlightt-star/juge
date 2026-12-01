package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.CardWindowRenderer
import com.juge.app.render.GreenNoteRenderer
import com.juge.app.render.ShareCardRenderer
import com.juge.app.render.traits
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
import java.io.File

/**
 * 卡片分享 / 绿色便签：两款 250×250 的方形明信片，设计稿在 `句阁设计素材/` 下。
 *
 * 设计稿实测（258 画布 / 卡片 250 / 偏移 (4,2)）：
 * - 卡片分享：图片容器 x 4%~96.4% / y 3.2%~56%，正文区在图片与底部数据栏（y 91.2%~100%）之间；
 * - 绿色便签：白卡 + 底部绿色标题条 #3BD177（高 24/250），分割线 #E5E5E5 在 y 224.75/250，
 *   正文区在上方，可以铺图当背景。
 *
 * 这里锁住四件事：几何对位、两款都随「背景颜色」换色、图/填充图可被用户替换、
 * 设计稿的投影（当时按 dy=2 / σ=2 / 25% 黑还原）确实画出来了。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardShareGreenNoteTest {

    private val context = RuntimeEnvironment.getApplication()

    private val shareStyle: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_share_card" }
    private val greenStyle: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_green_note" }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 250, content, style)

    // ── 几何 ────────────────────────────────────────────────────────────

    @Test
    fun `卡片分享的图片容器与正文区按设计稿比例`() {
        val outer = android.graphics.RectF(0f, 0f, 1000f, 1000f)
        val image = ShareCardRenderer.imageRect(outer)
        val text = ShareCardRenderer.textRect(outer)
        val stats = ShareCardRenderer.statsStripRect(outer)

        // 设计稿：图片容器 x 全宽（照片出血到卡片左右边）/ y 0~140（250 画布）→ 0~56%
        assertEquals(0f, image.left / 1000f, 0.002f)
        assertEquals(1000f, image.right, 0.002f)
        assertEquals(0f, image.top / 1000f, 0.002f)
        assertEquals(0.560f, image.bottom / 1000f, 0.002f)

        // 数据栏占位条带在底部 24/250 = 9.6%
        assertEquals(0.096f, stats.height() / 1000f, 0.002f)
        assertEquals(1000f, stats.bottom, 0.001f)

        // 字形本身落在设计稿实测的包围盒里（x 5.6%~92% / y 91.6%~99.6%）
        val glyph = ShareCardRenderer.statsRect(outer)
        assertEquals(0.056f, glyph.left / 1000f, 0.002f)
        assertEquals(0.920f, glyph.right / 1000f, 0.002f)
        assertEquals(0.916f, glyph.top / 1000f, 0.002f)
        assertEquals(0.996f, glyph.bottom / 1000f, 0.002f)

        // 正文整块落在图片容器与数据栏之间，且保留足够可用面积
        assertTrue("正文区不得越进图片容器", text.top >= image.bottom)
        assertTrue("正文区不得压到数据栏", text.bottom <= stats.top)
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.75f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.20f)
    }

    @Test
    fun `绿色便签的标题条与正文区按设计稿比例`() {
        val outer = android.graphics.RectF(0f, 0f, 1000f, 1000f)
        val footer = GreenNoteRenderer.footerRect(outer)
        val body = GreenNoteRenderer.bodyRect(outer)
        val text = GreenNoteRenderer.textRect(outer)

        // 设计稿：绿色标题条 y 228~252（画布）→ 卡面 226~250，高 24/250 = 9.6%
        assertEquals(0.096f, footer.height() / 1000f, 0.002f)
        assertEquals(1000f, footer.bottom, 0.001f)
        assertEquals(footer.top, body.bottom, 0.001f)

        // 正文落在标题条上方，四边留白，不贴卡边
        assertTrue("正文区不得压到绿色标题条", text.bottom <= footer.top)
        assertTrue("正文应留出上下左右的呼吸", text.left > outer.left && text.right < outer.right)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.70f)
    }

    @Test
    fun `图片与填充图的裁切比例与各自的区域一致`() {
        // 容器是 x 全宽 / y 0~56%，比例 = 250 / 140 ≈ 1.7857
        assertEquals(1.7857f, ShareCardRenderer.imageAspectRatio(), 0.002f)
        assertEquals(
            ShareCardRenderer.imageAspectRatio(),
            CardWindowRenderer.imageAspectRatio(WidgetShape.SHARE_CARD)!!,
            0.0001f,
        )
        // 绿色便签的填充区比整卡扁一点：扣掉标题条后 ≈1.106
        assertEquals(1.1062f, GreenNoteRenderer.bodyAspectRatio(), 0.002f)
        assertEquals(
            GreenNoteRenderer.bodyAspectRatio(),
            GreenNoteRenderer.bodyAspectRatio(WidgetShape.GREEN_NOTE)!!,
            0.0001f,
        )
        // 整卡铺图的形状仍然按组件整体比例裁
        assertEquals(null, GreenNoteRenderer.bodyAspectRatio(WidgetShape.RECTANGLE))
    }

    // ── 换色 ────────────────────────────────────────────────────────────

    @Test
    fun `卡片分享换色只改卡面，图片仍在容器里、数据栏不变色`() {
        val tint = Color.rgb(255, 241, 214)
        val bitmap = render(shareStyle.copy(backgroundColor = tint))
        try {
            // 正文区（图片下方、数据栏上方）应跟随背景色
            val bodyColor = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.72f).toInt(),
            )
            assertEquals("正文区应跟随背景色", tint, bodyColor)

            // 图片容器内部仍是照片，不应被底色盖掉
            val inImage = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.30f).toInt(),
            )
            assertTrue("图片容器内不应被底色盖掉", inImage != tint)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `绿色便签换色改卡面，绿色标题条保持设计稿颜色`() {
        val tint = Color.rgb(232, 244, 236)
        val bitmap = render(greenStyle.copy(backgroundColor = tint))
        try {
            // 标题条颜色是这款的识别色：不随卡面底色变
            val footerColor = bitmap.getPixel(
                (bitmap.width * 0.12f).toInt(),
                (bitmap.height * 0.96f).toInt(),
            )
            assertEquals("绿色标题条应保持 #3BD177", Color.rgb(0x3B, 0xD1, 0x77), footerColor)

            // 没选填充图时，正文区就是整片卡面底色——这正是「背景颜色可自定义」的可见效果
            val bodyColor = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.35f).toInt(),
            )
            assertEquals("未铺图时正文区应跟随背景色", tint, bodyColor)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 替换 ────────────────────────────────────────────────────────────

    @Test
    fun `卡片分享的图片可被用户替换`() {
        val file = File(context.cacheDir, "share-card-custom.png")
        val custom = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        custom.eraseColor(Color.RED)
        file.outputStream().use { custom.compress(Bitmap.CompressFormat.PNG, 100, it) }
        custom.recycle()

        val bitmap = render(
            shareStyle.copy(
                backgroundImagePath = file.absolutePath,
                bgImageScaleMode = com.juge.app.data.ImageScaleMode.CENTER_CROP,
            )
        )
        try {
            assertEquals(
                "图片容器应显示用户自选的图片",
                Color.RED,
                bitmap.getPixel((bitmap.width * 0.5f).toInt(), (bitmap.height * 0.30f).toInt()),
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `绿色便签的正文区可被图片填充，且不盖住绿色标题条`() {
        val file = File(context.cacheDir, "green-note-fill.png")
        val custom = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        custom.eraseColor(Color.BLUE)
        file.outputStream().use { custom.compress(Bitmap.CompressFormat.PNG, 100, it) }
        custom.recycle()

        val bitmap = render(greenStyle.copy(backgroundImagePath = file.absolutePath))
        try {
            assertEquals(
                "正文区应显示填充图",
                Color.BLUE,
                bitmap.getPixel((bitmap.width * 0.5f).toInt(), (bitmap.height * 0.30f).toInt()),
            )
            assertEquals(
                "填充图不得盖住绿色标题条",
                Color.rgb(0x3B, 0xD1, 0x77),
                bitmap.getPixel((bitmap.width * 0.12f).toInt(), (bitmap.height * 0.96f).toInt()),
            )
        } finally {
            bitmap.recycle()
        }
    }

    // ── 投影 ────────────────────────────────────────────────────────────

    @Test
    fun `两款都保留设计稿的投影`() {
        for ((name, style) in listOf("卡片分享" to shareStyle, "绿色便签" to greenStyle)) {
            assertTrue("$name 应打开卡片投影（设计稿带 dy=2/σ=2/25% 黑的投影）", style.showCardShadow)
            val shadow = style.shape.traits().cardShadow
            assertNotNull("$name 的投影应按设计稿参数绘制，而不是通用柔影", shadow)
            assertEquals("$name 的投影偏移 dy", 2f, shadow!!.dyDp, 0.001f)
            assertEquals("$name 的投影 σ", 2f, shadow.sigmaDp, 0.001f)
            assertEquals("$name 的投影是 25% 黑", 0x40000000, shadow.color)
        }
    }

    @Test
    fun `投影按设计稿画在卡片外侧且内缩够用`() {
        for ((name, style) in listOf("卡片分享" to shareStyle, "绿色便签" to greenStyle)) {
            val bitmap = render(style)
            try {
                val centreX = bitmap.width / 2
                // 卡片下沿 = 位图下沿 - 内缩。内缩量由 CardShadow.insetDp 推出，
                // 这里按同一条公式反算，再从卡下沿往下找出最深的一行投影。
                val shadow = style.shape.traits().cardShadow!!
                val densityScale = bitmap.width / 250f
                val cardBottom = bitmap.height - (shadow.insetDp * densityScale).toInt()
                val darkest = (cardBottom until bitmap.height).minOf { y ->
                    Color.luminance(bitmap.getPixel(centreX, y))
                }
                assertTrue(
                    "$name 卡片下沿外侧应有投影，实测最深亮度 $darkest",
                    darkest < 0.97f,
                )
                // 投影必须**收在图内**：卡下沿之外的最后一行应当几乎回到透明/壁纸，
                // 否则说明位图边界把投影硬切了一刀
                val lastRow = bitmap.getPixel(centreX, bitmap.height - 1)
                assertTrue(
                    "$name 的投影尾部应被 3σ 收干净，末行 rgba=$lastRow",
                    Color.alpha(lastRow) < 40,
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    // ── 归类 / 尺寸 / 文案 ──────────────────────────────────────────────

    @Test
    fun `两款归类明信片风格且默认 4×4`() {
        for ((name, style) in listOf("卡片分享" to shareStyle, "绿色便签" to greenStyle)) {
            assertNotNull(
                "$name 应出现在明信片风格行",
                WidgetStyle.POSTCARD_RENDERED_PRESETS.firstOrNull { it.first == name },
            )
            assertEquals("$name 默认尺寸应为 4×4", WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
            assertTrue("$name 是会员专属", WidgetStyle.isProPreset(style))
        }
    }

    @Test
    fun `两款都可以换背景颜色`() {
        // 产品要求「保留组件背景颜色可以自定义更换」
        assertTrue(WidgetStyle.supportsBackgroundColor(WidgetShape.SHARE_CARD))
        assertTrue(WidgetStyle.supportsBackgroundColor(WidgetShape.GREEN_NOTE))
        // 绿色便签的底色只作用于正文区（标题条永远是绿色），文案要写明这一点
        assertTrue(WidgetStyle.hasTextAreaBackground(WidgetShape.GREEN_NOTE))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.SHARE_CARD))
    }

    @Test
    fun `正文区的行数预算按各自的框放宽底部余量`() {
        assertEquals(2f, ShareCardRenderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertEquals(2f, GreenNoteRenderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            "放宽后的余量必须小于通用默认值，否则这个常量没有意义",
            ShareCardRenderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }
}
