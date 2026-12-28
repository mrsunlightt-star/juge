package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.FuCardRenderer
import com.juge.app.render.RenderScene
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
 * 福（`p_fu`）：设计稿是 258×133 画布，白色 250×125 卡片左侧带朱砂底米白书法「福」字块，
 * 右侧留白排正文。纯代码绘制（路线 A），书法轮廓是矢量 `fu_calligraphy`。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FuCardStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_fu" }

    private fun render(widthDp: Int, heightDp: Int, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, widthDp, heightDp, content, style)

    @Test
    fun `福归类经典风格且默认四比二`() {
        assertNotNull("福应出现在经典风格行", WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "福" })
        assertEquals(
            "p_fu",
            WidgetStyle.CLASSIC_PRESETS.single { it.first == "福" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(WidgetShape.FU_CARD, style.shape)
        assertTrue("福是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("福", WidgetStyle.presetDisplayName(style))
        assertNull(style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `福卡与红块按设计稿比例落位`() {
        val outer = RectF(0f, 0f, 258f, 133f)
        val card = FuCardRenderer.cardRect(outer)
        assertEquals(4f, card.left, 0.01f)
        assertEquals(254f, card.right, 0.01f)
        assertEquals(0f, card.top, 0.01f)
        assertEquals(125f, card.bottom, 0.01f)

        val panel = FuCardRenderer.panelRect(outer)
        assertEquals(7f, panel.left, 0.01f)
        assertEquals(99f, panel.right, 0.01f)
        assertEquals(6f, panel.top, 0.01f)
        assertEquals(119f, panel.bottom, 0.01f)

        val glyph = FuCardRenderer.glyphRect(outer)
        assertEquals(12.296f, glyph.left, 0.02f)
        assertEquals(18.36f, glyph.top, 0.02f)
        assertEquals(81.536f, glyph.width(), 0.02f)
        assertEquals(84.64f, glyph.height(), 0.02f)
    }

    @Test
    fun `书法字形保持设计比例且落在红块内`() {
        val designAspect = 81.536f / 84.64f
        listOf(
            RectF(0f, 0f, 250f, 110f),
            RectF(0f, 0f, 250f, 250f),
        ).forEach { outer ->
            val panel = FuCardRenderer.panelRect(outer)
            val glyph = FuCardRenderer.glyphRect(outer)
            assertEquals(designAspect, glyph.width() / glyph.height(), 0.001f)
            assertTrue(glyph.left > panel.left && glyph.right < panel.right)
            assertTrue(glyph.top > panel.top && glyph.bottom < panel.bottom)
        }
    }

    @Test
    fun `正文安全区在红块右侧且不越出白卡`() {
        val outer = RectF(0f, 0f, 250f, 110f)
        val card = FuCardRenderer.cardRect(outer)
        val panel = FuCardRenderer.panelRect(outer)
        val text = FuCardRenderer.textRect(outer)

        assertTrue("正文不能压到红色福块", text.left > panel.right)
        assertTrue("正文左沿应在卡面内", text.left > card.left)
        assertTrue("正文右沿应在卡面内", text.right < card.right)
        assertTrue("正文下沿应在卡面内", text.bottom < card.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / card.width() >= 0.50f)
        assertTrue("正文区应保留足够高度", text.height() / card.height() >= 0.70f)
    }

    @Test
    fun `正文安全区被 CardTextRenderer 采纳`() {
        val scene = RenderScene(
            context = context,
            content = "",
            style = style,
            scale = 1f,
            densityScale = 1f,
            targetWidth = 250,
            targetHeight = 110,
            bitmap = Bitmap.createBitmap(250, 110, Bitmap.Config.ARGB_8888),
        )
        try {
            val box = CardTextRenderer.textBoxFor(scene)
            val expected = FuCardRenderer.textRect(scene.outerRect)
            assertEquals(expected.left, box.left, 0.01f)
            assertEquals(expected.top, box.top, 0.01f)
            assertEquals(expected.width(), box.width, 0.01f)
            assertEquals(expected.height(), box.height, 0.01f)
        } finally {
            scene.bitmap.recycle()
        }
    }

    @Test
    fun `渲染出白卡朱砂福块与米白书法且卡外透明`() {
        val bitmap = render(250, 110, "生活不止眼前的苟且")
        try {
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 110f
            val outer = RectF(0f, 0f, 250f, 110f)

            val white = bitmap.getPixel((245f * sx).toInt(), (40f * sy).toInt())
            assertTrue(
                "右侧应为白色卡面",
                Color.alpha(white) == 255 && Color.red(white) > 240 && Color.green(white) > 240,
            )
            val outside = Color.alpha(bitmap.getPixel(0, bitmap.height / 2))
            assertTrue("卡面左侧应透出透明投影区，实际 alpha=$outside", outside < 16)

            val panel = FuCardRenderer.panelRect(outer)
            val red = bitmap.getPixel(
                ((panel.right - panel.width() * 0.05f) * sx).toInt(),
                (panel.centerY() * sy).toInt(),
            )
            assertTrue(
                "福块应为印泥朱 #B23A2E，实际 #${Integer.toHexString(red)}",
                Color.red(red) in 165..188 && Color.green(red) in 42..72 && Color.blue(red) in 32..60,
            )

            val glyph = FuCardRenderer.glyphRect(outer)
            var light = 0
            for (y in (glyph.top * sy).toInt() until (glyph.bottom * sy).toInt()) {
                for (x in (glyph.left * sx).toInt() until (glyph.right * sx).toInt()) {
                    val c = bitmap.getPixel(x, y)
                    if (Color.alpha(c) == 255 && Color.red(c) > 225 && Color.green(c) > 220 && Color.blue(c) > 180) light++
                }
            }
            assertTrue("福块内应画上米白书法字形，实际 $light", light > 300)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `福卡支持换色圆角与自定义背景图`() {
        assertTrue("卡面可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.FU_CARD))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.FU_CARD))
        assertTrue(canAdjustCardCorner(WidgetShape.FU_CARD))
        assertFalse(WidgetShape.FU_CARD.traits().forcesSquareCorners)
        assertEquals(0f, style.cornerRadiusDp, 0.001f)
        assertEquals(Color.WHITE, style.backgroundColor)
    }
}
