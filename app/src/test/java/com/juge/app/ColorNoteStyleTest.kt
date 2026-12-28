package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.ColorNoteRenderer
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
 * 彩色便签（`p_color_note`）：设计稿 `彩色便签.svg` 是 258×133 的画布，
 * 卡面 `<rect x=4 y=0 w=250 h=125 rx=5 fill=#6F8BEF>`（2026-12-28 起压到品牌靛 #2B5B84），左上角一枚白色「#1」字形，
 * 卡面外沿挂 `dy=4 / σ=2 / 25% 黑` 的投影。纯代码绘制（路线 A）。
 *
 * 本文件锁住产品要求的四件事：**归类经典风格、默认 4×2**；
 * **蓝紫卡面与左上角标**；**角标是矢量、不会被拉扁**；正文不压角标。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorNoteStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_color_note" }

    private fun render(widthDp: Int, heightDp: Int, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, widthDp, heightDp, content, style)

    @Test
    fun `彩色便签归类经典风格且默认四比二`() {
        assertNotNull(
            "彩色便签应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "彩色便签" },
        )
        assertEquals(
            "p_color_note",
            WidgetStyle.CLASSIC_PRESETS.single { it.first == "彩色便签" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(WidgetShape.COLOR_NOTE, style.shape)
        assertTrue("彩色便签是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("彩色便签", WidgetStyle.presetDisplayName(style))
        // 无素材：卡面、投影与角标全部由代码绘制
        assertNull(style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `卡面是品牌靛蓝且留出投影边距`() {
        assertEquals(Color.parseColor("#2B5B84"), style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp, 0.001f) // 设计稿 rx=5 / 258
        assertFalse("设计稿投影由 ColorNoteRenderer 画在卡面外沿", style.showCardShadow)
        // 卡面外那圈要给投影留位置，不能铺底色
        assertTrue(WidgetShape.COLOR_NOTE.traits().transparentCard)
        assertTrue("卡面可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.COLOR_NOTE))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.COLOR_NOTE))
        assertTrue(canAdjustCardCorner(WidgetShape.COLOR_NOTE))
        assertFalse(WidgetShape.COLOR_NOTE.traits().forcesSquareCorners)
    }

    @Test
    fun `卡面与角标按设计稿比例落位`() {
        val outer = RectF(0f, 0f, 258f, 133f)
        val card = ColorNoteRenderer.cardRect(outer)
        assertEquals(4f, card.left, 0.01f)
        assertEquals(254f, card.right, 0.01f)
        assertEquals(0f, card.top, 0.01f)
        assertEquals(125f, card.bottom, 0.01f)

        val glyph = ColorNoteRenderer.glyphRect(outer)
        assertEquals(14.3409f, glyph.left, 0.02f)
        assertEquals(9.45455f, glyph.top, 0.02f)
        assertEquals(18.8956f, glyph.width(), 0.02f)
        assertEquals(14.54545f, glyph.height(), 0.02f)
    }

    @Test
    fun `角标是矢量且不随组件比例拉扁`() {
        val designAspect = 18.8956f / 14.54545f
        listOf(
            RectF(0f, 0f, 250f, 110f),
            RectF(0f, 0f, 250f, 250f),
        ).forEach { outer ->
            val glyph = ColorNoteRenderer.glyphRect(outer)
            assertEquals("角标宽高比应保持设计稿比例", designAspect, glyph.width() / glyph.height(), 0.01f)
        }
    }

    @Test
    fun `正文安全区落在角标下方且不越出卡面`() {
        val outer = RectF(0f, 0f, 250f, 110f)
        val card = ColorNoteRenderer.cardRect(outer)
        val glyph = ColorNoteRenderer.glyphRect(outer)
        val text = ColorNoteRenderer.textRect(outer)

        assertTrue("正文不能压到角标", text.top >= glyph.bottom)
        assertTrue("正文左沿应在卡面内", text.left > card.left)
        assertTrue("正文右沿应在卡面内", text.right < card.right)
        assertTrue("正文下沿应在卡面内", text.bottom < card.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / card.width() >= 0.80f)
        assertTrue("正文区应保留足够高度", text.height() / card.height() >= 0.60f)
    }

    @Test
    fun `渲染出靛蓝卡面与白色角标且卡外透明`() {
        val bitmap = render(250, 110, "生活不止眼前的苟且")
        try {
            // 取右上角卡面：正文居中、角标在左上，这里没有字覆盖
            val center = bitmap.getPixel((bitmap.width * 0.9f).toInt(), (bitmap.height * 0.12f).toInt())
            assertEquals(255, Color.alpha(center))
            assertTrue("卡面红通道应接近 #2B，实际 ${Color.red(center)}", kotlin.math.abs(Color.red(center) - 0x2B) <= 6)
            assertTrue("卡面绿通道应接近 #5B，实际 ${Color.green(center)}", kotlin.math.abs(Color.green(center) - 0x5B) <= 6)
            assertTrue("卡面蓝通道应接近 #84，实际 ${Color.blue(center)}", kotlin.math.abs(Color.blue(center) - 0x84) <= 6)

            // 卡面左侧那 4/258 的留白是投影区，最左一列必须透明（卡面没有铺满整幅）
            assertEquals(0, Color.alpha(bitmap.getPixel(0, bitmap.height / 2)))

            // 角标区域内应有接近纯白的字形像素
            val glyph = ColorNoteRenderer.glyphRect(RectF(0f, 0f, 250f, 110f))
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 110f
            var white = 0
            for (y in (glyph.top * sy).toInt() until (glyph.bottom * sy).toInt()) {
                for (x in (glyph.left * sx).toInt() until (glyph.right * sx).toInt()) {
                    val c = bitmap.getPixel(x, y)
                    if (Color.alpha(c) == 255 && Color.red(c) > 235 && Color.green(c) > 235 && Color.blue(c) > 235) {
                        white++
                    }
                }
            }
            assertTrue("角标里应有白色字形像素，实际 $white", white > 50)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `正文安全区不受字号影响地留在角标之下`() {
        val styled = style.copy(fontSizeSp = 30f)
        val outer = RectF(0f, 0f, 250f, 110f)
        val text = CardTextRenderer.textBoxFor(
            com.juge.app.render.RenderScene(
                context = context,
                content = "",
                style = styled,
                scale = 1f,
                densityScale = 1.5f,
                targetWidth = 375,
                targetHeight = 165,
                bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888),
            ),
        )
        val expected = ColorNoteRenderer.textRect(RectF(0f, 0f, 375f, 165f))
        assertEquals(expected.top, text.top, 0.5f)
        assertTrue("正文安全区在角标下方", text.top > outer.top)
    }
}
