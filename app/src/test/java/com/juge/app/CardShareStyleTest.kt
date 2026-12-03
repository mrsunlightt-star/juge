package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.CardWindowRenderer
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
 * 卡片分享：250×250 的方形明信片，设计稿在 `句阁设计素材/` 下。
 *
 * 设计稿实测（258 画布 / 卡片 250 / 偏移 (4,2)）：
 * - 卡片分享：图片容器 x 4%~96.4% / y 3.2%~56%，正文区在图片与底部数据栏（y 91.2%~100%）之间。
 *
 * 这里锁住几何对位、背景颜色、图片替换和设计稿投影（dy=2 / σ=2 / 25% 黑）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardShareStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val shareStyle: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_share_card" }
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
    fun `图片裁切比例与图片容器一致`() {
        // 容器是 x 全宽 / y 0~56%，比例 = 250 / 140 ≈ 1.7857
        assertEquals(1.7857f, ShareCardRenderer.imageAspectRatio(), 0.002f)
        assertEquals(
            ShareCardRenderer.imageAspectRatio(),
            CardWindowRenderer.imageAspectRatio(WidgetShape.SHARE_CARD)!!,
            0.0001f,
        )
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

    // ── 投影 ────────────────────────────────────────────────────────────

    @Test
    fun `卡片分享保留设计稿的投影`() {
        val style = shareStyle
        assertTrue("卡片分享应打开卡片投影（设计稿带 dy=2/σ=2/25% 黑的投影）", style.showCardShadow)
        val shadow = style.shape.traits().cardShadow
        assertNotNull("卡片分享的投影应按设计稿参数绘制，而不是通用柔影", shadow)
        assertEquals("卡片分享的投影偏移 dy", 2f, shadow!!.dyDp, 0.001f)
        assertEquals("卡片分享的投影 σ", 2f, shadow.sigmaDp, 0.001f)
        assertEquals("卡片分享的投影是 25% 黑", 0x40000000, shadow.color)
    }

    @Test
    fun `投影按设计稿画在卡片外侧且内缩够用`() {
        for ((name, style) in listOf("卡片分享" to shareStyle)) {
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
    fun `卡片分享归类明信片风格且默认 4×4`() {
        assertNotNull(
            "卡片分享应出现在明信片风格行",
            WidgetStyle.POSTCARD_RENDERED_PRESETS.firstOrNull { it.first == "卡片分享" },
        )
        assertEquals(WidgetDisplaySize.SQUARE_4X4, shareStyle.bestDisplaySize)
        assertTrue(WidgetStyle.isProPreset(shareStyle))
        assertTrue(WidgetStyle.supportsBackgroundColor(WidgetShape.SHARE_CARD))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.SHARE_CARD))
    }

    @Test
    fun `卡片分享正文区的行数预算放宽底部余量`() {
        assertEquals(2f, ShareCardRenderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            "放宽后的余量必须小于通用默认值，否则这个常量没有意义",
            ShareCardRenderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }
}
