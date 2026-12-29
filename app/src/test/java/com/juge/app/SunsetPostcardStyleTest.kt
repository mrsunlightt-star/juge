package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.CardWindowRenderer
import com.juge.app.render.SunsetPostcardRenderer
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
 * 落霞与孤鹜齐飞（`p_sunset_postcard`）：灰色卡面 + 上方一张横幅照片容器 + 下方整片卡面排正文。
 *
 * 设计稿 `落霞与孤鹜齐飞.svg` 是 235×235 画布，与 4×4 卡面同比例，因此几何断言直接锁设计稿像素：
 * 卡面 `<rect width=235 height=235 fill=#4A4A4A>`、照片容器
 * `<rect width=176 height=70 transform="translate(32 19)">`（直角、无描边、无投影）。
 *
 * 锁住：**归类明信片风格、默认 4:4**；**照片容器可换图**；**卡片背景颜色可定义**。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SunsetPostcardStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val cardStyle: WidgetStyle =
        WidgetStyle.PRESETS.single { it.presetId == "p_sunset_postcard" }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 250, content, style)

    // ── 分类 / 尺寸 / 文案 ──────────────────────────────────────────────

    @Test
    fun `落霞与孤鹜齐飞归类明信片风格且默认四比四`() {
        assertNotNull(
            "落霞与孤鹜齐飞应出现在明信片风格行",
            WidgetStyle.POSTCARD_RENDERED_PRESETS.firstOrNull { it.first == "落霞与孤鹜齐飞" },
        )
        assertEquals(WidgetDisplaySize.SQUARE_4X4, cardStyle.bestDisplaySize)
        assertEquals(WidgetShape.SUNSET_POSTCARD, cardStyle.shape)
        assertEquals("sunset_postcard", cardStyle.presetImageResName)
        assertTrue("落霞与孤鹜齐飞是会员风格", WidgetStyle.isProPreset(cardStyle))
        assertEquals("落霞与孤鹜齐飞", WidgetStyle.presetDisplayName(cardStyle))
        // 版式是「图在上、字紧贴图排」，与同路线明信片同一处结论
        assertEquals("TOP", cardStyle.verticalAlign)
    }

    @Test
    fun `卡面底色可定义且铺整卡`() {
        assertTrue(
            "落霞与孤鹜齐飞的底色就是卡面，应支持「小组件背景颜色」",
            WidgetStyle.supportsBackgroundColor(WidgetShape.SUNSET_POSTCARD),
        )
        assertFalse(
            "底色铺整卡（含正文区），不是文本区专用底板",
            WidgetStyle.hasTextAreaBackground(WidgetShape.SUNSET_POSTCARD),
        )
        // 设计稿卡面 #4A4A4A，默认圆角统一 5dp
        assertEquals(Color.parseColor("#4A4A4A"), cardStyle.backgroundColor)
        assertEquals(5f, cardStyle.cornerRadiusDp, 0.001f)
        // 圆角可调（不在强制直角名单里）
        assertFalse(WidgetShape.SUNSET_POSTCARD.traits().forcesSquareCorners)
        assertTrue(canAdjustCardCorner(WidgetShape.SUNSET_POSTCARD))
    }

    // ── 几何 ────────────────────────────────────────────────────────────

    @Test
    fun `照片容器落在设计稿的矩形上`() {
        val outer = RectF(0f, 0f, 235f, 235f)
        val image = SunsetPostcardRenderer.imageRect(outer)
        // 设计稿 rect x=32 y=19 w=176 h=70，直角无描边 → 矩形即可见范围
        assertEquals(32f, image.left, 0.05f)
        assertEquals(208f, image.right, 0.05f)
        assertEquals(19f, image.top, 0.05f)
        assertEquals(89f, image.bottom, 0.05f)
        // 容器比例 176:70 ≈ 2.514
        assertEquals(176f / 70f, image.width() / image.height(), 0.005f)
    }

    @Test
    fun `正文安全区完全落在照片容器下方`() {
        val outer = RectF(0f, 0f, 1000f, 1000f)
        val image = SunsetPostcardRenderer.imageRect(outer)
        val text = SunsetPostcardRenderer.textRect(outer)

        assertTrue("正文不得压到照片容器", text.top >= image.bottom)
        assertTrue("正文不得越出卡片左沿", text.left >= outer.left)
        assertTrue("正文不得越出卡片右沿", text.right <= outer.right)
        assertTrue("正文不得越出卡片下沿", text.bottom <= outer.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.70f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.30f)
    }

    @Test
    fun `照片容器比例走统一的裁图入口`() {
        val aspect = requireNotNull(CardWindowRenderer.imageAspectRatio(WidgetShape.SUNSET_POSTCARD))
        assertEquals(SunsetPostcardRenderer.imageAspectRatio(), aspect, 0.0001f)
        assertEquals(176f / 70f, aspect, 0.005f)

        // 内置素材按容器比例出图：铺进容器不会被 STRETCH 再拉扁一次
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(R.drawable.sunset_postcard)
            .use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("落霞与孤鹜齐飞素材无法解码")
        try {
            assertEquals("素材比例应与容器一致", aspect, bitmap.width.toFloat() / bitmap.height, 0.01f)
            assertTrue("素材长边应达到 4×4 渲染所需的分辨率", bitmap.width >= 1600)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 换图 ────────────────────────────────────────────────────────────

    @Test
    fun `照片容器里的图可被用户替换`() {
        val file = File(context.cacheDir, "sunset-postcard-custom.png")
        val custom = Bitmap.createBitmap(420, 200, Bitmap.Config.ARGB_8888)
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
            // 容器中心（x 50% / y 23%）应是用户选的那张图
            assertEquals(
                "照片容器应显示用户自选的图片",
                Color.BLUE,
                bitmap.getPixel((bitmap.width * 0.5f).toInt(), (bitmap.height * 0.23f).toInt()),
            )
            // 容器之外（下方正文区）仍是卡面底色，不会被用户图盖掉
            assertEquals(
                "正文区应保持卡面底色",
                Color.parseColor("#4A4A4A"),
                bitmap.getPixel((bitmap.width * 0.5f).toInt(), (bitmap.height * 0.75f).toInt()),
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `换底色只改卡面，照片仍在容器里`() {
        val tint = Color.rgb(32, 52, 88)
        val bitmap = render(cardStyle.copy(backgroundColor = tint))
        try {
            // 正文区（容器以下）跟随卡面底色
            assertEquals(
                "正文区应跟随背景色",
                tint,
                bitmap.getPixel((bitmap.width * 0.5f).toInt(), (bitmap.height * 0.75f).toInt()),
            )
            // 容器内部仍是照片，不被底色盖掉
            val inImage = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.23f).toInt(),
            )
            assertTrue("照片容器内不应被底色盖掉", inImage != tint)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 投影 / 内缩 ─────────────────────────────────────────────────────

    @Test
    fun `没有投影且卡片按 5dp 圆角满幅铺到组件边`() {
        assertNull("落霞与孤鹜齐飞不应声明整卡投影", WidgetShape.SUNSET_POSTCARD.traits().cardShadow)
        assertFalse("预设不打开整卡投影", cardStyle.showCardShadow)
        val bitmap = render(cardStyle)
        try {
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 250f
            // 默认 5dp 圆角：左上角 (1dp, 1dp) 在圆角外，应透出壁纸
            val corner = bitmap.getPixel((1f * sx).toInt(), (1f * sy).toInt())
            assertTrue("圆角外左上角应透明，实际 alpha=${Color.alpha(corner)}", Color.alpha(corner) < 16)
            // 上边中点仍是卡面，证明卡片满幅铺到组件边、没有多余内缩
            val edge = bitmap.getPixel((bitmap.width * 0.5f).toInt(), (1f * sy).toInt())
            assertEquals("卡片应满幅铺到组件边", 255, Color.alpha(edge))
            assertEquals("上边中点应是设计稿卡面灰色", Color.parseColor("#4A4A4A"), edge)
            // 圆角内侧仍是 #4A4A4A 卡面
            val inside = bitmap.getPixel((10f * sx).toInt(), (10f * sy).toInt())
            assertEquals("圆角内侧应是设计稿卡面灰色", Color.parseColor("#4A4A4A"), inside)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `正文区的行数预算放宽底部余量`() {
        assertEquals(4f, SunsetPostcardRenderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            "放宽后的余量必须小于通用默认值，否则这个常量没有意义",
            SunsetPostcardRenderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }
}
