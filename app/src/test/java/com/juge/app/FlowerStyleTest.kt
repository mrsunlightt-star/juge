package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.FlowerRenderer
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
 * 花（`p_flower`）：设计稿 `花.svg` 是 250×121 画布，
 * 白卡 `rect x=9 y=10 w=235 h=103` 左上角跨出一枚 30×29 多色花形，
 * 卡面外沿带 `dy=4 / σ=2 / 10% 黑` 投影。
 *
 * 本文件锁住：经典风格、默认 4×2、卡面/花形/投影比例、多色不染色、正文不压花。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlowerStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_flower" }

    private fun render(widthDp: Int, heightDp: Int, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, widthDp, heightDp, content, style)

    @Test
    fun `花归类经典风格且默认四比二`() {
        assertNotNull(
            "花应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "花" },
        )
        assertEquals(
            "p_flower",
            WidgetStyle.CLASSIC_PRESETS.single { it.first == "花" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(WidgetShape.FLOWER, style.shape)
        assertTrue("花是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("花", WidgetStyle.presetDisplayName(style))
        assertNull("花形由矢量资源绘制，不需要整卡位图", style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `卡面是白色直角且卡外透壁纸`() {
        assertEquals(Color.WHITE, style.backgroundColor)
        assertEquals(0f, style.cornerRadiusDp, 0.001f)
        assertFalse("投影由 FlowerRenderer 画在卡面外沿", style.showCardShadow)
        assertTrue("卡面外那圈要给投影留位置，不能铺底色", WidgetShape.FLOWER.traits().transparentCard)
        assertTrue("卡面可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.FLOWER))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.FLOWER))
        assertTrue("卡面由家族自己摆，自定义图也只铺进卡面", WidgetShape.FLOWER.traits().drawsOwnBackground)
        assertTrue("圆角滑条仍可用", canAdjustCardCorner(WidgetShape.FLOWER))
        assertFalse(WidgetShape.FLOWER.traits().forcesSquareCorners)
    }

    @Test
    fun `卡面花形与正文按设计稿比例落位`() {
        val outer = RectF(0f, 0f, 250f, 121f)
        val card = FlowerRenderer.cardRect(outer)
        assertEquals(9f, card.left, 0.01f)
        assertEquals(244f, card.right, 0.01f)
        assertEquals(10f, card.top, 0.01f)
        assertEquals(113f, card.bottom, 0.01f)

        val flower = FlowerRenderer.glyphRect(outer)
        assertEquals(4f, flower.left, 0.01f)
        assertEquals(5f, flower.top, 0.01f)
        assertEquals(30f, flower.width(), 0.01f)
        assertEquals(29f, flower.height(), 0.01f)

        val text = FlowerRenderer.textRect(outer)
        assertTrue("正文不能压到花形", text.top >= flower.bottom)
        assertTrue("正文左沿应在卡面内", text.left > card.left)
        assertTrue("正文右沿应在卡面内", text.right < card.right)
        assertTrue("正文下沿应在卡面内", text.bottom < card.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / card.width() >= 0.80f)
        assertTrue("正文区应保留足够高度", text.height() / card.height() >= 0.55f)
    }

    @Test
    fun `花形保持设计稿宽高比且不被组件比例拉扁`() {
        val designAspect = 30f / 29f
        listOf(
            RectF(0f, 0f, 250f, 110f),
            RectF(0f, 0f, 250f, 250f),
        ).forEach { outer ->
            val flower = FlowerRenderer.glyphRect(outer)
            assertEquals(designAspect, flower.width() / flower.height(), 0.001f)
        }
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
            val expected = FlowerRenderer.textRect(scene.outerRect)
            assertEquals(expected.left, box.left, 0.01f)
            assertEquals(expected.top, box.top, 0.01f)
            assertEquals(expected.width(), box.width, 0.01f)
            assertEquals(expected.height(), box.height, 0.01f)
        } finally {
            scene.bitmap.recycle()
        }
    }

    @Test
    fun `渲染白卡与多色花形且卡外透明`() {
        val bitmap = render(250, 110, "")
        try {
            val outer = RectF(0f, 0f, 250f, 110f)
            val card = FlowerRenderer.cardRect(outer)
            val flower = FlowerRenderer.glyphRect(outer)
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 110f

            val cardPixel = bitmap.getPixel(
                ((card.left + card.width() * 0.72f) * sx).toInt(),
                ((card.top + card.height() * 0.34f) * sy).toInt(),
            )
            assertEquals(255, Color.alpha(cardPixel))
            assertTrue("卡面应为 #FFFFFF，实际 #${Integer.toHexString(cardPixel)}", cardPixel == Color.WHITE)

            // 卡面左侧的 9/250 留白是投影区，最左一列应透出壁纸
            assertEquals(0, Color.alpha(bitmap.getPixel(0, bitmap.height / 2)))

            // 花形应按原稿保留五种颜色，不能被正文色整枚染色
            val palette = listOf(
                Color.parseColor("#FFD764"),
                Color.parseColor("#FFE29E"),
                Color.parseColor("#FFF1CF"),
                Color.parseColor("#FFB751"),
                Color.parseColor("#FF973E"),
            )
            val counts = IntArray(palette.size)
            val x0 = (flower.left * sx).toInt().coerceAtLeast(0)
            val y0 = (flower.top * sy).toInt().coerceAtLeast(0)
            val x1 = (flower.right * sx).toInt().coerceAtMost(bitmap.width)
            val y1 = (flower.bottom * sy).toInt().coerceAtMost(bitmap.height)
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    val c = bitmap.getPixel(x, y)
                    if (Color.alpha(c) < 200) continue
                    palette.forEachIndexed { i, target ->
                        if (kotlin.math.abs(Color.red(c) - Color.red(target)) <= 8 &&
                            kotlin.math.abs(Color.green(c) - Color.green(target)) <= 8 &&
                            kotlin.math.abs(Color.blue(c) - Color.blue(target)) <= 8
                        ) {
                            counts[i]++
                        }
                    }
                }
            }
            palette.indices.forEach { i ->
                assertTrue(
                    "花形缺少设计稿颜色 #${Integer.toHexString(palette[i] and 0xFFFFFF)}，实际 ${counts[i]} 像素",
                    counts[i] > 20,
                )
            }
        } finally {
            bitmap.recycle()
        }
    }
}
