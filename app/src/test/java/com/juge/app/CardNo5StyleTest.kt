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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 5 号卡片（`p_card_no5`）：250×125 设计稿 `5 号卡片.svg`——整幅蓝调插画
 * （蓝天、草地与仰躺读书的两人），按 4×2 栅格化为 2048×1024 真透明整幅贴图。
 *
 * 产品要求：**归类经典风格、默认 4:2**；卡面就是素材本身（rx=5 圆角 + fill-opacity 0.9
 * 烘在素材里），因此不铺背景色、不叠加代码投影、强制直角；正文落在画面上半的蓝天留白里，
 * 不压到仰躺的两人与草地（插画主体从 y≈64% 才开始）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardNo5StyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val presetId = "p_card_no5"
    private val displayName = "5 号卡片"
    private val resName = "card_no5"
    private val drawableId = R.drawable.card_no5
    private val shape = WidgetShape.CARD_NO5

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
    fun `5 号卡片归类经典风格且默认四比二`() {
        assertNotNull(
            "5 号卡片应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == displayName },
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(shape, style.shape)
        assertEquals(displayName, shape.displayName)
        assertEquals(resName, style.presetImageResName)
        assertEquals(displayName, WidgetStyle.presetDisplayName(style))
        assertTrue("5 号卡片是会员风格", WidgetStyle.isProPreset(style))
    }

    @Test
    fun `素材为 2048×1024 横版且四角真透明`() {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(drawableId).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("5 号卡片素材无法解码")
        try {
            assertEquals("4×2 画布宽度", 2048, bitmap.width)
            assertEquals("4×2 画布高度", 1024, bitmap.height)
            val corners = listOf(
                bitmap.getPixel(0, 0),
                bitmap.getPixel(bitmap.width - 1, 0),
                bitmap.getPixel(0, bitmap.height - 1),
                bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
            )
            assertTrue(
                "rx=5 卡角外应为真透明，实际 alpha=${corners.map(Color::alpha)}",
                corners.all { Color.alpha(it) < 16 },
            )
            // 设计稿 rect fill-opacity=0.9：卡面整体带 90% 不透明度（约 229）
            val center = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            assertEquals("卡面透明度应保持设计稿的 0.9", 229.0, Color.alpha(center).toDouble(), 3.0)
            assertTrue("插画以蓝调为主", Color.blue(center) > Color.red(center))
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `整幅贴图不铺底色且强制直角`() {
        assertEquals(Color.TRANSPARENT, style.backgroundColor)
        assertFalse(
            "整幅插画就是卡面，不能设背景色",
            WidgetStyle.supportsBackgroundColor(shape),
        )
        assertFalse(WidgetStyle.hasTextAreaBackground(shape))
        assertTrue("5 号卡片 应跳过整卡投影", shape.traits().transparentCard)
        assertTrue("5 号卡片 应强制直角", shape.traits().forcesSquareCorners)
        assertFalse("强制直角时圆角步进器必须禁用", canAdjustCardCorner(shape))
        assertNull("设计稿没有整卡投影，不应声明", shape.traits().cardShadow)
        assertFalse("素材由整卡铺图消费", shape.traits().drawsOwnBackground)
    }

    @Test
    fun `正文安全区落在上半蓝天留白里 不压人物与草地`() {
        // 4×2 原生卡面
        val wide = textBox(250, 110)
        val outerRect = android.graphics.RectF(0f, 0f, 250f, 110f)
        assertEquals(0.08f, wide.left / outerRect.width(), 0.001f)
        assertEquals(0.92f, (wide.left + wide.width) / outerRect.width(), 0.001f)
        assertEquals(0.08f, wide.top / outerRect.height(), 0.001f)
        assertEquals(0.48f, wide.height / outerRect.height(), 0.001f)
        // 插画主体（仰躺的两人与草地）实测从 y≈64.2% 开始；正文下沿 56% 留足净空
        val bottomFrac = (wide.top + wide.height) / outerRect.height()
        assertTrue("正文下沿 $bottomFrac 压到了插画主体", bottomFrac <= 0.58f)
        assertTrue("正文宽度不足，画面会空一大片", wide.width / outerRect.width() >= 0.78f)

        // 宽卡（桌面真实 4×2 比例）上仍排得下一行正文
        val lineHeight = style.fontSizeSp * CardTextRenderer.FONT_SIZE_SCALE * 1.2f
        assertTrue(
            "4×2 安全区高 ${wide.height} 放不下一行 ${lineHeight}px 的正文",
            wide.height >= lineHeight,
        )

        // 被拖成 4×4 时按高度比例同步缩放，仍落在插画主体上方、仍排得下一行
        val square = textBox(250, 250)
        assertTrue((square.top + square.height) / 250f <= 0.58f)
        assertTrue(square.height >= lineHeight)
    }

    @Test
    fun `渲染结果四角透明 卡面铺满且带插画色调`() {
        val bitmap = WidgetCanvasRenderer.render(context, 250, 110, "生活不止眼前的苟且。", style)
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
            // 设计稿卡面本身就是 fill-opacity=0.9 的插画，不是纯不透明
            val card = bitmap.getPixel(w / 2, h / 2)
            assertTrue("卡面应基本不透明，实际 alpha=${Color.alpha(card)}", Color.alpha(card) >= 220)
            assertTrue("插画应偏蓝", Color.blue(card) > Color.red(card))
            // 底部草地也是画面内容，不应是透明 / 纯色
            val grass = bitmap.getPixel(w / 2, h * 9 / 10)
            assertTrue("底部草地应已绘制", Color.alpha(grass) > 200)
        } finally {
            bitmap.recycle()
        }
    }
}
