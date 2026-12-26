package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.DingdingRenderer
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

/**
 * 钉钉（`p_dingding`）：设计稿 `钉钉 1226.svg`（252×145 画布）——
 * 橙色圆角外框 `rect x=7 y=9 w=240 h=128 rx=5 fill=#FFB751`，
 * 里面嵌一层浅灰内卡面 `rect x=10 y=11 w=235 h=124 rx=5 fill=#F6F6F6`，
 * 左上角压着一枚红色图钉（矢量 `dingding_pin`，包围盒 x 4.71~22.29 / y 3.50~25.49）；
 * 另有橙色光晕（σ=1 / #FFB751 72%）与 10% 黑卡面投影（σ=2）。
 *
 * 锁住：**归类经典风格、默认 4×2**；**无整卡素材**；**内卡面底色可换**；
 * 图钉保留原稿多色、不被染色。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DingdingStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_dingding" }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 110, content, style)

    @Test
    fun `钉钉归类经典风格且默认四比二`() {
        assertNotNull(
            "钉钉应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "钉钉" },
        )
        assertEquals(
            "p_dingding",
            WidgetStyle.CLASSIC_PRESETS.single { it.first == "钉钉" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(WidgetShape.DINGDING, style.shape)
        assertTrue("钉钉是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("钉钉", WidgetStyle.presetDisplayName(style))
        assertEquals("—— 钉钉", style.authorSignature)
        assertNull("图钉是矢量资源，不需要整卡位图", style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `内卡面底色可换且自定义图由家族自己摆放`() {
        assertTrue("内卡面底色可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.DINGDING))
        assertFalse("底色铺内卡面而不是单个文本区", WidgetStyle.hasTextAreaBackground(WidgetShape.DINGDING))
        assertTrue("外框与图钉由家族自己摆，自定义图只铺进内卡面", WidgetShape.DINGDING.traits().drawsOwnBackground)
        assertTrue("外框四周留了透明边", WidgetShape.DINGDING.traits().transparentCard)
        assertFalse("圆角跟随用户，不强制直角", WidgetShape.DINGDING.traits().forcesSquareCorners)
        assertTrue("圆角滑条仍可用", canAdjustCardCorner(WidgetShape.DINGDING))
        assertNull("设计稿投影由渲染器自己画，不声明整卡投影", WidgetShape.DINGDING.traits().cardShadow)
        assertFalse("预设不打开整卡投影", style.showCardShadow)
        assertEquals(Color.parseColor("#F6F6F6"), style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp, 0.001f)
    }

    @Test
    fun `外框内卡面图钉与正文安全区按设计稿比例落位`() {
        val outer = RectF(0f, 0f, 252f, 145f)
        val frame = DingdingRenderer.frameRect(outer)
        assertEquals(7f, frame.left, 0.01f)
        assertEquals(9f, frame.top, 0.01f)
        assertEquals(247f, frame.right, 0.01f)
        assertEquals(137f, frame.bottom, 0.01f)

        val card = DingdingRenderer.cardRect(outer)
        assertEquals(10f, card.left, 0.01f)
        assertEquals(11f, card.top, 0.01f)
        assertEquals(245f, card.right, 0.01f)
        assertEquals(135f, card.bottom, 0.01f)
        assertTrue("内卡面应在外框内部", card.left > frame.left && card.right < frame.right)
        assertTrue(card.top > frame.top && card.bottom < frame.bottom)

        val pin = DingdingRenderer.pinRect(outer)
        assertEquals(4.5f, pin.left, 0.01f)
        assertEquals(3.5f, pin.top, 0.01f)
        assertEquals(18f, pin.width(), 0.01f)
        assertEquals(22f, pin.height(), 0.01f)
        assertTrue("图钉应压在卡片左上角", pin.left < card.left && pin.top < card.top)
        assertTrue("图钉不算太大", pin.right < outer.width() * 0.15f)

        val text = DingdingRenderer.textRect(outer)
        assertTrue("正文不能压到图钉", text.left > pin.right)
        assertTrue("正文左沿应在内卡面内", text.left > card.left)
        assertTrue("正文上沿应在内卡面内", text.top > card.top)
        assertTrue("正文右沿应在内卡面内", text.right < card.right)
        assertTrue("正文下沿应在内卡面内", text.bottom < card.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / card.width() >= 0.80f)
        assertTrue("正文区应保留足够高度", text.height() / card.height() >= 0.80f)
    }

    @Test
    fun `图钉保持设计稿宽高比且落在组件内部`() {
        val designAspect = 18f / 22f
        listOf(
            RectF(0f, 0f, 250f, 110f),
            RectF(0f, 0f, 250f, 250f),
        ).forEach { outer ->
            val pin = DingdingRenderer.pinRect(outer)
            assertEquals(designAspect, pin.width() / pin.height(), 0.001f)
            assertTrue("图钉左上角应在组件内", pin.left >= 0f && pin.top >= 0f)
            assertTrue("图钉右下角应在组件内", pin.right <= outer.width() && pin.bottom <= outer.height())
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
            val expected = DingdingRenderer.textRect(scene.outerRect)
            assertEquals(expected.left, box.left, 0.01f)
            assertEquals(expected.top, box.top, 0.01f)
            assertEquals(expected.width(), box.width, 0.01f)
            assertEquals(expected.height(), box.height, 0.01f)
        } finally {
            scene.bitmap.recycle()
        }
    }

    @Test
    fun `渲染橙色外框浅灰卡面与多色图钉且卡外透明`() {
        val bitmap = render(style)
        try {
            val outer = RectF(0f, 0f, 250f, 110f)
            val frame = DingdingRenderer.frameRect(outer)
            val card = DingdingRenderer.cardRect(outer)
            val pin = DingdingRenderer.pinRect(outer)
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 110f

            val framePixel = bitmap.getPixel(
                (((frame.left + card.left) / 2f) * sx).toInt(),
                (frame.centerY() * sy).toInt(),
            )
            assertTrue(
                "橙边应为 #FFB751，实际 #${Integer.toHexString(framePixel)}",
                Color.alpha(framePixel) == 255 &&
                    Color.red(framePixel) in 250..255 &&
                    Color.green(framePixel) in 180..188 &&
                    Color.blue(framePixel) in 78..86,
            )

            val cardPixel = bitmap.getPixel(
                ((card.right - 12f) * sx).toInt(),
                ((card.centerY() - 8f) * sy).toInt(),
            )
            assertTrue(
                "内卡面应为 #F6F6F6，实际 #${Integer.toHexString(cardPixel)}",
                Color.alpha(cardPixel) == 255 &&
                    Color.red(cardPixel) in 240..250 &&
                    Color.green(cardPixel) in 240..250 &&
                    Color.blue(cardPixel) in 240..250,
            )

            // 外框外侧紧挨一圈设计稿光晕（带宽约 σ=1~2px），再往外才是透明边
            val halo = bitmap.getPixel(
                ((frame.left - 1.2f) * sx).toInt(),
                (frame.centerY() * sy).toInt(),
            )
            assertTrue(
                "外框外沿应有橙色光晕，实际 alpha=${Color.alpha(halo)} #${Integer.toHexString(halo)}",
                Color.alpha(halo) in 8..220 &&
                    Color.red(halo) > Color.green(halo) && Color.green(halo) > Color.blue(halo),
            )
            assertEquals("光晕之外应透出壁纸", 0, Color.alpha(bitmap.getPixel(0, bitmap.height / 2)))
            assertEquals("四角不应画出内容", 0, Color.alpha(bitmap.getPixel(0, 0)))

            // 图钉探出卡面（外框上方）的部分，外侧也带橙色光晕
            var pinGlow = 0
            for (y in 1 until (frame.top * sy).toInt()) {
                for (x in 1 until bitmap.width) {
                    val c = bitmap.getPixel(x, y)
                    val a = Color.alpha(c)
                    if (a in 8..220 && Color.red(c) > Color.green(c) && Color.green(c) > Color.blue(c)) {
                        pinGlow++
                    }
                }
            }
            assertTrue("图钉探出卡面的轮廓外应有橙色光晕，实际 $pinGlow 像素", pinGlow > 50)

            // 图钉保留设计稿配色：红色主体 + 深蓝灰轮廓
            var red = 0
            var dark = 0
            val x0 = (pin.left * sx).toInt().coerceAtLeast(0)
            val y0 = (pin.top * sy).toInt().coerceAtLeast(0)
            val x1 = (pin.right * sx).toInt().coerceAtMost(bitmap.width)
            val y1 = (pin.bottom * sy).toInt().coerceAtMost(bitmap.height)
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    val c = bitmap.getPixel(x, y)
                    if (Color.alpha(c) < 200) continue
                    if (Color.red(c) > 200 && Color.green(c) < 110 && Color.blue(c) < 100) red++
                    if (Color.red(c) < 70 && Color.green(c) < 80 && Color.blue(c) < 100) dark++
                }
            }
            assertTrue("图钉应画上红色主体，实际 $red 像素", red > 100)
            assertTrue("图钉应画上深蓝灰轮廓，实际 $dark 像素", dark > 40)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `换底色只改内卡面且自定义图只铺进内卡面`() {
        val tint = Color.rgb(120, 160, 200)
        val tinted = render(style.copy(backgroundColor = tint))
        try {
            val outer = RectF(0f, 0f, 250f, 110f)
            val frame = DingdingRenderer.frameRect(outer)
            val card = DingdingRenderer.cardRect(outer)
            val sx = tinted.width / 250f
            val sy = tinted.height / 110f

            val inCard = tinted.getPixel(
                ((card.right - 12f) * sx).toInt(),
                ((card.centerY() - 8f) * sy).toInt(),
            )
            assertEquals("内卡面应跟随背景色", tint, inCard)
            val onFrame = tinted.getPixel(
                (((frame.left + card.left) / 2f) * sx).toInt(),
                (frame.centerY() * sy).toInt(),
            )
            assertTrue(
                "橙色外框不应被底色盖掉，实际 #${Integer.toHexString(onFrame)}",
                Color.red(onFrame) in 250..255 && Color.blue(onFrame) in 78..86,
            )
        } finally {
            tinted.recycle()
        }

        val file = File(context.cacheDir, "dingding-custom.png")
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
            val frame = DingdingRenderer.frameRect(outer)
            val card = DingdingRenderer.cardRect(outer)
            val sx = withImage.width / 250f
            val sy = withImage.height / 110f

            assertEquals(
                "内卡面应铺上用户自选图片",
                Color.BLUE,
                withImage.getPixel(
                    ((card.right - 12f) * sx).toInt(),
                    ((card.centerY() - 8f) * sy).toInt(),
                ),
            )
            val onFrame = withImage.getPixel(
                (((frame.left + card.left) / 2f) * sx).toInt(),
                (frame.centerY() * sy).toInt(),
            )
            assertTrue(
                "自定义图不应盖住橙色外框，实际 #${Integer.toHexString(onFrame)}",
                Color.red(onFrame) in 250..255 && Color.blue(onFrame) in 78..86,
            )
        } finally {
            withImage.recycle()
        }
    }

    @Test
    fun `底部余量比默认更小`() {
        assertEquals(4f, DingdingRenderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            DingdingRenderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }
}
