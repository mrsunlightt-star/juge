package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.FloatingPhotoRenderer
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
 * 浮动（`p_floating_photo`）：设计稿 `浮动.svg` 是 254×129 的画布，
 * 粉色 #FEB2B2 圆角卡 + 左侧三层白色半透明叠层相框 + 最内层可替换照片。
 * 卡面与相框由代码绘制，只有照片是素材（`floating_photo`）。
 *
 * 本文件锁住产品要求的三件事：**归类经典风格、默认 4×2**；
 * **相框不与正文重叠、卡外透壁纸**；**照片按相框比例裁切**。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FloatingPhotoStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_floating_photo" }

    private fun render(widthDp: Int, heightDp: Int, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, widthDp, heightDp, content, style)

    @Test
    fun `浮动归类经典风格且默认四比二`() {
        assertNotNull(
            "浮动应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "浮动" },
        )
        assertEquals(
            "p_floating_photo",
            WidgetStyle.CLASSIC_PRESETS.single { it.first == "浮动" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(WidgetShape.FLOATING_PHOTO, style.shape)
        assertTrue("浮动是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("浮动", WidgetStyle.presetDisplayName(style))
        // 只有相框里的照片是素材；卡面与三层相框由代码绘制
        assertEquals("floating_photo", style.presetImageResName)
    }

    @Test
    fun `粉色卡面可换色且卡外透壁纸`() {
        assertEquals(Color.parseColor("#FEB2B2"), style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp, 0.001f) // 设计稿 rx=5 / 250
        assertFalse("卡面与相框的投影由 FloatingPhotoRenderer 画在卡外沿", style.showCardShadow)
        assertTrue("卡面外那圈要给投影留位置，不能铺底色", WidgetShape.FLOATING_PHOTO.traits().transparentCard)
        assertTrue("照片由家族摆进相框，不走整卡铺图", WidgetShape.FLOATING_PHOTO.traits().drawsOwnBackground)
        assertTrue("卡面可换色", WidgetStyle.supportsBackgroundColor(WidgetShape.FLOATING_PHOTO))
        assertTrue(canAdjustCardCorner(WidgetShape.FLOATING_PHOTO))
    }

    @Test
    fun `卡面与相框按设计稿比例落位`() {
        val outer = RectF(0f, 0f, 254f, 129f)
        val card = FloatingPhotoRenderer.cardRect(outer)
        assertEquals(2f, card.left, 0.01f)
        assertEquals(252f, card.right, 0.01f)
        assertEquals(1f, card.top, 0.01f)
        assertEquals(126f, card.bottom, 0.01f)

        // 最内层相框：设计稿 x=13 y=19 w=97 h=90
        val photo = FloatingPhotoRenderer.photoRect(outer)
        assertEquals(13f, photo.left, 0.02f)
        assertEquals(19f, photo.top, 0.02f)
        assertEquals(110f, photo.right, 0.02f)
        assertEquals(109f, photo.bottom, 0.02f)
    }

    @Test
    fun `照片容器宽高比按真实四比二卡面换算`() {
        // 相框 97×90 相对 250×125 卡面的比例，落到真实 250×110 卡面上是 97 × 79.2 ≈ 1.225:1
        assertEquals(1.225f, FloatingPhotoRenderer.imageAspectRatio(), 0.02f)
    }

    @Test
    fun `正文安全区在相框右侧且不越出卡面`() {
        val outer = RectF(0f, 0f, 250f, 110f)
        val photo = FloatingPhotoRenderer.photoRect(outer)
        val card = FloatingPhotoRenderer.cardRect(outer)
        val text = FloatingPhotoRenderer.textRect(outer)

        assertTrue("正文不能压到相框", text.left >= photo.right)
        assertTrue("正文左沿应在卡面内", text.left > card.left)
        assertTrue("正文右沿应在卡面内", text.right < card.right)
        assertTrue("正文下沿应在卡面内", text.bottom < card.bottom)
        assertTrue("正文区应保留足够宽度", text.width() / card.width() >= 0.40f)
        assertTrue("正文区应保留足够高度", text.height() / card.height() >= 0.70f)
    }

    @Test
    fun `渲染出粉色卡面与照片且卡外透明`() {
        val bitmap = render(250, 110, "生活不止眼前的苟且")
        try {
            // 右上角卡面：正文居中、相框在左侧，这里没有字覆盖
            val cardPixel = bitmap.getPixel((bitmap.width * 0.95f).toInt(), (bitmap.height * 0.10f).toInt())
            assertEquals(255, Color.alpha(cardPixel))
            assertTrue("卡面红通道应接近 #FE，实际 ${Color.red(cardPixel)}", Color.red(cardPixel) >= 240)
            assertTrue("卡面绿通道应接近 #B2，实际 ${Color.green(cardPixel)}", kotlin.math.abs(Color.green(cardPixel) - 0xB2) <= 8)

            // 卡面左侧那 2/254 的留白是投影区，最左一列必须透明
            assertEquals(0, Color.alpha(bitmap.getPixel(0, bitmap.height / 2)))

            // 最内层相框中心应是照片（非粉色卡面）
            val outer = RectF(0f, 0f, 250f, 110f)
            val photo = FloatingPhotoRenderer.photoRect(outer)
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 110f
            val center = bitmap.getPixel(
                (photo.centerX() * sx).toInt(),
                (photo.centerY() * sy).toInt(),
            )
            assertTrue(
                "相框中心应是照片而不是粉色卡面",
                !(Color.red(center) >= 245 && Color.green(center) in 160..200 && Color.blue(center) in 160..200),
            )
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * 相框投影只能落在卡纸外沿，不能再给卡纸铺一层不透明白底。
     *
     * 回归背景：投影用白色实心 Path 画（`setShadowLayer` 同时画出填充），
     * 原来只按 outerPath 裁剪，最外层那层不透明白色把里面两层 20% 白卡纸
     * 一起盖掉，实际观感是「三层纯白相框」，与设计稿的透粉叠层不符。
     */
    @Test
    fun `三层相框保持百分之二十透明而不是纯白`() {
        val bitmap = render(250, 110, "")
        try {
            val outer = RectF(0f, 0f, 250f, 110f)
            val card = FloatingPhotoRenderer.cardRect(outer)
            val sx = bitmap.width / 250f
            val sy = bitmap.height / 110f
            val cardSx = card.width() / 250f
            val cardSy = card.height() / 125f

            // 最外层相框 x=5..13 之间有一段只被第一层覆盖（中间层从 x=8 起，
            // 但垂直方向选 y=60：三层都在，横向取 x=6.5 只会命中第一层）
            fun framePixel(xDp: Float, yDp: Float): Int {
                val px = card.left + (xDp - 2f) * cardSx
                val py = card.top + (yDp - 1f) * cardSy
                return bitmap.getPixel((px * sx).toInt(), (py * sy).toInt())
            }

            val singleLayer = framePixel(6.5f, 60f)
            assertEquals(255, Color.alpha(singleLayer))
            // 20% 白叠在 #FEB2B2 上：绿通道约 193，纯白则是 255
            assertTrue(
                "单层卡纸应透出粉底，实际 ${Color.red(singleLayer)},${Color.green(singleLayer)},${Color.blue(singleLayer)}",
                Color.green(singleLayer) < 225 && Color.red(singleLayer) > Color.green(singleLayer) + 40,
            )

            // 两层叠加处（x≈15 / y≈15.5：外层与中层重合、最内层还没开始、
            // 照片从 x=13 y=19 起）也应是淡粉而不是白
            val stacked = framePixel(15f, 15.5f)
            assertTrue(
                "叠层处仍应保留粉调，实际 ${Color.red(stacked)},${Color.green(stacked)},${Color.blue(stacked)}",
                Color.green(stacked) < 230 && Color.red(stacked) > Color.green(stacked) + 25,
            )
        } finally {
            bitmap.recycle()
        }
    }
}
