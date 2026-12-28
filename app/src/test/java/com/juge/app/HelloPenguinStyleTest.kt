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
 * 「你好企鹅」（`p_hello_penguin`）：2048×2048 真透明整幅贴图萌宠卡。
 *
 * 产品要求（2026-12-05）：
 * 1. 归类到**可爱活泼风格**（2026-12-19 由明信片风格行移入）；
 * 2. 默认尺寸 **4:4**；
 * 3. 木框留言板、两只企鹅、两位女孩与四角螺丝都在素材里——不铺背景色、
 *    不叠加代码投影、强制直角；
 * 4. 正文落在木框内的奶油色板面上，不压木框与四角螺丝。
 *
 * 素材入库：原图 2048×2048、四角真透明（`process_component_image.py info`），
 * 透明外圈约 2%~3%、主体只占 93%×96%，按既有做法裁到内容边界再补方到 2048×2048，
 * 避免同尺寸下比别的方卡小一圈；透明区 RGB 做了颜色外扩，缩放时不会渗出白边。
 * 木框内板面实测（补方后的 2048 画布）：x 6.0%~93.8% / y 33.4%~96.0%。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HelloPenguinStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val presetId = "p_hello_penguin"
    private val displayName = "你好企鹅"
    private val resName = "hello_penguin"
    private val drawableId = R.drawable.hello_penguin
    private val shape = WidgetShape.HELLO_PENGUIN

    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == presetId }

    private fun textBox(width: Int, height: Int): CardTextRenderer.TextBox {
        val scene = RenderScene(
            context = context,
            content = "",
            style = style,
            scale = 1f,
            densityScale = 1f,
            targetWidth = width,
            targetHeight = height,
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888),
        )
        return CardTextRenderer.textBoxFor(scene)
    }

    // ── 分类 / 尺寸 ────────────────────────────────────────────────────

    @Test
    fun `归类可爱活泼风格且默认四比四`() {
        assertNotNull(
            "你好企鹅 应出现在可爱活泼风格行",
            WidgetStyle.PET_PRESETS.firstOrNull { it.first == displayName },
        )
        assertTrue(
            "你好企鹅 不应继续留在明信片风格行",
            WidgetStyle.POSTCARD_RENDERED_PRESETS.none { it.first == displayName },
        )
        assertEquals(WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
        assertEquals(shape, style.shape)
        assertEquals(displayName, shape.displayName)
        assertEquals(resName, style.presetImageResName)
        assertEquals(displayName, WidgetStyle.presetDisplayName(style))
        assertTrue("你好企鹅 是会员风格", WidgetStyle.isProPreset(style))
    }

    // ── 素材 ────────────────────────────────────────────────────────────

    @Test
    fun `素材为 2048 方图且四角真透明`() {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(drawableId).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("你好企鹅 素材无法解码")
        try {
            assertEquals("你好企鹅 素材应为 2048×2048 方图", 2048, bitmap.width)
            assertEquals("你好企鹅 素材应为 2048×2048 方图", 2048, bitmap.height)
            val corners = listOf(
                bitmap.getPixel(0, 0),
                bitmap.getPixel(bitmap.width - 1, 0),
                bitmap.getPixel(0, bitmap.height - 1),
                bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
            )
            assertTrue(
                "你好企鹅 四角必须为真透明（木框外是透明区），实际 alpha=${corners.map(Color::alpha)}",
                corners.all { Color.alpha(it) < 16 },
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `素材裁过透明外圈 主体比原稿更饱满`() {
        // 原稿透明边距约 2%~3%；补方后主体应接近铺满（左右各留不到 4%）
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(drawableId).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("你好企鹅 素材无法解码")
        try {
            val h = bitmap.height
            val w = bitmap.width
            var left = w
            var right = -1
            val step = 4
            for (y in 0 until h step step) {
                for (x in 0 until w step step) {
                    if (Color.alpha(bitmap.getPixel(x, y)) > 32) {
                        if (x < left) left = x
                        if (x > right) right = x
                    }
                }
            }
            assertTrue("应扫描到主体像素", right > left)
            assertTrue(
                "左侧透明边 ${left.toFloat() / w} 过宽，说明没有裁掉透明外圈",
                left.toFloat() / w <= 0.04f,
            )
            assertTrue(
                "右侧透明边 ${(w - 1 - right).toFloat() / w} 过宽，说明没有裁掉透明外圈",
                (w - 1 - right).toFloat() / w <= 0.04f,
            )
        } finally {
            bitmap.recycle()
        }
    }

    // ── 可调项 ──────────────────────────────────────────────────────────

    @Test
    fun `整幅贴图在素材里 不铺底色且强制直角`() {
        assertEquals(Color.TRANSPARENT, style.backgroundColor)
        assertFalse(
            "木框与角色就是素材本身，不能设背景色",
            WidgetStyle.supportsBackgroundColor(shape),
        )
        assertFalse(
            "底色铺整卡会在木框外露出一圈方角色块，不是文本区专用底板",
            WidgetStyle.hasTextAreaBackground(shape),
        )
        assertTrue("你好企鹅 应跳过整卡投影", shape.traits().transparentCard)
        assertTrue("你好企鹅 应强制直角", shape.traits().forcesSquareCorners)
        assertFalse(
            "你好企鹅 强制直角时圆角步进器必须禁用",
            canAdjustCardCorner(shape),
        )
        assertFalse("你好企鹅 不应声明整卡投影", shape.traits().cardShadow != null)
        assertFalse("素材由整卡铺图消费，不应走家族自己摆放", shape.traits().drawsOwnBackground)
    }

    // ── 正文落点 ────────────────────────────────────────────────────────

    @Test
    fun `正文安全区落在木框内的奶油板面上`() {
        // 木框内板面实测：x 6.0%~93.8% / y 33.4%~96.0%；正文再各收一圈
        val square = textBox(2048, 2048)
        assertEquals(0.085f, square.left / 2048f, 0.001f)
        assertEquals(0.915f, (square.left + square.width) / 2048f, 0.001f)
        assertEquals(0.37f, square.top / 2048f, 0.001f)
        assertEquals(0.55f, square.height / 2048f, 0.001f)
        assertTrue("正文安全区不应压到顶部木框/角色", square.top / 2048f >= 0.334f)
        assertTrue(
            "正文安全区不应越过底框",
            (square.top + square.height) / 2048f <= 0.96f,
        )
    }

    @Test
    fun `正文安全区覆盖板面主要可用宽度`() {
        val box = textBox(2048, 2048)
        assertTrue("正文宽度不足，板面会空一大片", box.width / 2048f >= 0.78f)
        assertTrue("正文高度不足，板面会空一大片", box.height / 2048f >= 0.50f)
    }

    @Test
    fun `渲染结果四角透明 板面不透明`() {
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
            // 板面中心应是不透明的奶油色
            val board = bitmap.getPixel(w / 2, h * 3 / 4)
            assertEquals("奶油板面应不透明", 255, Color.alpha(board))
            assertTrue("奶油板面应偏暖白", Color.red(board) >= 235 && Color.blue(board) >= 195)
        } finally {
            bitmap.recycle()
        }
    }
}
