package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.DreamBookRenderer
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
 * 梦想之书（`p_dream_book`）：设计稿 `梦想之书.svg` 是 259×234 的橙色封套，
 * 里面套一层奶油内衬与白色书页，书页正中有一条装订线。纯代码绘制（路线 A）。
 *
 * 本文件锁住产品要求的四件事：**归类明信片风格、默认 4×4**；
 * **橙色封套 + 奶油内衬 + 白色书页三层结构**；**封套底色可换**；正文落在书页内。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DreamBookStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_dream_book" }

    private fun render(widthDp: Int, heightDp: Int, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, widthDp, heightDp, content, style)

    private fun textBox(widthDp: Int, heightDp: Int): CardTextRenderer.TextBox {
        val bitmap = Bitmap.createBitmap(widthDp, heightDp, Bitmap.Config.ARGB_8888)
        try {
            val scene = com.juge.app.render.RenderScene(
                context = context,
                content = "",
                style = style,
                scale = 1f,
                densityScale = 1f,
                targetWidth = widthDp,
                targetHeight = heightDp,
                bitmap = bitmap,
            )
            return CardTextRenderer.textBoxFor(scene)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 分类 / 尺寸 ────────────────────────────────────────────────────

    @Test
    fun `梦想之书归类明信片风格且默认四比四`() {
        assertNotNull(
            "梦想之书应出现在明信片风格行",
            WidgetStyle.POSTCARD_CODE_PRESETS.firstOrNull { it.first == "梦想之书" },
        )
        assertEquals(
            "p_dream_book",
            WidgetStyle.POSTCARD_CODE_PRESETS.single { it.first == "梦想之书" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
        assertEquals(WidgetShape.DREAM_BOOK, style.shape)
        assertEquals("梦想之书", style.shape.displayName)
        assertTrue("梦想之书是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("梦想之书", WidgetStyle.presetDisplayName(style))
        // 无素材：三层卡框、描边、投影与书脊全部由代码绘制
        assertNull(style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    // ── 可调项 ──────────────────────────────────────────────────────────

    @Test
    fun `封套底色可换且卡外留投影透明边`() {
        assertEquals(Color.parseColor("#F7B12E"), style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp, 0.001f) // 设计稿 rx=5 / 259
        assertFalse("设计稿投影由 DreamBookRenderer 画在封套外沿", style.showCardShadow)
        assertTrue("封套可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.DREAM_BOOK))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.DREAM_BOOK))
        assertTrue("卡外那圈要给投影留位置", WidgetShape.DREAM_BOOK.traits().transparentCard)
        assertTrue("背景图只铺进书页，不走整卡铺图", WidgetShape.DREAM_BOOK.traits().drawsOwnBackground)
        assertFalse("圆角跟随用户，不强制直角", WidgetShape.DREAM_BOOK.traits().forcesSquareCorners)
        assertTrue(canAdjustCardCorner(WidgetShape.DREAM_BOOK))
    }

    // ── 几何 ────────────────────────────────────────────────────────────

    @Test
    fun `三层卡框按设计稿比例由外到内收进`() {
        val outer = RectF(0f, 0f, 259f, 234f)
        val cover = DreamBookRenderer.coverRect(outer)
        val lining = DreamBookRenderer.liningRect(outer)
        val page = DreamBookRenderer.pageRect(outer)

        // 封套：x 2~257 / y 1~230（画布 259×234）
        assertEquals(2f, cover.left, 0.01f)
        assertEquals(257f, cover.right, 0.01f)
        assertEquals(1f, cover.top, 0.01f)
        assertEquals(230f, cover.bottom, 0.01f)

        // 内衬：x 6~253 / y 7~225
        assertEquals(6f, lining.left, 0.01f)
        assertEquals(253f, lining.right, 0.01f)
        assertEquals(7f, lining.top, 0.01f)
        assertEquals(225f, lining.bottom, 0.01f)

        // 书页：x 9.75~249.25 / y 9.75~221.25
        assertEquals(9.75f, page.left, 0.01f)
        assertEquals(249.25f, page.right, 0.01f)
        assertEquals(9.75f, page.top, 0.01f)
        assertEquals(221.25f, page.bottom, 0.01f)

        // 由外到内严格收进：三层不互相越界
        assertTrue("内衬应在封套内", lining.left > cover.left && lining.right < cover.right)
        assertTrue("书页应在内衬内", page.left > lining.left && page.right < lining.right)

        // 书脊在画布正中偏左 0.4px（设计稿 x=129.1）
        assertEquals(129.1f, DreamBookRenderer.seamX(outer), 0.05f)
    }

    @Test
    fun `正文安全区落在书页内且不越出书页`() {
        val outer = RectF(0f, 0f, 1000f, 1000f)
        val page = DreamBookRenderer.pageRect(outer)
        val text = DreamBookRenderer.textRect(outer)

        assertTrue("正文左沿应在书页内", text.left > page.left)
        assertTrue("正文右沿应在书页内", text.right < page.right)
        assertTrue("正文上沿应在书页内", text.top > page.top)
        assertTrue("正文下沿应在书页内", text.bottom < page.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / page.width() >= 0.85f)
        assertTrue("正文区应保留足够高度", text.height() / page.height() >= 0.85f)

        // CardTextRenderer 与渲染器共用同一份几何，避免两处各写一遍比例
        val box = textBox(1000, 1000)
        assertEquals(text.left, box.left, 0.01f)
        assertEquals(text.width(), box.width, 0.01f)
        assertEquals(text.top, box.top, 0.01f)
        assertEquals(text.height(), box.height, 0.01f)
    }

    // ── 渲染 ────────────────────────────────────────────────────────────

    @Test
    fun `渲染出橙色封套奶油内衬与白色书页`() {
        val bitmap = render(259, 234)
        try {
            val sx = bitmap.width / 259f
            val sy = bitmap.height / 234f
            fun at(x: Float, y: Float): Int =
                bitmap.getPixel((x * sx).toInt().coerceIn(0, bitmap.width - 1), (y * sy).toInt().coerceIn(0, bitmap.height - 1))

            // 封套带：取 x=4（内衬左沿 6 之前），设计稿橙色 #F7B12E
            val cover = at(4f, 117f)
            assertTrue("封套应为橙色，实际 $cover", Color.red(cover) > 220 && Color.green(cover) in 150..205 && Color.blue(cover) < 90)

            // 内衬带：x=7~9 之间，设计稿奶油色 #F3CEA8
            val lining = at(7.5f, 117f)
            assertTrue("内衬应为奶油色，实际 $lining", Color.red(lining) > 220 && Color.green(lining) > 180 && Color.blue(lining) in 130..195)

            // 书页：左上角避开正文，设计稿 #FAF9F6
            val page = at(30f, 30f)
            assertTrue("书页应接近白，实际 $page", Color.red(page) > 240 && Color.green(page) > 240 && Color.blue(page) > 235)

            // 画布最外圈是透明投影边
            assertEquals(0, Color.alpha(at(0.5f, 0.5f)))
            assertEquals(0, Color.alpha(at(258.5f, 233.5f)))
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `书页中央有一条装订线`() {
        val bitmap = render(259, 234)
        try {
            val sx = bitmap.width / 259f
            val y = (bitmap.height * 0.5f).toInt()
            val seam = DreamBookRenderer.seamX(RectF(0f, 0f, 259f, 234f))
            val center = bitmap.getPixel((seam * sx).toInt(), y)
            val away = bitmap.getPixel((bitmap.width * 0.25f).toInt(), y)
            assertTrue(
                "装订线应比书页略深，实际线 $center / 页 $away",
                Color.red(center) < Color.red(away) - 2 && Color.green(center) < Color.green(away) - 2,
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `脱机预览图落盘供人工查看`() {
        val dir = File("build/verify-render").apply { mkdirs() }
        val bitmap = render(250, 250, "生活不止眼前的苟且，还有诗和远方的田野。")
        try {
            File(dir, "dream_book_4x4.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            bitmap.recycle()
        }
    }
}
