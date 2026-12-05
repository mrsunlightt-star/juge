package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardNo1Renderer
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.CardWindowRenderer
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
import java.io.File

/**
 * 1 号卡片（`p_card_no1`）：白色卡面 + 左侧红框竖版图片容器 + 右侧正文区。
 *
 * 设计稿 `1 号卡片.svg` 是 250×120，产品要求归类经典风格、默认 4×2。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardNo1StyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val cardStyle: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_card_no1" }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 120, content, style)

    @Test
    fun `1 号卡片归类经典风格且默认四比二`() {
        assertNotNull(
            "1 号卡片应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "1 号卡片" },
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, cardStyle.bestDisplaySize)
        assertEquals(WidgetShape.CARD_NO1, cardStyle.shape)
        assertEquals("card_no1", cardStyle.presetImageResName)
        assertTrue("1 号卡片是会员风格", WidgetStyle.isProPreset(cardStyle))
        assertEquals("1 号卡片", WidgetStyle.presetDisplayName(cardStyle))
    }

    @Test
    fun `卡面底色可定义且图片容器单独承载图片`() {
        assertTrue(WidgetStyle.supportsBackgroundColor(WidgetShape.CARD_NO1))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.CARD_NO1))
        assertEquals(Color.WHITE, cardStyle.backgroundColor)
        assertEquals(5f, cardStyle.cornerRadiusDp, 0.001f)
        assertFalse(WidgetShape.CARD_NO1.traits().forcesSquareCorners)
        assertTrue(canAdjustCardCorner(WidgetShape.CARD_NO1))

        val tint = Color.rgb(90, 140, 200)
        val bitmap = render(cardStyle.copy(backgroundColor = tint))
        try {
            assertEquals(tint, bitmap.getPixel((bitmap.width * 0.7f).toInt(), (bitmap.height * 0.5f).toInt()))
            assertTrue(
                "图片容器内不应被卡面底色盖掉",
                bitmap.getPixel((bitmap.width * 0.18f).toInt(), (bitmap.height * 0.5f).toInt()) != tint,
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `图片容器与正文安全区按设计稿分开`() {
        val outer = RectF(0f, 0f, 250f, 120f)
        val image = CardNo1Renderer.imageRect(outer)
        val text = CardNo1Renderer.textRect(outer)

        assertEquals(4.5f, image.left, 0.01f)
        assertEquals(83.5f, image.right, 0.01f)
        assertEquals(1.5f, image.top, 0.01f)
        assertEquals(118.5f, image.bottom, 0.01f)
        assertTrue("正文不得压到图片容器", text.left >= image.right)
        assertTrue("正文不得越出卡片右沿", text.right <= outer.right)
        assertTrue("正文不得越出卡片下沿", text.bottom <= outer.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.55f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.70f)
    }

    @Test
    fun `图片容器红框可见宽度与设计稿一致`() {
        val bitmap = render(cardStyle)
        try {
            val densityScale = 3f * 1.5f
            val expectedPx = 3f * densityScale
            val y = (bitmap.height * 0.5f).toInt()
            val row = IntArray(bitmap.width) { x -> bitmap.getPixel(x, y) }
            val imageRight = (CardNo1Renderer.imageRect(
                RectF(0f, 0f, bitmap.width / densityScale, bitmap.height / densityScale)
            ).right * densityScale).toInt()
            // 从容器右沿向左扫，统计连续红色像素；旧实现只有 1.5dp（约 6.75px）
            val red = { c: Int ->
                Color.red(c) > 180 && Color.green(c) < 90 && Color.blue(c) < 90
            }
            var end = imageRight
            while (end > 0 && !red(row[end])) end--
            var start = end
            while (start > 0 && red(row[start - 1])) start--
            assertEquals(
                "红框可见宽度应等于设计稿 3dp（旧实现按内圈只画了 1.5dp）",
                expectedPx,
                (end - start + 1).toFloat(),
                1.5f,
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `图片容器比例走统一裁图入口且资源分辨率足够`() {
        val aspect = requireNotNull(CardWindowRenderer.imageAspectRatio(WidgetShape.CARD_NO1))
        assertEquals(CardNo1Renderer.imageAspectRatio(), aspect, 0.0001f)
        assertEquals(0.737f, aspect, 0.003f)

        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(R.drawable.card_no1)
            .use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("1 号卡片素材无法解码")
        try {
            assertEquals("素材比例应与真实 4×2 容器一致", aspect, bitmap.width.toFloat() / bitmap.height, 0.01f)
            assertTrue("素材高度应达到 4×2 渲染所需的分辨率", bitmap.height >= 1200)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `图片容器里的图可被用户替换`() {
        val file = File(context.cacheDir, "card-no1-custom.png")
        val custom = Bitmap.createBitmap(300, 420, Bitmap.Config.ARGB_8888)
        custom.eraseColor(Color.BLUE)
        file.outputStream().use { custom.compress(Bitmap.CompressFormat.PNG, 100, it) }
        custom.recycle()

        val bitmap = render(
            cardStyle.copy(
                backgroundImagePath = file.absolutePath,
                bgImageScaleMode = ImageScaleMode.STRETCH,
            )
        )
        try {
            assertEquals(
                "图片容器应显示用户自选的图片",
                Color.BLUE,
                bitmap.getPixel((bitmap.width * 0.18f).toInt(), (bitmap.height * 0.5f).toInt()),
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `正文区的行数预算放宽底部余量`() {
        assertEquals(4f, CardNo1Renderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            CardNo1Renderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }
}
