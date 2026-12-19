package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardNo2Renderer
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
 * 2 号卡片（`p_card_no2`）：米色卡面 + 左侧一张带画框投影的竖版图片容器 + 右下角圆形星标，
 * 正文排在图片容器右侧的整片卡面；右下角星标作为障碍块，正文与出处压到它时退到左侧。
 *
 * 设计稿 `2 号卡片.svg` 是 250×120 画布，与 4×2 卡面同比例，因此几何断言直接锁设计稿的像素值：
 * 卡面 `<rect width=250 height=120 rx=5 fill=#F8E8CE>`、图片容器
 * `<rect x=5 y=5 width=94 height=110 rx=5>`、星标 `<rect x=226.5 y=98.5 w=21 h=21 rx=10.5>`。
 *
 * 本文件锁住产品要求的三件事：**归类经典风格、默认 4:2**；
 * **图片容器可换图**；**卡片背景颜色可定义**。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardNo2StyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private val cardStyle: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_card_no2" }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 120, content, style)

    // ── 分类 / 尺寸 / 文案 ──────────────────────────────────────────────

    @Test
    fun `2 号卡片归类经典风格且默认四比二`() {
        assertNotNull(
            "2 号卡片应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "2 号卡片" },
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, cardStyle.bestDisplaySize)
        assertEquals(WidgetShape.CARD_NO2, cardStyle.shape)
        assertEquals("card_no2", cardStyle.presetImageResName)
        assertTrue("2 号卡片是会员风格", WidgetStyle.isProPreset(cardStyle))
        assertEquals("2 号卡片", WidgetStyle.presetDisplayName(cardStyle))
    }

    @Test
    fun `卡面底色可定义且铺整卡`() {
        assertTrue(
            "2 号卡片的底色就是卡面，应支持「小组件背景颜色」",
            WidgetStyle.supportsBackgroundColor(WidgetShape.CARD_NO2),
        )
        assertFalse(
            "底色铺整卡（含正文区），不是文本区专用底板",
            WidgetStyle.hasTextAreaBackground(WidgetShape.CARD_NO2),
        )
        // 设计稿卡面 #F8E8CE
        assertEquals(Color.parseColor("#F8E8CE"), cardStyle.backgroundColor)
        assertEquals(5f, cardStyle.cornerRadiusDp, 0.001f)
        // 圆角是卡面的圆角，步进器可用（不在强制直角名单里）
        assertFalse(WidgetShape.CARD_NO2.traits().forcesSquareCorners)
        assertTrue(canAdjustCardCorner(WidgetShape.CARD_NO2))
    }

    // ── 几何 ────────────────────────────────────────────────────────────

    @Test
    fun `图片容器落在设计稿的矩形上`() {
        val outer = RectF(0f, 0f, 250f, 120f)
        val image = CardNo2Renderer.imageRect(outer)
        // 设计稿 rect x=5 y=5 w=94 h=110，无描边 → 右沿 99 / 下沿 115
        assertEquals(5f, image.left, 0.01f)
        assertEquals(99f, image.right, 0.01f)
        assertEquals(5f, image.top, 0.01f)
        assertEquals(115f, image.bottom, 0.01f)
        // 按设计稿画布（250×120）对位时，容器就是设计稿那 94×110
        assertEquals(94f / 110f, image.width() / image.height(), 0.005f)

        // 真实 4×2 卡面是 250×110（比设计稿矮 8.3%），容器在其中是 94 × 100.83 ≈ 0.932
        val realCard = RectF(0f, 0f, 250f, 110f)
        val realImage = CardNo2Renderer.imageRect(realCard)
        assertEquals(
            "真实 4×2 卡面上容器的宽高比",
            CardNo2Renderer.imageAspectRatio(),
            realImage.width() / realImage.height(),
            0.002f,
        )
    }

    @Test
    fun `正文安全区落在图片右侧并一直排到卡面底部 星标作为右下障碍块`() {
        val outer = RectF(0f, 0f, 1000f, 1000f)
        val image = CardNo2Renderer.imageRect(outer)
        val badge = CardNo2Renderer.badgeRect(outer)
        val text = CardNo2Renderer.textRect(outer)

        assertTrue("正文不得压到图片容器", text.left >= image.right)
        assertTrue("正文不得越出卡片右沿", text.right <= outer.right)
        assertTrue("正文不得越出卡片下沿", text.bottom <= outer.bottom)
        // 2026-12-19：出处与末行不再悬在星标上方，正文区要一直落到卡面底部一行；
        // 星标本身由 CardTextRenderer 登记为障碍块，压在它纵向范围的行会收窄到星标左侧。
        assertTrue("正文区下沿应落到星标纵向范围所在的最底行", text.bottom > badge.top)
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.45f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.55f)
    }

    @Test
    fun `图片容器比例走统一的裁图入口`() {
        val aspect = requireNotNull(CardWindowRenderer.imageAspectRatio(WidgetShape.CARD_NO2))
        assertEquals(CardNo2Renderer.imageAspectRatio(), aspect, 0.0001f)
        assertEquals(0.932f, aspect, 0.002f)

        // 内置素材按容器比例出图：铺进容器不会被 STRETCH 再拉扁一次
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(R.drawable.card_no2)
            .use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("2 号卡片素材无法解码")
        try {
            assertEquals("素材比例应与容器一致", aspect, bitmap.width.toFloat() / bitmap.height, 0.01f)
            assertTrue("素材长边应达到 4×2 渲染所需的分辨率", bitmap.height >= 1200)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 换图 ────────────────────────────────────────────────────────────

    @Test
    fun `图片容器里的图可被用户替换`() {
        val file = File(context.cacheDir, "card-no2-custom.png")
        val custom = Bitmap.createBitmap(300, 350, Bitmap.Config.ARGB_8888)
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
            // 容器中心（x 20.8% / y 50%）应是用户选的那张图
            assertEquals(
                "图片容器应显示用户自选的图片",
                Color.BLUE,
                bitmap.getPixel((bitmap.width * 0.208f).toInt(), (bitmap.height * 0.5f).toInt()),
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
            // 正文区（容器右侧）跟随卡面底色
            assertEquals(
                "正文区应跟随背景色",
                tint,
                bitmap.getPixel((bitmap.width * 0.7f).toInt(), (bitmap.height * 0.5f).toInt()),
            )
            // 容器内部仍是画面，不被底色盖掉
            val inImage = bitmap.getPixel(
                (bitmap.width * 0.208f).toInt(),
                (bitmap.height * 0.5f).toInt(),
            )
            assertTrue("图片容器内不应被底色盖掉", inImage != tint)
        } finally {
            bitmap.recycle()
        }
    }

    // ── 投影 / 星标 ─────────────────────────────────────────────────────

    @Test
    fun `画框投影按设计稿参数且不是整卡投影`() {
        val shadow = CardNo2Renderer.WINDOW_SHADOW
        assertEquals("画框投影偏移 dx", 2f, shadow.dxDp, 0.001f)
        assertEquals("画框投影偏移 dy", 2f, shadow.dyDp, 0.001f)
        assertEquals("画框投影 σ", 1f, shadow.sigmaDp, 0.001f)
        assertEquals("画框投影是 25% 黑", 0x40000000, shadow.color)

        // 设计稿只给图片容器挂了 filter，卡面本身没有投影：
        // 不能登记成 DESIGN_CARD_SHADOWS（那是整卡投影，会带内缩、卡片本体变小）
        assertNull("2 号卡片不应声明整卡投影", WidgetShape.CARD_NO2.traits().cardShadow)
        assertFalse("预设不打开整卡投影", cardStyle.showCardShadow)
    }

    @Test
    fun `右下角星标按设计稿位置绘制`() {
        val outer = RectF(0f, 0f, 250f, 120f)
        val badge = CardNo2Renderer.badgeRect(outer)
        // 设计稿 rect x=226.5 y=98.5 w=21 h=21（圆心 237,109）
        assertEquals(226.5f, badge.left, 0.01f)
        assertEquals(247.5f, badge.right, 0.01f)
        assertEquals(98.5f, badge.top, 0.01f)
        assertEquals(119.5f, badge.bottom, 0.01f)
        assertEquals("星标是正圆", badge.width(), badge.height(), 0.01f)

        // 4×4 上星标仍必须是正圆：直径只跟卡高走，不能把宽高各自乘卡面宽/高
        val square = CardNo2Renderer.badgeRect(RectF(0f, 0f, 250f, 250f))
        assertEquals("4×4 上星标被拉成了椭圆", square.width(), square.height(), 0.01f)
        // 4×4 上星标不跟着卡高放大：直径仍是设计稿的 21dp（与 4×2 同尺寸）
        assertEquals("4×4 上星标直径应与 4×2 一致", 21f, square.width(), 0.01f)

        // 画面里星标圆心处是深色星形（比米色卡面暗），圆环外圈是卡面底色
        val bitmap = render(cardStyle)
        try {
            val center = bitmap.getPixel(
                (bitmap.width * badge.centerX() / 250f).toInt(),
                (bitmap.height * badge.centerY() / 120f).toInt(),
            )
            val cardColor = Color.parseColor("#F8E8CE")
            assertTrue("星标中心应有深色星形，实测 rgba=$center", center != cardColor)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `卡片四周没有多余内缩`() {
        val bitmap = render(cardStyle)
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
        assertEquals(4f, CardNo2Renderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            "放宽后的余量必须小于通用默认值，否则这个常量没有意义",
            CardNo2Renderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }
}
