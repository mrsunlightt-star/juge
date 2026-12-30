package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun `出处默认字号固定 16sp 不随正文字号缩放`() {
        val smallBody = renderOnlySource(style.copy(fontSizeSp = 12f))
        val defaultBody = renderOnlySource(style.copy(fontSizeSp = 20f))
        val largeBody = renderOnlySource(style.copy(fontSizeSp = 48f))
        try {
            assertTrue("出处没有画出任何字形", darkPixelsInBottomBand(defaultBody) > 0)
            assertTrue("12sp 正文下出处大小发生了变化", samePixels(smallBody, defaultBody))
            assertTrue("48sp 正文下出处大小发生了变化", samePixels(defaultBody, largeBody))
        } finally {
            smallBody.recycle()
            defaultBody.recycle()
            largeBody.recycle()
        }
    }

    @Test
    fun `出处字体跟随正文字体`() {
        val serif = renderOnlySource(style.copy(font = WidgetFont.SOURCE_HAN_SERIF))
        val sans = renderOnlySource(style.copy(font = WidgetFont.SOURCE_HAN_SANS))
        try {
            assertTrue("宋体出处没有画出任何字形", darkPixelsInBottomBand(serif) > 0)
            assertTrue("黑体出处没有画出任何字形", darkPixelsInBottomBand(sans) > 0)
            assertFalse("切换正文字体后出处字形没有跟随", samePixels(serif, sans))
        } finally {
            serif.recycle()
            sans.recycle()
        }
    }

    /**
     * 2026-12-19：底行不再整行让给出处。
     *
     * 正文可以排到最底一行；遇到右下角出处时末行让出出处宽度，出处仍固定在最右下角，
     * 既不能因为正文变长而消失，也不能被正文字形压住。
     */
    @Test
    fun `正文可以使用最底一行 但不会挤掉右下角出处`() {
        val source = "刘慈欣《三体》"
        for (align in listOf("LEFT", "CENTER", "RIGHT", "JUSTIFY")) {
            val styled = style.copy(textAlign = align, verticalAlign = "TOP")
            val longBody = RenderCases.LONG_TEXT.repeat(2)
            // 默认安全区上下改为 5dp 后，120dp 高度装不下足够多的行来压到最底行；
            // 用更高的组件验证「正文仍可使用安全区底行」。
            val onlySource = WidgetCanvasRenderer.render(context, 250, 170, "", styled, source)
            val both = WidgetCanvasRenderer.render(context, 250, 170, longBody, styled, source)
            try {
                // 出处只占右下角；底行左侧原本应完全空白
                assertEquals(
                    "$align：只有出处时底行左侧不应有墨迹",
                    0,
                    darkPixelsInRegion(onlySource, 0f, 0.62f, 0.90f, 1f),
                )
                assertTrue(
                    "$align：长正文应能使用最底一行的左侧区域",
                    darkPixelsInRegion(both, 0f, 0.62f, 0.90f, 1f) > 20,
                )
                // 出处所在的右下角区域与「只有出处」逐像素一致：正文没有压进出处那一块
                assertTrue(
                    "$align：正文末行侵入了右下角出处区域",
                    samePixelsInRegion(both, onlySource, 0.65f, 1f, 0.90f, 1f),
                )
            } finally {
                onlySource.recycle()
                both.recycle()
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

    private fun darkPixelsInRegion(
        bitmap: Bitmap,
        xFrom: Float,
        xTo: Float,
        yFrom: Float,
        yTo: Float,
    ): Int = darkPixelsInRect(
        bitmap,
        (bitmap.width * xFrom).toInt(),
        (bitmap.width * xTo).toInt(),
        (bitmap.height * yFrom).toInt(),
        (bitmap.height * yTo).toInt(),
    )

    private fun darkPixelsInRect(bitmap: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): Int {
        var dark = 0
        for (y in y0.coerceAtLeast(0) until y1.coerceAtMost(bitmap.height)) {
            for (x in x0.coerceAtLeast(0) until x1.coerceAtMost(bitmap.width)) {
                val color = bitmap.getPixel(x, y)
                if (Color.alpha(color) < 16) continue
                val luminance = 0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)
                if (luminance < 150f) dark++
            }
        }
        return dark
    }

    private fun samePixelsInRegion(
        a: Bitmap,
        b: Bitmap,
        xFrom: Float,
        xTo: Float,
        yFrom: Float,
        yTo: Float,
    ): Boolean {
        val x0 = (a.width * xFrom).toInt()
        val x1 = (a.width * xTo).toInt()
        val y0 = (a.height * yFrom).toInt()
        val y1 = (a.height * yTo).toInt()
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) return false
            }
        }
        return true
    }

    private fun render(content: String, source: String): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 120, content, style, source)

    private fun renderOnlySource(textStyle: WidgetStyle): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 120, "", textStyle, "刘慈欣《三体》")

    private fun samePixels(a: Bitmap, b: Bitmap): Boolean {
        if (a.width != b.width || a.height != b.height) return false
        val left = IntArray(a.width * a.height)
        val right = IntArray(b.width * b.height)
        a.getPixels(left, 0, a.width, 0, 0, a.width, a.height)
        b.getPixels(right, 0, b.width, 0, 0, b.width, b.height)
        return left.contentEquals(right)
    }
}
