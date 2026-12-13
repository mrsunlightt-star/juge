package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.WidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 卡片底部的出处小字。
 *
 * 有出处时正文安全区底部让出一行画「作者/书名」；没有出处时画面与旧版一致。
 * 历史数据把署名写在正文尾部（「正文 —— 作者」）时，渲染端也会兼容拆开。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetSourceRenderTest {

    private val context = RuntimeEnvironment.getApplication()
    private val style = WidgetStyle.DEFAULT.copy(
        fontSizeSp = 20f,
        textAlign = "LEFT",
        verticalAlign = "CENTER",
    )

    @Test
    fun `出处画在卡片底部一行`() {
        val bitmap = render("短句一行", source = "刘慈欣《三体》")
        try {
            assertTrue("出处应在底部区域留下墨迹", darkPixelsInBottomBand(bitmap) > 0)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `没有出处时底部不画字`() {
        val bitmap = render("短句一行", source = "")
        try {
            assertEquals(0, darkPixelsInBottomBand(bitmap))
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `历史正文里的尾部署名也会显示在底部`() {
        val legacy = render("短句一行 —— 刘慈欣《三体》", source = "")
        val clean = render("短句一行", source = "")
        try {
            assertTrue("旧数据的内联署名应兼容拆到底部", darkPixelsInBottomBand(legacy) > 0)
            assertEquals(0, darkPixelsInBottomBand(clean))
        } finally {
            legacy.recycle()
            clean.recycle()
        }
    }

    @Test
    fun `出处固定在右下角 不随正文对齐方式移动`() {
        for (align in listOf("LEFT", "CENTER", "RIGHT", "JUSTIFY")) {
            val bitmap = WidgetCanvasRenderer.render(
                context, 250, 120, "", style.copy(textAlign = align), "刘慈欣"
            )
            try {
                val leftInk = darkPixelsInBottomBand(bitmap, 0f, 0.5f)
                val rightInk = darkPixelsInBottomBand(bitmap, 0.5f, 1f)
                assertTrue("$align：右下角应有着者小字", rightInk > 0)
                assertEquals("$align：左下角不应有出处", 0, leftInk)
            } finally {
                bitmap.recycle()
            }
        }
    }

    /** 底部 20% 高度内的深色像素数：正文一行且居中时，这块区域本来应该是空白卡面 */
    private fun darkPixelsInBottomBand(bitmap: Bitmap, fromFraction: Float = 0f, toFraction: Float = 1f): Int {
        val y0 = (bitmap.height * 0.80f).toInt()
        val x0 = (bitmap.width * fromFraction).toInt()
        val x1 = (bitmap.width * toFraction).toInt()
        var dark = 0
        for (y in y0 until bitmap.height) {
            for (x in x0 until x1) {
                val color = bitmap.getPixel(x, y)
                if (Color.alpha(color) < 16) continue
                val luminance = 0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)
                if (luminance < 150f) dark++
            }
        }
        return dark
    }

    private fun render(content: String, source: String): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 120, content, style, source)
}
