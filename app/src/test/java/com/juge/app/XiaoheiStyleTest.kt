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
import com.juge.app.render.XiaoheiRenderer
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
 * 小黑（`p_xiaohei`）：暖杏色圆角卡 + 左侧倾斜橘边相纸照片 + 右侧留白排正文。
 *
 * 设计稿 `小黑.svg`（258×133 画布）实测：卡面 x 4~254 / y 4~129（rx=5，fill=#F7DDC3），
 * 相纸 x=-10.1977 y=19.981 w=92.6297 h=114.128 绕左上角旋转 -15.6455°，橘边 #D0651F 宽 3。
 *
 * 锁住：**归类经典风格、默认 4×2**；**相纸画面可换图**；**卡片背景颜色可定义**。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XiaoheiStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_xiaohei" }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 110, content, style)

    @Test
    fun `小黑归类经典风格且默认四比二`() {
        assertNotNull(
            "小黑应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "小黑" },
        )
        assertEquals(
            "p_xiaohei",
            WidgetStyle.CLASSIC_PRESETS.single { it.first == "小黑" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(WidgetShape.XIAOHEI, style.shape)
        assertEquals("xiaohei", style.presetImageResName)
        assertFalse("小黑 2026-12-28 起为免费脸面款", WidgetStyle.isProPreset(style))
        assertEquals("小黑", WidgetStyle.presetDisplayName(style))
        assertEquals("—— 小黑", style.authorSignature)
    }

    @Test
    fun `卡面底色可定义且相纸由家族自己摆放`() {
        assertTrue("卡面底色可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.XIAOHEI))
        assertFalse("底色铺整卡而不是单个文本区", WidgetStyle.hasTextAreaBackground(WidgetShape.XIAOHEI))
        assertEquals(Color.parseColor("#F7DDC3"), style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp, 0.001f)
        assertTrue("相纸只铺进左侧容器，整卡铺图会盖掉卡面", WidgetShape.XIAOHEI.traits().drawsOwnBackground)
        assertTrue("卡面四周留了投影透明边", WidgetShape.XIAOHEI.traits().transparentCard)
        assertFalse("圆角跟随用户，不强制直角", WidgetShape.XIAOHEI.traits().forcesSquareCorners)
        assertTrue(canAdjustCardCorner(WidgetShape.XIAOHEI))
        assertNull("投影由渲染器自己画，不声明整卡投影", WidgetShape.XIAOHEI.traits().cardShadow)
        assertFalse("预设不打开整卡投影", style.showCardShadow)
    }

    @Test
    fun `卡面与正文安全区几何按设计稿比例`() {
        val outer = RectF(0f, 0f, 258f, 133f)
        val card = XiaoheiRenderer.cardRect(outer)
        assertEquals(4f, card.left, 0.05f)
        assertEquals(254f, card.right, 0.05f)
        assertEquals(4f, card.top, 0.05f)
        assertEquals(129f, card.bottom, 0.05f)

        val text = XiaoheiRenderer.textRect(outer)
        // 相纸旋转后最右沿在 x≈109.8，正文从 118 起排
        assertTrue("正文不得压到相纸", text.left >= 118f)
        assertTrue("正文应保留足够宽度", text.width() / outer.width() >= 0.45f)
        assertTrue("正文应保留足够高度", text.height() / outer.height() >= 0.70f)
        assertTrue(text.top < text.bottom)
        assertTrue(text.right <= card.right)
    }

    @Test
    fun `相纸比例走统一裁图入口且与素材一致`() {
        val aspect = requireNotNull(CardWindowRenderer.imageAspectRatio(WidgetShape.XIAOHEI))
        assertEquals(XiaoheiRenderer.imageAspectRatio(), aspect, 0.0001f)
        // 相纸在真实 4×2 卡面上的宽高比 ≈ 0.951
        assertEquals(0.9509f, aspect, 0.01f)

        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(R.drawable.xiaohei)
            .use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("小黑素材无法解码")
        try {
            assertEquals("内置素材比例应与相纸一致", aspect, bitmap.width.toFloat() / bitmap.height, 0.01f)
            assertTrue("素材长边应有足够分辨率", maxOf(bitmap.width, bitmap.height) >= 1200)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `相纸里的画面可被用户替换而卡面保持底色`() {
        val file = File(context.cacheDir, "xiaohei-custom.png")
        val custom = Bitmap.createBitmap(400, 420, Bitmap.Config.ARGB_8888)
        custom.eraseColor(Color.BLUE)
        file.outputStream().use { custom.compress(Bitmap.CompressFormat.PNG, 100, it) }
        custom.recycle()

        val bitmap = render(
            style.copy(
                backgroundImagePath = file.absolutePath,
                bgImageScaleMode = ImageScaleMode.STRETCH,
            )
        )
        try {
            // 旋转相纸中心约在设计稿 (50,62) → 组件 250×110 的 (48,51)
            val inPhoto = bitmap.getPixel(
                (bitmap.width * 50f / 258f).toInt(),
                (bitmap.height * 62f / 133f).toInt(),
            )
            assertEquals("相纸应显示用户自选图片", Color.BLUE, inPhoto)
            // 右侧正文区仍是卡面底色
            val inText = bitmap.getPixel(
                (bitmap.width * 190f / 258f).toInt(),
                (bitmap.height * 70f / 133f).toInt(),
            )
            assertEquals("正文区应保持卡面底色", style.backgroundColor, inText)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `换底色只改卡面，相纸画面仍在`() {
        val tint = Color.rgb(120, 160, 200)
        val bitmap = render(style.copy(backgroundColor = tint))
        try {
            val inText = bitmap.getPixel(
                (bitmap.width * 190f / 258f).toInt(),
                (bitmap.height * 70f / 133f).toInt(),
            )
            assertEquals("正文区应跟随背景色", tint, inText)
            val inPhoto = bitmap.getPixel(
                (bitmap.width * 50f / 258f).toInt(),
                (bitmap.height * 62f / 133f).toInt(),
            )
            assertTrue("相纸内不应被底色盖掉", inPhoto != tint)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `卡角之外保持透明且有独立底部余量`() {
        val bitmap = render(style)
        try {
            val corner = bitmap.getPixel(0, 0)
            assertEquals("卡面外透明边应透出壁纸", 0, Color.alpha(corner))
            val center = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            assertTrue("卡面中心应不透明", Color.alpha(center) > 240)
        } finally {
            bitmap.recycle()
        }
        assertEquals(4f, XiaoheiRenderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            XiaoheiRenderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }
}
