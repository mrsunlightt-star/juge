package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.BluePostcardRenderer
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.traits
import com.juge.app.ui.adjust.canAdjustCardCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 蓝色便签明信片（`p_blue_postcard`）：设计稿 `蓝色便签.svg` 是 250×250 的
 * 白色方卡，底部一条 #07A4FF 圆角签条（x 2~248 / y 220~246，圆角 5、fill-opacity 0.84）
 * 写着一行白色手写字，上方整片留白。纯代码绘制（路线 A）。
 *
 * 本文件锁住产品要求的四件事：**归类明信片风格、默认 4×4**；
 * **白卡 + 底部蓝签条**（不是旧款蓝底便签）；**签条上的字是矢量、不变形**；正文不压签条。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BluePostcardStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_blue_postcard" }

    private fun render(widthDp: Int, heightDp: Int, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, widthDp, heightDp, content, style)

    @Test
    fun `蓝色便签明信片归类明信片风格且默认四比四`() {
        assertNotNull(
            "蓝色便签明信片应出现在明信片风格行",
            WidgetStyle.POSTCARD_CODE_PRESETS.firstOrNull { it.first == "蓝色便签明信片" },
        )
        assertEquals(
            "p_blue_postcard",
            WidgetStyle.POSTCARD_CODE_PRESETS.single { it.first == "蓝色便签明信片" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
        assertEquals(WidgetShape.BLUE_POSTCARD, style.shape)
        assertTrue("蓝色便签明信片是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("蓝色便签明信片", WidgetStyle.presetDisplayName(style))
        // 无素材：卡面、签条与手写字全部由代码绘制
        assertNull(style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `白卡与旧款蓝色便签是两款不同的风格`() {
        val legacy = WidgetStyle.PRESETS.single { it.presetId == "p_blue_note" }
        assertEquals(WidgetShape.BLUE_NOTE, legacy.shape)
        assertEquals(WidgetShape.BLUE_POSTCARD, style.shape)
        assertEquals(Color.WHITE, style.backgroundColor)
        assertEquals(0f, style.cornerRadiusDp, 0.001f) // 设计稿是直角白卡
        assertFalse("设计稿没有整卡投影", style.showCardShadow)
        assertTrue(WidgetStyle.supportsBackgroundColor(WidgetShape.BLUE_POSTCARD))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.BLUE_POSTCARD))
        assertTrue("直角白卡的圆角可以跟随用户设置", canAdjustCardCorner(WidgetShape.BLUE_POSTCARD))
        assertFalse(WidgetShape.BLUE_POSTCARD.traits().forcesSquareCorners)
    }

    @Test
    fun `卡面是白底且底部有一条蓝色签条`() {
        val bitmap = render(250, 250)
        try {
            // 正文留白区（上半）：纯白。设计稿卡面就是白色，蓝只在底部签条上。
            val upper = bitmap.getPixel(bitmap.width / 2, (bitmap.height * 0.45f).toInt())
            assertEquals(255, Color.alpha(upper))
            assertEquals(255, Color.red(upper))
            assertEquals(255, Color.green(upper))
            assertEquals(255, Color.blue(upper))

            // 签条中心：设计稿 #07A4FF @ 0.84 叠在白卡上 ≈ (47,179,255)
            val barY = (bitmap.height * (233f / 250f)).toInt()
            // 避开正中的白色手写字，取签条左侧一段纯色区域
            val bar = bitmap.getPixel((bitmap.width * 0.15f).toInt(), barY)
            assertEquals(255, Color.alpha(bar))
            assertTrue("签条应为蓝色，实际 $bar", Color.blue(bar) > 200 && Color.red(bar) < 120)
            assertEquals(47f, Color.red(bar).toFloat(), 12f)
            assertEquals(179f, Color.green(bar).toFloat(), 12f)
            assertEquals(255f, Color.blue(bar).toFloat(), 8f)

            // 签条高度：design y 220~246 = 10.4% 卡高；测签条上下沿
            val leftX = (bitmap.width * 0.02f).toInt() + 2
            val barTop = (0 until bitmap.height).first { y ->
                Color.blue(bitmap.getPixel(leftX, y)) > 200 && Color.red(bitmap.getPixel(leftX, y)) < 140
            }
            val barBottom = (bitmap.height - 1 downTo 0).first { y ->
                val c = bitmap.getPixel(leftX, y)
                Color.blue(c) > 200 && Color.red(c) < 140 && Color.alpha(c) == 255
            }
            assertEquals(bitmap.height * 0.88f, barTop.toFloat(), bitmap.height * 0.015f)
            assertEquals(bitmap.height * 0.984f, barBottom.toFloat(), bitmap.height * 0.02f)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `签条上的手写字是矢量且不横向变形`() {
        val outer = RectF(0f, 0f, 250f, 250f)
        val glyph = BluePostcardRenderer.glyphRect(outer)
        // 设计稿：字形包围盒 109.00×15.57，等比缩放后宽高比仍是 7.0
        assertEquals(7.0f, glyph.width() / glyph.height(), 0.05f)
        // 4×4 上字形在签条里居中
        val bar = BluePostcardRenderer.barRect(outer)
        assertEquals(bar.centerX(), glyph.centerX(), 0.5f)
        assertEquals(bar.centerY(), glyph.centerY(), 0.5f)
        assertTrue("字形不能撑出签条", glyph.top >= bar.top && glyph.bottom <= bar.bottom)

        // 拖成 4×2 时签条变扁，但字形仍按高度等比缩放，宽高比不变
        val wideOuter = RectF(0f, 0f, 250f, 110f)
        val wideGlyph = BluePostcardRenderer.glyphRect(wideOuter)
        assertEquals(7.0f, wideGlyph.width() / wideGlyph.height(), 0.05f)
        assertTrue("字形不能撑出签条", wideGlyph.left >= BluePostcardRenderer.barRect(wideOuter).left)
    }

    @Test
    fun `签条里的手写字是白色`() {
        val bitmap = render(250, 250)
        try {
            // 签条区域内应有白色字形像素：设计稿的签条文字是白色
            val bar = BluePostcardRenderer.barRect(RectF(0f, 0f, 250f, 250f))
            var white = 0
            for (y in bar.top.toInt() until bar.bottom.toInt()) {
                for (x in bar.left.toInt() until bar.right.toInt()) {
                    val c = bitmap.getPixel(x, y)
                    if (Color.alpha(c) == 255 &&
                        Color.red(c) > 230 && Color.green(c) > 240 && Color.blue(c) > 250
                    ) {
                        white++
                    }
                }
            }
            assertTrue("签条里应有白色手写字，实际白色像素 $white", white > 200)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `正文安全区落在签条上方的白色留白里`() {
        val outer = RectF(0f, 0f, 250f, 250f)
        val text = BluePostcardRenderer.textRect(outer)
        assertEquals(20f, text.left, 0.01f) // x 8%
        assertEquals(230f, text.right, 0.01f) // x 92%
        assertEquals(20f, text.top, 0.01f) // y 8%
        assertEquals(210f, text.bottom, 0.01f) // y 84%，签条上沿 88% 之上
        assertTrue(
            "正文下沿必须停在签条上沿之上",
            text.bottom < BluePostcardRenderer.barRect(outer).top,
        )

        val bitmap = render(250, 250, "世界是多彩的")
        try {
            // 正文墨迹不能落进签条：扫签条区找深色像素（深灰正文 #3A3A3C）
            val bar = BluePostcardRenderer.barRect(RectF(0f, 0f, 250f, 250f))
            var dark = 0
            for (y in bar.top.toInt() until bar.bottom.toInt()) {
                for (x in bar.left.toInt() until bar.right.toInt()) {
                    val c = bitmap.getPixel(x, y)
                    if (Color.alpha(c) > 200 && Color.red(c) < 120 && Color.green(c) < 120 && Color.blue(c) < 120) {
                        dark++
                    }
                }
            }
            assertEquals("正文不应压到签条上", 0, dark)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `正文字号与安全区能排下常见金句`() {
        val scene = com.juge.app.render.RenderScene(
            context = context,
            content = "",
            style = style,
            scale = 1f,
            densityScale = 1f,
            targetWidth = 250,
            targetHeight = 250,
            bitmap = Bitmap.createBitmap(250, 250, Bitmap.Config.ARGB_8888),
        )
        try {
            val box = CardTextRenderer.textBoxFor(scene)
            assertTrue("正文区应保留足够宽度", box.width / 250f >= 0.80f)
            assertTrue("正文区应保留足够高度", box.height / 250f >= 0.70f)
        } finally {
            scene.bitmap.recycle()
        }
    }
}
