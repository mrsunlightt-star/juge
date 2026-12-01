package com.juge.app

import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.PictureWorldRenderer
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

/**
 * 画中世界：卡面里嵌图片容器，图片容器下方是文本容器。
 *
 * 设计稿（`句阁设计素材/画中世界.png`，250×250）实测：图片容器含 1px #C9C9C9 描边，
 * x 10~240 / y 8~179；文本容器是图片下方的整幅卡面（y 180~248），与卡面同色。
 * 这里钉住三件事：几何对位、正文不越进图片容器、换色只改卡面而图片仍在容器里。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PictureWorldRenderTest {

    private val style: WidgetStyle =
        WidgetStyle.PRESETS.single { it.presetId == "p_picture_world" }

    @Test
    fun `图片容器与文本容器的几何按设计稿比例`() {
        val outer = RectF(0f, 0f, 1000f, 1000f)
        val image = PictureWorldRenderer.imageRect(outer)
        val text = PictureWorldRenderer.textRect(outer)

        // 设计稿：x 10~240 / y 8~179（250 画布）→ 4% ~ 96% / 3.2% ~ 71.6%
        assertEquals(0.040f, image.left / 1000f, 0.002f)
        assertEquals(0.964f, image.right / 1000f, 0.002f)
        assertEquals(0.032f, image.top / 1000f, 0.002f)
        assertEquals(0.720f, image.bottom / 1000f, 0.002f)

        // 正文整块落在图片容器下沿之下，且保留足够可用面积
        assertTrue("正文区不得越进图片容器", text.top >= image.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.75f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.15f)
    }

    @Test
    fun `图片容器宽高比与素材一致`() {
        // 素材 picture_world 就是按容器比例裁的（1536×1144≈1.343），
        // STRETCH 铺进容器时既不会被拉伸，也不该再被裁
        val aspect = PictureWorldRenderer.imageAspectRatio()
        assertEquals(1.343f, aspect, 0.005f)
        assertEquals(aspect, PictureWorldRenderer.imageAspectRatio(WidgetShape.PICTURE_WORLD)!!, 0.0001f)
        // 其它形状没有「容器」这个概念，裁图仍按组件整体比例走
        assertEquals(null, PictureWorldRenderer.imageAspectRatio(WidgetShape.RECTANGLE))
    }

    @Test
    fun `形状声明为图片由家族自己摆`() {
        val traits = WidgetShape.PICTURE_WORLD.traits()
        assertTrue("图片只铺进容器，整卡铺图会盖掉正文区", traits.drawsOwnBackground)
        // 卡面与文本容器同色，换色要能铺满整卡；因此不能是 transparentCard
        assertFalse("卡面要能设底色", traits.transparentCard)
        assertTrue("卡面圆角由用户调整（设计稿 10）", traits.followsUserCornerRadius)
    }

    @Test
    fun `换色只改卡面与文本容器，图片仍在容器里`() {
        val tint = Color.rgb(255, 241, 214)
        val bitmap = WidgetCanvasRenderer.render(
            context = RuntimeEnvironment.getApplication(),
            widthDp = 250,
            heightDp = 250,
            content = "",
            style = style.copy(backgroundColor = tint),
        )
        try {
            // 文本容器内（图片下方、卡片中部）应为用户选的颜色
            val textAreaColor = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.85f).toInt(),
            )
            assertEquals("文本容器应跟随背景色", tint, textAreaColor)

            // 图片容器内部仍是插图（不是底色）
            val inImage = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.35f).toInt(),
            )
            assertTrue("图片容器内不应被底色盖掉", inImage != tint)

            // 图片容器四周的描边仍存在：容器上沿（3.2%）附近应比卡面深
            val borderY = (bitmap.height * 0.032f).toInt()
            val border = bitmap.getPixel((bitmap.width * 0.5f).toInt(), borderY)
            assertTrue("图片容器应保留描边", Color.luminance(border) < Color.luminance(tint))
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `图片容器里的图片可被用户替换`() {
        val context = RuntimeEnvironment.getApplication()
        // 纯红图：用户自选图片后容器内应变成红色，而文本容器仍是卡面底色
        val file = java.io.File(context.cacheDir, "picture-world-custom.png")
        val custom = android.graphics.Bitmap.createBitmap(320, 240, android.graphics.Bitmap.Config.ARGB_8888)
        custom.eraseColor(Color.RED)
        file.outputStream().use { custom.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        custom.recycle()

        val bitmap = WidgetCanvasRenderer.render(
            context = context,
            widthDp = 250,
            heightDp = 250,
            content = "",
            style = style.copy(backgroundImagePath = file.absolutePath, bgImageScaleMode = com.juge.app.data.ImageScaleMode.CENTER_CROP),
        )
        try {
            val inImage = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.35f).toInt(),
            )
            assertEquals("图片容器应显示用户自选的图片", Color.RED, inImage)

            // 图片容器之外（卡片留白与文本容器）仍是卡面底色，不会被用户图盖掉
            val belowImage = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.85f).toInt(),
            )
            assertEquals("文本容器应保持卡面底色", Color.WHITE, belowImage)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `预设归类明信片风格且默认 4×4`() {
        assertNotNull(
            "画中世界应出现在明信片风格行",
            WidgetStyle.POSTCARD_RENDERED_PRESETS.firstOrNull { it.first == "画中世界" },
        )
        assertEquals(
            com.juge.app.data.WidgetDisplaySize.SQUARE_4X4,
            style.bestDisplaySize,
        )
        assertTrue("画中世界是会员专属", WidgetStyle.isProPreset(style))
    }
}
