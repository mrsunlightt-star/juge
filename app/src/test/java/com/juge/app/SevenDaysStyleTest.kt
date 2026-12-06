package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.RenderScene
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

/**
 * 「7 天」（`p_seven_days`）：245×245 设计稿栅格化成的 2048×2048 真透明整幅贴图明信片。
 *
 * 产品要求（2026-12-06）：
 * 1. 归类到**明信片风格**；
 * 2. 默认尺寸 **4:4**；
 * 3. 绿色卡面与顶部 7 个表情徽章都在素材里——不铺背景色、不叠加代码投影、强制直角；
 * 4. 正文落在徽章以下的绿色卡面留白里，不压徽章、不越出卡面。
 *
 * 素材实测（2048 画布）：绿色卡面 x 3.8%~98.2% / y 19.2%~98.7%，
 * 顶部徽章下沿约在 y 19%；正文安全区取 x 9%~91% / y 22%~93%。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SevenDaysStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val presetId = "p_seven_days"
    private val displayName = "7 天"
    private val resName = "seven_days"
    private val drawableId = R.drawable.seven_days
    private val shape = WidgetShape.SEVEN_DAYS

    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == presetId }

    private fun textBox(width: Int, height: Int): CardTextRenderer.TextBox =
        CardTextRenderer.textBoxFor(
            RenderScene(
                context = context,
                content = "",
                style = style,
                scale = 1f,
                densityScale = 1f,
                targetWidth = width,
                targetHeight = height,
                bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888),
            ),
        )

    @Test
    fun `归类明信片风格且默认四比四`() {
        assertNotNull(
            "7 天 应出现在明信片风格行",
            WidgetStyle.POSTCARD_RENDERED_PRESETS.firstOrNull { it.first == displayName },
        )
        assertEquals(WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
        assertEquals(shape, style.shape)
        assertEquals(displayName, shape.displayName)
        assertEquals(resName, style.presetImageResName)
        assertEquals(displayName, WidgetStyle.presetDisplayName(style))
        assertTrue("7 天 是会员风格", WidgetStyle.isProPreset(style))
    }

    @Test
    fun `素材为 2048 方图且四角真透明`() {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(drawableId).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("7 天 素材无法解码")
        try {
            assertEquals(2048, bitmap.width)
            assertEquals(2048, bitmap.height)
            val corners = listOf(
                bitmap.getPixel(0, 0),
                bitmap.getPixel(bitmap.width - 1, 0),
                bitmap.getPixel(0, bitmap.height - 1),
                bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
            )
            assertTrue(
                "徽章上方与卡外应为真透明，实际 alpha=${corners.map(Color::alpha)}",
                corners.all { Color.alpha(it) < 16 },
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `整幅贴图不铺底色且强制直角`() {
        assertEquals(Color.TRANSPARENT, style.backgroundColor)
        assertFalse(WidgetStyle.supportsBackgroundColor(shape))
        assertFalse(WidgetStyle.hasTextAreaBackground(shape))
        assertTrue("7 天 应跳过整卡投影", shape.traits().transparentCard)
        assertTrue("7 天 应强制直角", shape.traits().forcesSquareCorners)
        assertFalse("强制直角时圆角步进器必须禁用", canAdjustCardCorner(shape))
        assertEquals("素材自带投影，不应声明整卡投影", null, shape.traits().cardShadow)
        assertFalse("素材由整卡铺图消费", shape.traits().drawsOwnBackground)
    }

    @Test
    fun `正文安全区落在徽章以下的绿色卡面里`() {
        val box = textBox(2048, 2048)
        assertEquals(0.09f, box.left / 2048f, 0.001f)
        assertEquals(0.91f, (box.left + box.width) / 2048f, 0.001f)
        assertEquals(0.22f, box.top / 2048f, 0.001f)
        assertEquals(0.71f, box.height / 2048f, 0.001f)
        assertTrue("正文上沿不能压到徽章", box.top / 2048f >= 0.196f)
        assertTrue("正文下沿不能越出卡面", (box.top + box.height) / 2048f <= 0.93f)
        assertTrue("正文宽度不足，卡面会空一大片", box.width / 2048f >= 0.78f)
        assertTrue("正文高度不足，卡面会空一大片", box.height / 2048f >= 0.68f)
    }

    @Test
    fun `渲染结果四角透明 卡面中心不透明`() {
        val bitmap = WidgetCanvasRenderer.render(context, 250, 250, "今天也要开心呀。", style)
        try {
            val w = bitmap.width
            val h = bitmap.height
            val corners = listOf(
                bitmap.getPixel(0, 0),
                bitmap.getPixel(w - 1, 0),
                bitmap.getPixel(0, h - 1),
                bitmap.getPixel(w - 1, h - 1),
            )
            assertTrue(
                "渲染结果四角应保持透明，实际 alpha=${corners.map(Color::alpha)}",
                corners.all { Color.alpha(it) < 24 },
            )
            // 设计稿卡面本身就是 fill-opacity=0.94 的绿卡（alpha 240），不是纯不透明
            val card = bitmap.getPixel(w / 2, h * 3 / 4)
            assertTrue("卡面应基本不透明，实际 alpha=${Color.alpha(card)}", Color.alpha(card) >= 235)
            assertTrue("卡面应偏绿", Color.green(card) > Color.red(card) + 40)
        } finally {
            bitmap.recycle()
        }
    }
}
