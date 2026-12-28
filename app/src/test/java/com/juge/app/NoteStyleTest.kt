package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.NoteRenderer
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
import java.io.File
import kotlin.math.abs

/**
 * 便签（`p_note`）：设计稿 `便签.svg`（254×129 画布）——
 * 浅黄 #FFF1AB 圆角卡 `rect x=2 y=1 w=250 h=125 rx=5`，卡通外圈
 * `dilate 1 / dy=1 / σ=0.5 / 25% 黑` 投影；顶部两枚 #948E8E 图标
 * （左上返回、右上更多，矢量 `note_back` / `note_more`）。底部四枚图标已去除。
 *
 * 锁住：**归类经典风格、默认 4×2**；**无整卡素材**；**卡面底色可换**；
 * 图标保留原稿颜色、按卡面宽度等比缩放且贴在上沿；正文区向下延伸到卡面底部。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoteStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_note" }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 110, content, style)

    private fun isIconGray(c: Int): Boolean =
        Color.alpha(c) > 180 &&
            abs(Color.red(c) - 148) <= 24 &&
            abs(Color.green(c) - 142) <= 24 &&
            abs(Color.blue(c) - 142) <= 24

    private fun countIconPixels(bitmap: Bitmap, rect: RectF, sx: Float, sy: Float): Int {
        var count = 0
        val x0 = (rect.left * sx).toInt().coerceIn(0, bitmap.width - 1)
        val y0 = (rect.top * sy).toInt().coerceIn(0, bitmap.height - 1)
        val x1 = (rect.right * sx).toInt().coerceAtMost(bitmap.width)
        val y1 = (rect.bottom * sy).toInt().coerceAtMost(bitmap.height)
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                if (isIconGray(bitmap.getPixel(x, y))) count++
            }
        }
        return count
    }

    @Test
    fun `便签归类经典风格且默认四比二`() {
        assertNotNull(
            "便签应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "便签" },
        )
        assertEquals(
            "p_note",
            WidgetStyle.CLASSIC_PRESETS.single { it.first == "便签" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(WidgetShape.NOTE, style.shape)
        assertTrue("便签是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("便签", WidgetStyle.presetDisplayName(style))
        assertEquals("—— 便签", style.authorSignature)
        assertNull("图标是矢量资源，不需要整卡位图", style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `卡面底色可换且自定义图由家族自己摆放`() {
        assertTrue("卡面底色可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.NOTE))
        assertFalse("底色铺整卡而不是单个文本区", WidgetStyle.hasTextAreaBackground(WidgetShape.NOTE))
        assertTrue("卡面与图标由家族自己摆，自定义图只铺进卡面", WidgetShape.NOTE.traits().drawsOwnBackground)
        assertTrue("卡面四周留了投影透明边", WidgetShape.NOTE.traits().transparentCard)
        assertFalse("圆角跟随用户，不强制直角", WidgetShape.NOTE.traits().forcesSquareCorners)
        assertTrue("圆角滑条仍可用", canAdjustCardCorner(WidgetShape.NOTE))
        assertNull("设计稿投影由渲染器自己画，不声明整卡投影", WidgetShape.NOTE.traits().cardShadow)
        assertFalse("预设不打开整卡投影", style.showCardShadow)
        assertEquals(Color.parseColor("#FFF1AB"), style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp, 0.001f)
    }

    @Test
    fun `卡面图标与正文安全区按设计稿比例落位`() {
        val outer = RectF(0f, 0f, 254f, 129f)
        val card = NoteRenderer.cardRect(outer)
        assertEquals(2f, card.left, 0.01f)
        assertEquals(1f, card.top, 0.01f)
        assertEquals(252f, card.right, 0.01f)
        assertEquals(126f, card.bottom, 0.01f)

        val icons = NoteRenderer.iconRects(outer)
        assertEquals("两枚顶部图标：返回 / 更多", 2, icons.size)
        val designSizes = listOf(
            9.741f to 7.896f,
            10.16f to 9.486f,
        )
        icons.forEachIndexed { index, rect ->
            val (w, h) = designSizes[index]
            assertEquals("图标 $index 宽应与设计稿一致", w, rect.width(), 0.01f)
            assertEquals("图标 $index 高应与设计稿一致", h, rect.height(), 0.01f)
            assertTrue("图标 $index 应在卡面或组件内", rect.left >= outer.left && rect.right <= outer.right)
            assertTrue("图标 $index 应在卡面或组件内", rect.top >= outer.top && rect.bottom <= outer.bottom)
        }
        val back = icons[0]
        val more = icons[1]
        assertTrue("返回箭头贴左上", back.left < card.left + 12f && back.top < card.top + 5f)
        assertTrue("更多钮贴右上", more.right > card.right - 10f && more.top < card.top + 6f)

        val text = NoteRenderer.textRect(outer)
        assertTrue("正文不能压到顶部图标", text.top > maxOf(back.bottom, more.bottom) + 4f)
        assertTrue("正文下沿应接近卡面底部（底部图标已去除）", text.bottom > card.bottom - 7f)
        assertTrue("正文不得越出卡面", text.bottom < card.bottom)
        assertTrue("正文应在卡面内", text.left > card.left && text.right < card.right)
        assertTrue("正文区应保留足够宽度", text.width() / card.width() >= 0.85f)
        assertTrue("正文区应保留足够高度", text.height() / card.height() >= 0.65f)
    }

    @Test
    fun `图标在四比四比例下不被纵向拉扁`() {
        val designAspects = listOf(
            9.741f / 7.896f,
            10.16f / 9.486f,
        )
        NoteRenderer.iconRects(RectF(0f, 0f, 250f, 250f)).forEachIndexed { index, rect ->
            assertEquals(
                "图标 $index 在 4×4 下应保持自身宽高比",
                designAspects[index],
                rect.width() / rect.height(),
                0.005f,
            )
            assertTrue("图标 $index 不应超出组件", rect.left >= 0f && rect.top >= 0f &&
                rect.right <= 250f && rect.bottom <= 250f)
        }
        val outer = RectF(0f, 0f, 250f, 250f)
        val card = NoteRenderer.cardRect(outer)
        val icons = NoteRenderer.iconRects(outer)
        assertTrue("4×4 下图标仍贴卡面上沿", icons[0].top < card.top + 5f && icons[1].top < card.top + 6f)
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
            val expected = NoteRenderer.textRect(scene.outerRect)
            assertEquals(expected.left, box.left, 0.01f)
            assertEquals(expected.top, box.top, 0.01f)
            assertEquals(expected.width(), box.width, 0.01f)
            assertEquals(expected.height(), box.height, 0.01f)
        } finally {
            scene.bitmap.recycle()
        }
    }

    @Test
    fun `渲染浅黄卡面顶部两枚灰色图标与卡外投影`() {
        val bitmap = render(style)
        try {
            val outer = RectF(0f, 0f, 250f, 110f)
            val card = NoteRenderer.cardRect(outer)
            val icons = NoteRenderer.iconRects(outer)
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 110f

            val cardPixel = bitmap.getPixel((125f * sx).toInt(), (55f * sy).toInt())
            assertTrue(
                "卡面应为 #FFF1AB，实际 #${Integer.toHexString(cardPixel)}",
                Color.alpha(cardPixel) == 255 &&
                    Color.red(cardPixel) in 250..255 &&
                    Color.green(cardPixel) in 236..246 &&
                    Color.blue(cardPixel) in 165..177,
            )

            icons.forEachIndexed { index, rect ->
                val count = countIconPixels(bitmap, rect, sx, sy)
                assertTrue("第 $index 枚图标应画上 #948E8E，实际 $count 像素", count > 15)
            }

            // 卡外下沿应看到设计稿那层 25% 黑投影
            var shadowAlpha = 0
            val y = (107.9f * sy).toInt().coerceAtMost(bitmap.height - 1)
            for (x in (card.left * sx).toInt()..(card.right * sx).toInt()) {
                val c = bitmap.getPixel(x.coerceIn(0, bitmap.width - 1), y)
                if (Color.alpha(c) in 4..200) shadowAlpha++
            }
            assertTrue("卡面下沿外应有投影，实际 $shadowAlpha 像素", shadowAlpha > 20)

            // 卡外最左上角应近乎透明（卡面距画布左/上各 2/1 个设计像素）
            val cornerAlpha = Color.alpha(bitmap.getPixel(0, 0))
            assertTrue("画布四角应透出壁纸（或至多极淡投影），实际 alpha=$cornerAlpha", cornerAlpha < 40)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `底部四枚图标已去除 底栏只剩卡面色`() {
        val bitmap = render(style)
        try {
            val outer = RectF(0f, 0f, 250f, 110f)
            val card = NoteRenderer.cardRect(outer)
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 110f
            // 底部四枚图标（清单 / 相机 / 调色板 / 编辑）原先占卡面下沿约 11px；
            // 现在这段区域应是纯卡面色，不应再出现 #948E8E 图标像素。
            val y0 = ((card.bottom - 14f * card.height() / 125f) * sy).toInt().coerceAtLeast(0)
            val y1 = (card.bottom * sy).toInt().coerceAtMost(bitmap.height)
            val x0 = (card.left * sx).toInt().coerceAtLeast(0)
            val x1 = (card.right * sx).toInt().coerceAtMost(bitmap.width)
            var iconPixels = 0
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    if (isIconGray(bitmap.getPixel(x, y))) iconPixels++
                }
            }
            assertEquals("底部不应再残留图标像素", 0, iconPixels)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `换底色只改卡面并保留图标颜色`() {
        val tint = Color.rgb(120, 160, 200)
        val tinted = render(style.copy(backgroundColor = tint))
        try {
            val outer = RectF(0f, 0f, 250f, 110f)
            val icons = NoteRenderer.iconRects(outer)
            val sx = tinted.width / 250f
            val sy = tinted.height / 110f

            assertEquals(
                "卡面应跟随背景色",
                tint,
                tinted.getPixel((125f * sx).toInt(), (55f * sy).toInt()),
            )
            val count = countIconPixels(tinted, icons[0], sx, sy)
            assertTrue("换底色不应改变图标颜色，实际 $count 像素", count > 15)
        } finally {
            tinted.recycle()
        }
    }

    @Test
    fun `自定义图只铺进卡面且不盖住图标`() {
        val file = File(context.cacheDir, "note-custom.png")
        val custom = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        custom.eraseColor(Color.BLUE)
        file.outputStream().use { custom.compress(Bitmap.CompressFormat.PNG, 100, it) }
        custom.recycle()

        val withImage = render(
            style.copy(
                backgroundImagePath = file.absolutePath,
                bgImageScaleMode = ImageScaleMode.CENTER_CROP,
            )
        )
        try {
            val outer = RectF(0f, 0f, 250f, 110f)
            val icons = NoteRenderer.iconRects(outer)
            val sx = withImage.width / 250f
            val sy = withImage.height / 110f

            assertEquals(
                "卡面应铺上用户自选图片",
                Color.BLUE,
                withImage.getPixel((125f * sx).toInt(), (55f * sy).toInt()),
            )
            val count = countIconPixels(withImage, icons[0], sx, sy)
            assertTrue("自定义图不应盖住图标，实际 $count 像素", count > 15)
            // 卡外那圈（左上角）不应被自定义图染色
            val corner = withImage.getPixel(0, 0)
            assertTrue(
                "自定义图不应铺到卡外，实际 #${Integer.toHexString(corner)}",
                Color.blue(corner) < 240 || Color.alpha(corner) < 40,
            )
        } finally {
            withImage.recycle()
        }
    }

    @Test
    fun `底部余量比默认更小`() {
        assertEquals(4f, NoteRenderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            NoteRenderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }
}
