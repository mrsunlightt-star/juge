package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.FloatingRightAngleRenderer
import com.juge.app.render.traits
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
 * 悬浮直角（`p_floating_right_angle`）：设计稿 `悬浮直角.svg` 是 249×124 的画布，
 * #C3967B 底面 + 白色悬浮卡（预设默认圆角统一 5dp）+ 卡外轻投影。纯代码绘制（路线 A）。
 *
 * 本文件锁住产品要求：归类经典风格、默认 4×2，以及白卡与正文安全区的几何。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FloatingRightAngleStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_floating_right_angle" }

    private fun render(widthDp: Int = 250, heightDp: Int = 110, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, widthDp, heightDp, content, style)

    @Test
    fun `悬浮直角归类经典风格且默认四比二`() {
        assertNotNull(
            "悬浮直角应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "悬浮直角" },
        )
        assertEquals(
            "p_floating_right_angle",
            WidgetStyle.CLASSIC_PRESETS.single { it.first == "悬浮直角" }.second.presetId,
        )
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals(WidgetShape.FLOATING_RIGHT_ANGLE, style.shape)
        assertTrue("悬浮直角是会员风格", WidgetStyle.isProPreset(style))
        assertEquals("悬浮直角", WidgetStyle.presetDisplayName(style))
        assertNull(style.presetImageResName)
        assertNull(style.presetImageResNameSquare)
    }

    @Test
    fun `棕色底面可换色且白卡默认圆角 5dp`() {
        assertEquals(Color.parseColor("#C3967B"), style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp, 0.001f)
        assertFalse("整卡投影关闭，轻投影由白卡自己画", style.showCardShadow)
        assertTrue("底面满幅铺开，不依赖透明外圈", WidgetStyle.supportsBackgroundColor(WidgetShape.FLOATING_RIGHT_ANGLE))
        assertFalse(WidgetShape.FLOATING_RIGHT_ANGLE.traits().transparentCard)
        assertFalse(WidgetShape.FLOATING_RIGHT_ANGLE.traits().forcesSquareCorners)
    }

    @Test
    fun `白卡按设计稿 249×124 比例内收`() {
        val outer = RectF(0f, 0f, 249f, 124f)
        val paper = FloatingRightAngleRenderer.paperRect(outer)
        assertEquals(4f, paper.left, 0.01f)
        assertEquals(4f, paper.top, 0.01f)
        assertEquals(244f, paper.right, 0.01f)
        assertEquals(119f, paper.bottom, 0.01f)
    }

    @Test
    fun `正文安全区落在白卡内部`() {
        val outer = RectF(0f, 0f, 250f, 110f)
        val paper = FloatingRightAngleRenderer.paperRect(outer)
        val text = FloatingRightAngleRenderer.textRect(outer)
        assertTrue(text.left > paper.left)
        assertTrue(text.top > paper.top)
        assertTrue(text.right < paper.right)
        assertTrue(text.bottom < paper.bottom)
        assertTrue(text.width() / paper.width() >= 0.85f)
        assertTrue(text.height() / paper.height() >= 0.80f)
    }

    @Test
    fun `渲染出棕色底面与白色悬浮卡`() {
        val bitmap = render()
        try {
            val scaleX = bitmap.width / 250f
            val scaleY = bitmap.height / 110f

            val mat = bitmap.getPixel((1f * scaleX).toInt(), (55f * scaleY).toInt())
            assertEquals(255, Color.alpha(mat))
            assertTrue("底面红色通道应接近 #C3", kotlin.math.abs(Color.red(mat) - 0xC3) <= 8)
            assertTrue("底面绿色通道应接近 #96", kotlin.math.abs(Color.green(mat) - 0x96) <= 8)
            assertTrue("底面蓝色通道应接近 #7B", kotlin.math.abs(Color.blue(mat) - 0x7B) <= 8)

            val paper = bitmap.getPixel((125f * scaleX).toInt(), (55f * scaleY).toInt())
            assertTrue("悬浮卡应为白色", Color.red(paper) >= 245 && Color.green(paper) >= 245 && Color.blue(paper) >= 245)
        } finally {
            bitmap.recycle()
        }
    }
}
