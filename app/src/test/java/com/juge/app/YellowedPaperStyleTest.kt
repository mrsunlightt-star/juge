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
 * 「泛黄旧纸」（`p_yellowed_paper`）：2048×1024 真透明整幅贴图，设计稿 `泛黄旧纸.svg`。
 *
 * 产品要求（2026-12-05）：
 * 1. 归类到**经典风格**；
 * 2. 默认尺寸 **4:2**；
 * 3. 泛黄纸面、纤维纹理、斑驳做旧与纸外的投影都在素材里——不铺背景色、
 *    不叠加代码投影、强制直角；
 * 4. 正文落在纸面中央，不压纸边与投影。
 *
 * 素材入库：设计稿画布 258×128（纸面 `x 4~253 / y 0~120`，其余是 `dy=4 / σ=2` 投影），
 * 内嵌位图 4096×2731。按 4×2 目标画布 2048×1024 整体栅格化，
 * 透明区 RGB 做了颜色外扩，避免缩放时渗出黑边。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class YellowedPaperStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val presetId = "p_yellowed_paper"
    private val displayName = "泛黄旧纸"
    private val resName = "yellowed_paper"
    private val drawableId = R.drawable.yellowed_paper
    private val shape = WidgetShape.YELLOWED_PAPER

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
    fun `归类经典风格且默认四比二`() {
        assertNotNull(
            "泛黄旧纸 应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == displayName },
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(shape, style.shape)
        assertEquals(displayName, shape.displayName)
        assertEquals(resName, style.presetImageResName)
        assertEquals(displayName, WidgetStyle.presetDisplayName(style))
        assertTrue("泛黄旧纸 是会员风格", WidgetStyle.isProPreset(style))
    }

    // ── 素材 ────────────────────────────────────────────────────────────

    @Test
    fun `素材为 2048 横图且四角真透明`() {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(drawableId).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("泛黄旧纸 素材无法解码")
        try {
            assertEquals("泛黄旧纸 素材应为 2048×1024 横图", 2048, bitmap.width)
            assertEquals("泛黄旧纸 素材应为 2048×1024 横图", 1024, bitmap.height)
            val corners = listOf(
                bitmap.getPixel(0, 0),
                bitmap.getPixel(bitmap.width - 1, 0),
                bitmap.getPixel(0, bitmap.height - 1),
                bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
            )
            assertTrue(
                "泛黄旧纸 四角必须为真透明（纸外是投影留白），实际 alpha=${corners.map(Color::alpha)}",
                corners.all { Color.alpha(it) < 16 },
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `纸面泛黄且铺满画布主要区域`() {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(drawableId).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("泛黄旧纸 素材无法解码")
        try {
            // 纸面中心应是暖调的泛黄纸色（R > G > B），不是纯白或白灰
            val paper = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            assertEquals("纸面应不透明", 255, Color.alpha(paper))
            assertTrue(
                "纸面应泛黄（R > G > B），实际 rgb=(${Color.red(paper)},${Color.green(paper)},${Color.blue(paper)})",
                Color.red(paper) > Color.green(paper) && Color.green(paper) > Color.blue(paper),
            )
            assertTrue("纸面应偏亮（做旧而非发黑）", Color.red(paper) > 200)

            // 纸面应铺满绝大部分画布：扫描不透明像素的包围盒
            val h = bitmap.height
            val w = bitmap.width
            var left = w
            var right = -1
            for (y in 0 until h step 4) {
                for (x in 0 until w step 4) {
                    if (Color.alpha(bitmap.getPixel(x, y)) > 200) {
                        if (x < left) left = x
                        if (x > right) right = x
                    }
                }
            }
            assertTrue("应扫描到纸面像素", right > left)
            assertTrue("左侧透明边过宽，纸面没有铺满", left.toFloat() / w <= 0.03f)
            assertTrue("右侧透明边过宽，纸面没有铺满", (w - 1 - right).toFloat() / w <= 0.03f)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 可调项 ──────────────────────────────────────────────────────────

    @Test
    fun `整幅贴图在素材里 不铺底色且强制直角`() {
        assertEquals(Color.TRANSPARENT, style.backgroundColor)
        assertFalse(
            "纸面与投影就是素材本身，不能设背景色",
            WidgetStyle.supportsBackgroundColor(shape),
        )
        assertFalse(
            "底色铺整卡会在纸外露出一圈方角，不是文本区专用底板",
            WidgetStyle.hasTextAreaBackground(shape),
        )
        assertTrue("泛黄旧纸 应跳过整卡投影", shape.traits().transparentCard)
        assertTrue("泛黄旧纸 应强制直角", shape.traits().forcesSquareCorners)
        assertFalse(
            "泛黄旧纸 强制直角时圆角步进器必须禁用",
            canAdjustCardCorner(shape),
        )
        assertFalse("泛黄旧纸 不应声明整卡投影", shape.traits().cardShadow != null)
        assertFalse("素材由整卡铺图消费，不应走家族自己摆放", shape.traits().drawsOwnBackground)
    }

    // ── 正文落点 ────────────────────────────────────────────────────────

    @Test
    fun `正文安全区落在纸面内且避开纸边`() {
        // 纸面 x≈1.5%~98.5% / y 0~93.75%；正文再各收一圈
        val wide = textBox(2048, 1024)
        assertEquals(0.07f, wide.left / 2048f, 0.001f)
        assertEquals(0.93f, (wide.left + wide.width) / 2048f, 0.001f)
        assertEquals(0.11f, wide.top / 1024f, 0.001f)
        // TextBox 第三个参数是高度：11% 起排、高 78%，下沿落在 89%
        assertEquals(0.78f, wide.height / 1024f, 0.001f)
        assertTrue("正文左沿不应压到纸边", wide.left / 2048f >= 0.015f)
        assertTrue(
            "正文右沿不应压到纸边",
            (wide.left + wide.width) / 2048f <= 0.985f,
        )
        assertTrue(
            "正文下沿不应越过纸面",
            (wide.top + wide.height) / 1024f <= 0.9375f,
        )
    }

    @Test
    fun `正文安全区覆盖纸面主要可用宽度`() {
        val box = textBox(2048, 1024)
        assertTrue("正文宽度不足，纸面会空一大片", box.width / 2048f >= 0.80f)
        assertTrue("正文高度不足，纸面会空一大片", box.height / 1024f >= 0.60f)
    }

    @Test
    fun `渲染结果四角透明 纸面不透明`() {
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
            val paper = bitmap.getPixel(w / 2, h / 2)
            assertEquals("纸面应不透明", 255, Color.alpha(paper))
            assertTrue(
                "纸面应泛黄（R > G > B）",
                Color.red(paper) > Color.green(paper) && Color.green(paper) > Color.blue(paper),
            )
        } finally {
            bitmap.recycle()
        }
    }
}
