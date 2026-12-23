package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CARD_INSET_DP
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
 * 1 号卡片（`p_card_no1`）：白色方角卡面 + 左侧蓝框竖版图片容器 + 右侧正文区。
 *
 * 设计稿 `1 号卡片 1223.svg` 是 244×124 画布（卡面 240×120），产品要求归类经典风格、默认 4×2。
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
        assertEquals(0f, cardStyle.cornerRadiusDp, 0.001f)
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
        // 设计稿卡面 240×120：容器可见外沿（含 4px 描边）贴齐卡面左、上、下三边，x 0~85
        val outer = RectF(0f, 0f, 240f, 120f)
        val image = CardNo1Renderer.imageRect(outer)
        val text = CardNo1Renderer.textRect(outer)

        assertEquals(0f, image.left, 0.01f)
        assertEquals(85f, image.right, 0.01f)
        assertEquals(0f, image.top, 0.01f)
        assertEquals(120f, image.bottom, 0.01f)
        assertTrue("正文不得压到图片容器", text.left >= image.right)
        assertTrue("正文不得越出卡片右沿", text.right <= outer.right)
        assertTrue("正文不得越出卡片下沿", text.bottom <= outer.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.55f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.70f)
    }

    @Test
    fun `图片容器蓝框可见宽度与设计稿一致`() {
        val bitmap = render(cardStyle)
        try {
            val densityScale = 3f * 1.5f
            val expectedPx = 4f * densityScale
            val insetPx = maxOf(CARD_INSET_DP, CardNo1Renderer.CARD_SHADOW.insetDp) * densityScale
            val outer = RectF(
                insetPx / densityScale,
                insetPx / densityScale,
                bitmap.width / densityScale - insetPx / densityScale,
                bitmap.height / densityScale - insetPx / densityScale,
            )
            val imageRight = (CardNo1Renderer.imageRect(outer).right * densityScale).toInt()
            val y = (bitmap.height * 0.5f).toInt()
            val row = IntArray(bitmap.width) { x -> bitmap.getPixel(x, y) }
            // 设计稿描边 #546AAB（蓝框），从容器右沿向左扫统计连续蓝色像素
            val blue = { c: Int ->
                Color.alpha(c) == 255 && Color.red(c) < 140 && Color.green(c) < 160 && Color.blue(c) > 130
            }
            var end = imageRight
            while (end > 0 && !blue(row[end])) end--
            var start = end
            while (start > 0 && blue(row[start - 1])) start--
            assertEquals(
                "蓝框可见宽度应等于设计稿 4dp",
                expectedPx,
                (end - start + 1).toFloat(),
                1.5f,
            )
            assertEquals(
                "蓝框颜色应为设计稿 #546AAB",
                Color.parseColor("#546AAB"),
                row[(start + end) / 2],
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `卡面直角且整卡投影按设计稿参数`() {
        assertEquals("设计稿卡面是直角", 0f, cardStyle.cornerRadiusDp, 0.001f)
        val shadow = CardNo1Renderer.CARD_SHADOW
        assertEquals("整卡投影偏移 dx", 1f, shadow.dxDp, 0.001f)
        assertEquals("整卡投影偏移 dy", 1f, shadow.dyDp, 0.001f)
        assertEquals("整卡投影 σ", 1f, shadow.sigmaDp, 0.001f)
        assertEquals("整卡投影颜色与透明度（25% #685A5A）", 0x40685A5A, shadow.color)
        assertEquals(shadow, WidgetShape.CARD_NO1.traits().cardShadow)
        assertTrue("预设打开设计稿整卡投影", cardStyle.showCardShadow)
    }

    @Test
    fun `图片容器比例走统一裁图入口且资源分辨率足够`() {
        val aspect = requireNotNull(CardWindowRenderer.imageAspectRatio(WidgetShape.CARD_NO1))
        assertEquals(CardNo1Renderer.imageAspectRatio(), aspect, 0.0001f)
        assertEquals(0.805f, aspect, 0.003f)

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
