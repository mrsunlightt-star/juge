package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardNo3Renderer
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.CardWindowRenderer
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
 * 3 号卡片（`p_card_no3`）：芥末黄卡面 + 上方一条带画框投影的横幅图片容器 + 下方整片卡面排正文。
 *
 * 设计稿 `3 号卡片.svg` 是 250×250 画布，与 4×4 卡面同比例，因此几何断言直接锁设计稿的像素值：
 * 卡面 `<rect width=250 height=250 rx=5 fill=#F7B12E>`（2026-12-28 起压到暖纸赭黄 #D9AE62）、图片容器
 * `<rect x=4 y=9 width=243 height=116 rx=5>`。
 *
 * 本文件锁住产品要求的三件事：**归类明信片风格、默认 4:4**；
 * **图片容器可换图**；**卡片背景颜色可定义**。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardNo3StyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val cardStyle: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_card_no3" }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 250, content, style)

    // ── 分类 / 尺寸 / 文案 ──────────────────────────────────────────────

    @Test
    fun `3 号卡片归类明信片风格且默认四比四`() {
        assertNotNull(
            "3 号卡片应出现在明信片风格行",
            WidgetStyle.POSTCARD_RENDERED_PRESETS.firstOrNull { it.first == "3 号卡片" },
        )
        assertEquals(WidgetDisplaySize.SQUARE_4X4, cardStyle.bestDisplaySize)
        assertEquals(WidgetShape.CARD_NO3, cardStyle.shape)
        assertEquals("card_no3", cardStyle.presetImageResName)
        assertTrue("3 号卡片是会员风格", WidgetStyle.isProPreset(cardStyle))
        assertEquals("3 号卡片", WidgetStyle.presetDisplayName(cardStyle))
        // 版式是「图在上、字紧贴图排」，与卡面嵌图片容器的同类明信片同一处结论
        assertEquals("TOP", cardStyle.verticalAlign)
    }

    @Test
    fun `卡面底色可定义且铺整卡`() {
        assertTrue(
            "3 号卡片的底色就是卡面，应支持「小组件背景颜色」",
            WidgetStyle.supportsBackgroundColor(WidgetShape.CARD_NO3),
        )
        assertFalse(
            "底色铺整卡（含正文区），不是文本区专用底板",
            WidgetStyle.hasTextAreaBackground(WidgetShape.CARD_NO3),
        )
        // 2026-12-28：芥末黄 #F7B12E 压到纸系暖赭 #D9AE62
        assertEquals(Color.parseColor("#D9AE62"), cardStyle.backgroundColor)
        assertEquals(5f, cardStyle.cornerRadiusDp, 0.001f)
        // 圆角是卡面的圆角，步进器可用（不在强制直角名单里）
        assertFalse(WidgetShape.CARD_NO3.traits().forcesSquareCorners)
        assertTrue(canAdjustCardCorner(WidgetShape.CARD_NO3))
    }

    // ── 几何 ────────────────────────────────────────────────────────────

    @Test
    fun `图片容器落在设计稿的矩形上`() {
        val outer = RectF(0f, 0f, 250f, 250f)
        val image = CardNo3Renderer.imageRect(outer)
        // 设计稿 rect x=4 y=9 w=243 h=116，无描边 → 矩形即可见范围（右沿 4+243=247）
        assertEquals(4f, image.left, 0.01f)
        assertEquals(247f, image.right, 0.01f)
        assertEquals(9f, image.top, 0.01f)
        assertEquals(125f, image.bottom, 0.01f)
        // 容器比例 243:116 ≈ 2.095
        assertEquals(243f / 116f, image.width() / image.height(), 0.005f)
    }

    @Test
    fun `正文安全区完全落在图片容器下方`() {
        val outer = RectF(0f, 0f, 1000f, 1000f)
        val image = CardNo3Renderer.imageRect(outer)
        val text = CardNo3Renderer.textRect(outer)

        assertTrue("正文不得压到图片容器", text.top >= image.bottom)
        assertTrue("正文不得越出卡片右沿", text.right <= outer.right)
        assertTrue("正文不得越出卡片下沿", text.bottom <= outer.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.80f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.30f)
    }

    @Test
    fun `图片容器比例走统一的裁图入口`() {
        val aspect = requireNotNull(CardWindowRenderer.imageAspectRatio(WidgetShape.CARD_NO3))
        assertEquals(CardNo3Renderer.imageAspectRatio(), aspect, 0.0001f)
        assertEquals(243f / 116f, aspect, 0.001f)

        // 内置素材按容器比例出图：铺进容器不会被 STRETCH 再拉扁一次
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(R.drawable.card_no3)
            .use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("3 号卡片素材无法解码")
        try {
            assertEquals("素材比例应与容器一致", aspect, bitmap.width.toFloat() / bitmap.height, 0.01f)
            assertTrue("素材长边应达到 4×4 渲染所需的分辨率", bitmap.width >= 1600)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 换图 ────────────────────────────────────────────────────────────

    @Test
    fun `图片容器里的图可被用户替换`() {
        val file = File(context.cacheDir, "card-no3-custom.png")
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
            // 容器中心（x 50% / y 27%）应是用户选的那张图
            assertEquals(
                "图片容器应显示用户自选的图片",
                Color.BLUE,
                bitmap.getPixel((bitmap.width * 0.5f).toInt(), (bitmap.height * 0.27f).toInt()),
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `换底色只改卡面，图片仍在容器里`() {
        val tint = Color.rgb(90, 140, 200)
        val bitmap = render(cardStyle.copy(backgroundColor = tint))
        try {
            // 正文区（容器以下）跟随卡面底色
            assertEquals(
                "正文区应跟随背景色",
                tint,
                bitmap.getPixel((bitmap.width * 0.5f).toInt(), (bitmap.height * 0.85f).toInt()),
            )
            // 容器内部仍是画面，不被底色盖掉
            val inImage = bitmap.getPixel(
                (bitmap.width * 0.5f).toInt(),
                (bitmap.height * 0.27f).toInt(),
            )
            assertTrue("图片容器内不应被底色盖掉", inImage != tint)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 投影 ────────────────────────────────────────────────────────────

    @Test
    fun `画框投影按设计稿参数且不是整卡投影`() {
        val shadow = CardNo3Renderer.WINDOW_SHADOW
        assertEquals("画框投影偏移 dy", 2f, shadow.dyDp, 0.001f)
        assertEquals("画框投影 σ", 1f, shadow.sigmaDp, 0.001f)
        assertEquals("画框投影是 25% 黑", 0x40000000, shadow.color)

        // 设计稿只给图片容器挂了 filter，卡面本身没有投影：
        // 不能登记成 DESIGN_CARD_SHADOWS（那是整卡投影，会带内缩、卡片本体变小）
        assertNull("3 号卡片不应声明整卡投影", WidgetShape.CARD_NO3.traits().cardShadow)
        assertFalse("预设不打开整卡投影", cardStyle.showCardShadow)
    }

    @Test
    fun `卡片四周没有多余内缩`() {
        val style = cardStyle
        val bitmap = render(style)
        try {
            // 卡面圆角只有 5dp，左上角一点点就已经是卡面底色
            val corner = bitmap.getPixel(
                (bitmap.width * 0.01f).toInt(),
                (bitmap.height * 0.01f).toInt(),
            )
            assertTrue(
                "卡片应满幅铺到组件边（无内缩），左上角实测 rgba=$corner",
                Color.alpha(corner) == 255,
            )
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `正文区的行数预算放宽底部余量`() {
        assertEquals(4f, CardNo3Renderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            "放宽后的余量必须小于通用默认值，否则这个常量没有意义",
            CardNo3Renderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }
}
